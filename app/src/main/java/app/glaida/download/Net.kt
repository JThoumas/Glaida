package app.glaida.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.glaida.data.P
import app.glaida.data.Settings
import app.glaida.update.YtDlpEngine
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

object Files {
    fun cookieFile(ctx: Context) = File(ctx.filesDir, "cookies.txt")
    fun archiveFile(ctx: Context) = File(ctx.filesDir, "download_archive.txt")
    /** What a linked playlist has already downloaded, separate from the global archive. */
    fun playlistArchive(ctx: Context, id: Long) = File(File(ctx.filesDir, "playlists").also { it.mkdirs() }, "$id.txt")
    /** See [NoLyrics]. */
    fun noLyrics(ctx: Context) = File(ctx.filesDir, "no_lyrics.txt")
    fun tempDir(ctx: Context) = File(ctx.cacheDir, "ytdl-tmp").also { it.mkdirs() }
    /** What the next sync of a linked playlist can go on with. */
    fun playlistTemp(ctx: Context, id: Long) = File(tempDir(ctx), "playlist-$id")
}

/** Whether the phone is online through mobile data only. */
fun Context.onMobileData(): Boolean {
    val cm = getSystemService(ConnectivityManager::class.java)
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    return caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
        !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
        !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
}

/** Options shared by info lookups and real downloads: proxy, cookies, user agent, IPv4. */
fun YoutubeDLRequest.applyNetwork(ctx: Context, s: Settings): YoutubeDLRequest {
    if (s[P.proxy] && s[P.proxyUrl].isNotBlank()) addOption("--proxy", s[P.proxyUrl].trim())
    if (s[P.forceIpv4]) addOption("-4")
    if (s[P.customUserAgent] && s[P.userAgent].isNotBlank()) addOption("--user-agent", s[P.userAgent].trim())
    val cookies = Files.cookieFile(ctx)
    if (s[P.cookies] && cookies.exists() && cookies.length() > 0) addOption("--cookies", cookies.absolutePath)
    return this
}

/**
 * The key exchange list OpenSSL used before 3.5. The bundled Python has 3.5, whose own list starts with a post-quantum
 * one, and Bandcamp answers that with a "Client Challenge" page instead of the album.
 */
internal val OPENSSL_CONF = """
    openssl_conf = init
    [init]
    ssl_conf = ssl
    [ssl]
    system_default = defaults
    [defaults]
    Groups = X25519:P-256:X448:P-521:P-384:ffdhe2048:ffdhe3072:ffdhe4096:ffdhe6144:ffdhe8192
""".trimIndent() + "\n"

/** Makes yt-dlp's Python read [OPENSSL_CONF]. Call it once Python is unpacked and before the first run. */
fun configureOpenSsl(ctx: Context) = configureOpenSsl(YtDlpEngine.pythonHome(ctx), File(ctx.noBackupFilesDir, "openssl.cnf"))

/**
 * Python runs a file with this name whenever it starts, before anything loads OpenSSL. Setting the variable in the app
 * isn't enough: up to Android 12, programs that an app starts get a copy of the environment from before that.
 */
internal fun configureOpenSsl(pythonHome: File, conf: File) {
    conf.writeText(OPENSSL_CONF)
    val versions = File(pythonHome, "lib").listFiles { f -> f.name.startsWith("python3") && f.isDirectory }.orEmpty()
    check(versions.isNotEmpty()) { "No Python in $pythonHome" }
    for (dir in versions) {
        val packages = File(dir, "site-packages").also { it.mkdirs() }
        File(packages, "sitecustomize.py").writeText("import os\nos.environ['OPENSSL_CONF'] = '${conf.absolutePath}'\n")
    }
}
