package app.glaida.data

import android.content.Context
import android.os.StatFs
import app.glaida.data.db.Destination
import app.glaida.download.Files
import app.glaida.update.AppUpdater
import app.glaida.update.YtDlpEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlin.coroutines.coroutineContext

/** What takes up space: the songs and videos in the saved folders, and everything that Glaida keeps for itself. */
object StorageUse {
    /** In the order of the bar. A cache can be cleared, and what isn't known to be one counts as [AppData]. */
    enum class Part(val isCache: Boolean = false) {
        Songs, Videos, Engine, Covers(true), Pictures(true), EngineCache(true), Unfinished(true), Update(true), AppData,
    }

    /** [folders] has the size of each saved folder by its id. [free] is what's left on the phone's own storage. */
    data class Use(val parts: Map<Part, Long>, val folders: Map<Long, Long>, val free: Long) {
        val total get() = parts.values.sum()
        operator fun get(part: Part) = parts[part] ?: 0L
    }

    /** What was measured last, to show until it's measured again. */
    @Volatile var last: Use? = null
        private set

    /** [pictures] is the size of the image loader's cache, and [queue] has the paths of the songs that keep their covers. */
    suspend fun measure(ctx: Context, folders: List<Destination>, queue: List<String>, pictures: Long): Use = withContext(Dispatchers.IO) {
        val media = media(folders)
        val app = ctx.applicationInfo
        val installed = listOfNotNull(app.sourceDir, app.nativeLibraryDir) + app.splitSourceDirs.orEmpty()
        val engine = size(ctx.noBackupFilesDir)
        val caches = mapOf(
            Part.Covers to MediaInfo.clearable(ctx, queue).sumOf { it.length() },
            Part.Pictures to pictures,
            Part.EngineCache to YtDlpEngine.cacheFiles(ctx).sumOf(::size),
            Part.Unfinished to size(Files.tempDir(ctx)),
            Part.Update to size(AppUpdater.dir(ctx)),
        )
        val rest = size(ctx.dataDir) - engine - caches.values.sum()
        Use(
            caches + mapOf(
                Part.Songs to media.values.sumOf { it.songs }, Part.Videos to media.values.sumOf { it.videos },
                Part.Engine to engine + installed.sumOf { size(File(it)) }, Part.AppData to rest.coerceAtLeast(0),
            ),
            media.mapValues { (_, m) -> m.songs + m.videos },
            StatFs(Storage.root).availableBytes,
        ).also { last = it }
    }

    internal data class Media(val songs: Long, val videos: Long)

    /**
     * The songs and videos in each of the [folders] with the covers and subtitles that belong to them, by the folder's id.
     * Downloads can go into subfolders, so those count too. One that is a saved folder itself only counts there.
     */
    internal suspend fun media(folders: List<Destination>): Map<Long, Media> {
        // Shared storage ignores case.
        val saved = folders.mapTo(hashSetOf()) { it.path.lowercase() }
        val seen = hashSetOf<String>()
        return folders.associate { f -> f.id to if (seen.add(f.path.lowercase())) media(File(f.path), saved) else Media(0, 0) }
    }

    private suspend fun media(root: File, saved: Set<String>): Media {
        var songs = 0L
        var videos = 0L
        val open = ArrayDeque(listOf(root))
        while (open.isNotEmpty()) {
            coroutineContext.ensureActive()
            val (dirs, files) = open.removeLast().listFiles().orEmpty().partition { it.isDirectory }
            dirs.filterTo(open) { !it.name.startsWith(".") && it.path.lowercase() !in saved }
            val (media, others) = files.partition { MediaFiles.isMedia(it.name) }
            val (video, audio) = media.partition { MediaFiles.isVideo(it.name) }
            val names = others.map { it.name }
            val ofSongs = MediaDelete.extras(audio.map { it.name }, names).toSet()
            val ofVideos = MediaDelete.extras(video.map { it.name }, names).toSet() - ofSongs
            songs += audio.sumOf { it.length() } + others.filter { it.name in ofSongs }.sumOf { it.length() }
            videos += video.sumOf { it.length() } + others.filter { it.name in ofVideos }.sumOf { it.length() }
        }
        return Media(songs, videos)
    }

    /** All files in [root], or the size of [root] if it's a file. Links aren't followed, and what can't be read is left out. */
    internal fun size(root: File): Long {
        var bytes = 0L
        java.nio.file.Files.walkFileTree(root.toPath(), object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (attrs.isRegularFile) bytes += attrs.size()
                return FileVisitResult.CONTINUE
            }
            // Files come and go meanwhile.
            override fun visitFileFailed(file: Path, e: IOException) = FileVisitResult.CONTINUE
            override fun postVisitDirectory(dir: Path, e: IOException?) = FileVisitResult.CONTINUE
        })
        return bytes
    }
}
