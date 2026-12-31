package app.glaida.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import app.glaida.BuildConfig
import app.glaida.R
import app.glaida.data.P
import app.glaida.data.SettingsRepository
import app.glaida.data.UiException
import app.glaida.data.UiText
import app.glaida.download.onMobileData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** The parts of a GitHub release the updater needs. */
@Serializable
data class Release(@SerialName("tag_name") val tag: String, val assets: List<Asset> = emptyList()) {
    val version: String get() = tag.removePrefix("v")

    @Serializable
    data class Asset(
        val name: String,
        val size: Long,
        /** "sha256:<hex>", computed by GitHub when the file was uploaded. */
        val digest: String? = null,
        @SerialName("browser_download_url") val url: String,
    )
}

/** What the update card shows. */
sealed interface AppUpdate {
    data object None : AppUpdate
    data class Available(val release: Release, val error: UiText? = null) : AppUpdate
    data class Downloading(val release: Release, val percent: Int) : AppUpdate
    data class Ready(val release: Release, val file: File) : AppUpdate
}

/** Finds, downloads and hands over new versions of Glaida itself, from its GitHub releases. */
class AppUpdater(private val ctx: Context, private val settings: SettingsRepository, private val scope: CoroutineScope) {
    /** One check or download at a time. */
    private val lock = Mutex()
    private val dir = dir(ctx)

    private val _state = MutableStateFlow<AppUpdate>(AppUpdate.None)
    val state: StateFlow<AppUpdate> = _state

    /** True while a check the user asked for is running. */
    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking

    /** Whether the last download failed. It isn't repeated by itself until the next real check. Guarded by [lock]. */
    private var downloadFailed = false

    /** Removes unfinished downloads and the APK of the version that is now installed. */
    fun deleteOld() {
        scope.launch(Dispatchers.IO) {
            lock.withLock {
                dir.listFiles().orEmpty().filterNot { isPendingApk(it.name, BuildConfig.VERSION_CODE) }.forEach { it.delete() }
            }
        }
    }

    /** Deletes the downloaded update, which is then offered as a download again. False while it's being checked or downloaded. */
    fun clear(): Boolean {
        if (!lock.tryLock()) return false
        try {
            dir.listFiles().orEmpty().forEach { it.delete() }
            _state.update(::withoutFile)
        } finally {
            lock.unlock()
        }
        return true
    }

    /** The automatic check. Debug builds skip it: they're signed with another key, so a release can't replace them. */
    fun checkOnOpen() {
        if (BuildConfig.DEBUG) return
        scope.launch { if (settings.snapshot()[P.appUpdateMode] != "off") check(manual = false) }
    }

    /**
     * Looks for a newer version and downloads it if the update mode says so. Returns what to tell the user, or null
     * when [state] already shows it. Keeps running if the caller leaves the screen.
     */
    suspend fun check(manual: Boolean): UpdateResult? = scope.async(Dispatchers.IO) {
        if (_state.value is AppUpdate.Downloading) return@async null
        lock.withLock {
            try {
                val s = settings.snapshot()
                val release = if (!manual && isRecent(s[P.appUpdateLastCheck], System.currentTimeMillis())) {
                    // Checked less than an hour ago: use that answer, so a restart doesn't lose the update card.
                    if (_state.value is AppUpdate.Ready || downloadFailed || s[P.appUpdateFound].isEmpty()) return@withLock null
                    parseRelease(s[P.appUpdateFound])
                } else {
                    _checking.value = manual
                    fetchLatest()
                }
                val code = versionCode(release.tag) ?: throw UiException(R.string.error_unknown_version, release.tag)
                if (code <= BuildConfig.VERSION_CODE) {
                    _state.value = AppUpdate.None
                    return@withLock UpdateResult.UpToDate(BuildConfig.VERSION_NAME)
                }
                val apk = apkFor(release)
                val file = apkFile(code)
                _state.value = if (matches(file, apk)) AppUpdate.Ready(release, file) else AppUpdate.Available(release)
                _checking.value = false
                if (_state.value is AppUpdate.Available && !BuildConfig.DEBUG && downloadsByItself(s[P.appUpdateMode], ctx.onMobileData())) {
                    download(release, showError = manual)
                }
                null
            } catch (t: Throwable) {
                UpdateResult.classify(t).also { Log.w(TAG, "Update check: $it", t) }
            } finally {
                _checking.value = false
            }
        }
    }.await()

    /** Downloads the update that [state] offers. */
    fun download() {
        scope.launch(Dispatchers.IO) {
            lock.withLock { (_state.value as? AppUpdate.Available)?.let { download(it.release, showError = true) } }
        }
    }

    /** Opens Android's installer. Android asks the user to confirm, and refuses an APK signed with another key. */
    fun install(ctx: Context) {
        val ready = _state.value as? AppUpdate.Ready ?: return
        // Android may clear the cache at any time.
        if (!ready.file.exists()) { _state.value = AppUpdate.Available(ready.release, UiText(R.string.error_update_gone)); return }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", ready.file)
        try {
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(ctx, UiText(R.string.cannot_install_apks).text(ctx), Toast.LENGTH_SHORT).show()
        }
    }

    private suspend fun fetchLatest(): Release {
        try {
            val text = open(LATEST).use { it.readBytes().decodeToString() }
            val release = parseRelease(text)
            settings.set(P.appUpdateFound, json.encodeToString(Release.serializer(), release))
            settings.set(P.appUpdateLastCheck, System.currentTimeMillis())
            return release
        } catch (e: HttpException) {
            // Refused, so asking again on every start wouldn't help. A server error (5xx) may be gone in a minute.
            if (e.status < 500) settings.set(P.appUpdateLastCheck, System.currentTimeMillis())
            throw e
        }
    }

