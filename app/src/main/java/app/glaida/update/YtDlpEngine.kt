package app.glaida.update

import android.content.Context
import android.content.ContextWrapper
import app.glaida.BuildConfig
import app.glaida.R
import app.glaida.data.UiException
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import java.io.File

/**
 * Runs yt-dlp and updates it, so that neither gets in the way of the other. Python loads parts of the yt-dlp file while it
 * runs, so replacing it then ends the run with an error such as "EOFError" or "bad local file header".
 */
object YtDlpEngine {
    @Volatile private var file: EngineFile? = null
    @Volatile private var cache: EngineCache? = null
    @Volatile private var plugins: EnginePlugins? = null

    /** Held while a new yt-dlp file is made, so that an older version can't take the place of a newer one. */
    private val making = Any()

    private fun file(ctx: Context): EngineFile = file ?: synchronized(this) {
        file ?: EngineFile(installed(ctx.noBackupFilesDir), File(ctx.noBackupFilesDir, "yt-dlp.new")).also { file = it }
    }

    private fun cache(ctx: Context): EngineCache = cache ?: synchronized(this) {
        cache ?: EngineCache(ctx.cacheDir).also { cache = it }
    }

    /** What [EngineCache] keeps, which [clearCache] deletes. */
    fun cacheFiles(ctx: Context): List<File> = cache(ctx).files

    /** Returns false and deletes nothing while yt-dlp runs, for a download or to look up a link. */
    fun clearCache(ctx: Context): Boolean = cache(ctx).clear()

    private fun plugins(ctx: Context): EnginePlugins = plugins ?: synchronized(this) {
        plugins ?: EnginePlugins(File(ctx.noBackupFilesDir, "yt-dlp-plugins")).also { plugins = it }
    }

    /** Where youtubedl-android keeps yt-dlp, inside [dir]. */
    private fun installed(dir: File) = File(dir, "${YoutubeDL.baseName}/${YoutubeDL.ytdlpDirName}/${YoutubeDL.ytdlpBin}")

    /** Like [YoutubeDL.execute]. Any number of these can run at the same time. For [keepBoth], see [EnginePlugins.addTo]. */
    fun execute(
        ctx: Context, request: YoutubeDLRequest, processId: String? = null, redirectErrorStream: Boolean = false,
        keepBoth: Boolean = false, callback: ((Float, Long, String) -> Unit)? = null,
    ): YoutubeDLResponse {
        val cache = cache(ctx)
        cache.addTo(request)
        plugins(ctx).addTo(request, keepBoth)
        return cache.use {
            try {
                file(ctx).use { YoutubeDL.getInstance().execute(request, processId, redirectErrorStream, callback) }
            } finally {
                cache.clean()
            }
        }
    }

    /** Compiles the installed yt-dlp unless that's done already, so that every run starts faster. Runs can go on meanwhile. */
    fun precompile(ctx: Context) = synchronized(making) {
        val file = file(ctx)
        val installed = installed(ctx.noBackupFilesDir)
        // An update that waits is newer than the installed file, and compiled already.
        if (!file.isUpdateWaiting && !precompiler(ctx).isDone(installed)) compiled(ctx, installed)?.let(file::replaceWith)
    }

    /** A compiled copy of [source], or null if that didn't work. */
    private fun compiled(ctx: Context, source: File): File? =
        File(ctx.noBackupFilesDir, "yt-dlp.compiled").takeIf { precompiler(ctx).compile(source, it) }

    private fun precompiler(ctx: Context) = Precompiler(python(ctx), "${BuildConfig.VERSION_CODE}")

    /** Where youtubedl-android unpacks Python. */
    internal fun pythonHome(ctx: Context) = File(ctx.noBackupFilesDir, "${YoutubeDL.baseName}/packages/python/usr")

    /** The same Python as youtubedl-android uses. It's there once the app is ready. */
    internal fun python(ctx: Context): Python {
        val home = pythonHome(ctx)
        val env = mapOf("LD_LIBRARY_PATH" to "$home/lib", "PYTHONHOME" to "$home", "HOME" to "$home", "TMPDIR" to ctx.cacheDir.path)
        return Python("${ctx.applicationInfo.nativeLibraryDir}/libpython.so", env)
    }

    /** Downloads a newer yt-dlp if there is one. It's used from the next run that starts while no other is going on. */
    fun update(ctx: Context, channel: YoutubeDL.UpdateChannel): YoutubeDL.UpdateStatus? = synchronized(making) {
        val staging = File(ctx.noBackupFilesDir, "yt-dlp-update")
        val status = YoutubeDL.getInstance().updateYoutubeDL(StagingContext(ctx, staging), channel)
        if (status == YoutubeDL.UpdateStatus.DONE) {
            val new = installed(staging)
            file(ctx).replaceWith(compiled(ctx, new) ?: new)
            new.delete()
        }
        status
    }

    /** youtubedl-android deletes the installed yt-dlp and then copies the new one in its place. This has it do that in [dir]. */
    private class StagingContext(base: Context, private val dir: File) : ContextWrapper(base) {
        override fun getNoBackupFilesDir(): File = dir
    }
}

/** The file [current], which must not change while something uses it. A new version is kept as [waiting] until then. */
internal class EngineFile(private val current: File, private val waiting: File) {
    private var users = 0

    val isUpdateWaiting get() = waiting.exists()

    fun <T> use(block: () -> T): T {
        synchronized(this) { if (users == 0) install(); users++ }
        try {
            return block()
        } finally {
            synchronized(this) { users--; if (users == 0) install() }
        }
    }

    /** Moves [new] here, at once or as soon as nothing uses the old version anymore. */
    @Synchronized fun replaceWith(new: File) {
        if (!new.renameTo(waiting)) throw UiException(R.string.error_save_version)
        if (users == 0) install()
    }

    /** A rename replaces the file in one step, so there is a complete one at any time. If it fails, the next run tries again. */
    private fun install() {
        if (waiting.exists()) waiting.renameTo(current)
    }
}