    /** Must run inside [lock]. */
    private fun download(release: Release, showError: Boolean) {
        _state.value = AppUpdate.Downloading(release, 0)
        downloadFailed = false
        try {
            val apk = apkFor(release)
            val file = apkFile(versionCode(release.tag) ?: throw UiException(R.string.error_unknown_version, release.tag))
            val part = File(dir, "${file.name}.part")
            dir.mkdirs()
            dir.listFiles().orEmpty().forEach { it.delete() }
            // Checked first, so an APK that could never be verified isn't downloaded at all.
            sha256Of(apk)
            open(apk.url).use { input -> saveVerified(input, part, apk) { _state.value = AppUpdate.Downloading(release, it) } }
            if (!part.renameTo(file)) throw UiException(R.string.error_save_update)
            _state.value = AppUpdate.Ready(release, file)
        } catch (t: Throwable) {
            downloadFailed = true
            // Offer it again first: classify rethrows a cancellation.
            _state.value = AppUpdate.Available(release)
            val result = UpdateResult.classify(t)
            Log.w(TAG, "Update download: $result", t)
            if (showError) _state.value = AppUpdate.Available(release, result.message)
        }
    }

    private fun apkFor(release: Release): Release.Asset =
        pickApk(release.assets, Build.SUPPORTED_ABIS.toList()) ?: throw UiException(R.string.error_no_apk, release.version)

    private fun apkFile(code: Int) = File(dir, "glaida-$code.apk")

    private fun open(url: String): InputStream {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", "Glaida/${BuildConfig.VERSION_NAME}")
        val status = c.responseCode
        if (status != HttpURLConnection.HTTP_OK) { c.disconnect(); throw HttpException(status) }
        return c.inputStream
    }

    private class HttpException(val status: Int) : UiException(
        if (status == 403 || status == 429) UiText(R.string.github_busy) else UiText(R.string.github_error, status),
    )

    companion object {
        private const val TAG = "AppUpdater"
        private const val HOUR = 3_600_000L

        /** Where updates are downloaded to. */
        fun dir(ctx: Context) = File(ctx.cacheDir, "updates")

        /** The same once the downloaded file is deleted. */
        internal fun withoutFile(state: AppUpdate): AppUpdate = if (state is AppUpdate.Ready) AppUpdate.Available(state.release) else state

        /** Drafts and prereleases are never returned here. */
        private const val LATEST = "https://api.github.com/repos/JThoumas/Glaida/releases/latest"

        private val json = Json { ignoreUnknownKeys = true }

        internal fun parseRelease(text: String): Release = json.decodeFromString(Release.serializer(), text)

        /** "v1.2.3" to 10203, the same formula as versionCode in app/build.gradle.kts. Null for anything else. */
        internal fun versionCode(tag: String): Int? {
            val (major, minor, patch) = Regex("v?(\\d{1,4})\\.(\\d{1,2})\\.(\\d{1,2})").matchEntire(tag)?.destructured ?: return null
            return major.toInt() * 10000 + minor.toInt() * 100 + patch.toInt()
        }

        /** The smaller arm64 APK if the phone can run it, otherwise the universal one. */
        internal fun pickApk(assets: List<Release.Asset>, abis: List<String>): Release.Asset? =
            assets.firstOrNull { "arm64-v8a" in abis && it.name.endsWith("-arm64-v8a.apk") }
                ?: assets.firstOrNull { it.name.endsWith("-universal.apk") }

        /** Whether [mode] downloads an update without being asked. */
        internal fun downloadsByItself(mode: String, onMobileData: Boolean): Boolean = when (mode) {
            "auto" -> true
            "wifi" -> !onMobileData
            else -> false
        }

        internal fun isRecent(lastCheck: Long, now: Long): Boolean = now - lastCheck in 0 until HOUR

        /** A finished download of a version newer than [installed]. */
        internal fun isPendingApk(name: String, installed: Int): Boolean =
            (Regex("glaida-(\\d+)\\.apk").matchEntire(name)?.groupValues?.get(1)?.toIntOrNull() ?: 0) > installed

        internal fun sha256Of(apk: Release.Asset): String =
            apk.digest?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase()
                ?: throw UiException(R.string.error_no_checksum)

        /** Whether [file] is exactly [apk]. */
        internal fun matches(file: File, apk: Release.Asset): Boolean {
            if (apk.digest == null || file.length() != apk.size) return false
            val sha = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input -> input.pump { buf, n -> sha.update(buf, 0, n) } }
            return sha.hex() == sha256Of(apk)
        }

        /** Copies [input] to [target] and checks its size and SHA-256. Deletes [target] and throws if anything is off. */
        internal fun saveVerified(input: InputStream, target: File, apk: Release.Asset, onPercent: (Int) -> Unit = {}) {
            try {
                val expected = sha256Of(apk)
                val sha = MessageDigest.getInstance("SHA-256")
                var total = 0L
                var percent = 0
                target.outputStream().use { out ->
                    input.pump { buf, n ->
                        total += n
                        if (total > apk.size) throw UiException(R.string.error_download_larger)
                        out.write(buf, 0, n)
                        sha.update(buf, 0, n)
                        val now = (total * 100 / apk.size).toInt()
                        if (now != percent) { percent = now; onPercent(now) }
                    }
                }
                if (total != apk.size) throw UiException(R.string.error_download_incomplete)
                if (sha.hex() != expected) throw UiException(R.string.error_download_checksum)
            } catch (t: Throwable) {
                target.delete()
                throw t
            }
        }

        private inline fun InputStream.pump(block: (ByteArray, Int) -> Unit) {
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = read(buf)
                if (n < 0) return
                block(buf, n)
            }
        }

        private fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it) }
    }
}
