package app.glaida.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Title, artist, duration, quality and cover art of a media file. Art comes from the embedded picture, else a sidecar
 * image with the same base name, else (for video) a frame. It is scaled down and cached as a small JPEG in
 * `cacheDir/artwork`, keyed by path, size and modification time, so a changed file gets fresh art. The rest is next to it,
 * because opening a file takes far longer than reading that. The full player uses a larger copy of the art, made the first
 * time it's needed.
 */
object MediaInfo {
    /** [artMade] is when [art] was made. Android can delete it, and then it's made again under the same name. */
    data class Info(
        val title: String, val artist: String?, val durationMs: Long, val art: File?, val quality: Quality? = null,
        val artMade: Long = art?.lastModified() ?: 0L,
    )

    /** What [read] found in a file. Without a title in the file [title] is null, because the file's name can change. */
    @Serializable
    private data class Kept(val title: String?, val artist: String?, val durationMs: Long, val quality: Quality)

    /** The end of the name of a file with [Kept]. The number has to go up when the app reads something else from the songs. */
    private const val KEPT = "-info-1.json"

    private const val KEY_LENGTH = 20

    private const val ART_PX = 512
    private const val COVER_PX = 1080
    private val memory = ConcurrentHashMap<String, Pair<String, Info>>()
    /** Where the song of each picture is. The queue can still point at a picture after [clear], or after its song was moved. */
    private val songs = ConcurrentHashMap<File, String>()
    private val versions = mutableStateMapOf<String, Int>()
    /** How often [clear] was used. */
    private var cleared by mutableIntStateOf(0)
    /** A row in a list asks for the title and the cover of the same file at once; the second one waits for the first. */
    private val loading = ConcurrentHashMap<String, Mutex>()

    /** Goes up when the file at [path] gets other tags, or its cover was cleared. What the screen loads by path has to load again then. */
    fun version(path: String?): Int = (path?.let { versions[it] } ?: 0) + cleared

    /** What's already loaded for [file], without touching the disk. */
    fun peek(file: File): Info? = memory[file.path]?.second

    suspend fun load(ctx: Context, file: File): Info = withContext(Dispatchers.IO) {
        loading.getOrPut(file.path) { Mutex() }.withLock {
            val key = key(file)
            // Its picture can be gone, because the cache can be cleared here or by Android.
            memory[file.path]?.let { (k, info) -> if (k == key && info.art?.exists() != false) return@withContext info }
            // Not kept when the file can't be read, which may only be for a moment.
            val info = read(ctx, file, key) ?: return@withContext memory[file.path]?.takeIf { (k) -> k == key }?.second?.copy(art = null, artMade = 0L)
                ?: Info(MediaFiles.baseName(file.name), null, 0L, null)
            info.art?.let { songs[it] = file.path }
            // Of a file that's gone only its name is known, which mustn't replace a better title. If the file was changed
            // meanwhile, this is about the old one.
            if (file.exists() && key(file) == key) memory[file.path] = key to info
            info
        }
    }

    /** Makes the picture [art] of a song again if it's gone. The queue still points at it, for the notification. */
    suspend fun restore(ctx: Context, art: File) {
        if (art.exists()) return
        val made = songs[art]?.let { load(ctx, File(it)).art } ?: return
        // The song was moved, and its picture has another name since then.
        if (made != art) runCatching { write(art) { made.inputStream().use { from -> from.copyTo(it) } } }
    }

    /** The cover art of [file] in the full player's size, or null when it has none. */
    suspend fun cover(ctx: Context, file: File): File? = withContext(Dispatchers.IO) {
        val small = load(ctx, file).art ?: return@withContext null
        val big = File(small.parentFile, "${key(file)}-full.jpg")
        if (big.exists()) return@withContext big
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.path)
            art(r, file, COVER_PX)?.let { save(it, big); big } ?: small
        } catch (_: Exception) {
            small
        } finally {
            runCatching { r.release() }
        }
    }

    /** Names cached data about [f]; a changed file gets another one. */
    internal fun key(f: File): String = key(f.path, f)

    /** The one [f] had at [path]. */
    private fun key(path: String, f: File): String {
        val raw = "$path|${f.length()}|${f.lastModified()}"
        return MessageDigest.getInstance("SHA-1").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }.take(KEY_LENGTH)
    }

    /**
     * Keeps what's cached about a file that was moved, so the player doesn't lose its cover for a moment. The old copies
     * stay, because the queue still points at the picture.
     */
    fun moved(ctx: Context, from: File, to: File) {
        val old = key(from.path, to)
        val new = key(to)
        // Without a title it isn't known whether the file has none or the same one as its old name, so it's read again.
        val sameName = MediaFiles.baseName(from.name) == MediaFiles.baseName(to.name)
        for (name in listOf("artwork", "waveform")) {
            File(ctx.cacheDir, name).listFiles { f -> f.name.startsWith(old) && (sameName || !f.name.endsWith(KEPT)) }.orEmpty()
                .forEach { f -> runCatching { f.copyTo(File(f.parentFile, new + f.name.removePrefix(old)), overwrite = true) } }
        }
        songs.replaceAll { _, path -> if (path == from.path) to.path else path }
        val info = memory[from.path]?.takeIf { (key) -> key == old }?.second ?: return
        // Without a title in the file it's the file's name, which can have changed.
        val title = if (info.title == MediaFiles.baseName(from.name)) MediaFiles.baseName(to.name) else info.title
        memory[to.path] = new to info.copy(title = title)
        Covers.moved(from.path, to.path, old, new)
    }

    /** After the tags of [file] were changed, which had the key [old] before. It sounds the same, so the waveform is kept. */
    suspend fun changed(ctx: Context, file: File, old: String) = withContext(Dispatchers.IO) {
        val waves = File(ctx.cacheDir, "waveform")
        runCatching { File(waves, old).takeIf { it.exists() }?.copyTo(File(waves, key(file)), overwrite = true) }
        load(ctx, file)
        versions[file.path] = (versions[file.path] ?: 0) + 1
    }

    /**
     * The cached files that [clear] deletes. The songs at the paths in [queue] keep their covers, because the player's
     * notification shows them from there, and the player would make them again right away.
     */
    fun clearable(ctx: Context, queue: List<String>): List<File> {
        val keep = queue.mapTo(hashSetOf()) { key(File(it)) }
        return listOf("artwork", "waveform", "tags").flatMap { dir ->
            File(ctx.cacheDir, dir).listFiles { f -> dir != "artwork" || f.name.take(KEY_LENGTH) !in keep }.orEmpty().toList()
        }
    }

    /** Deletes the covers, waveforms and tags that are cached. What's on the screen is loaded again. */
    fun clear(ctx: Context, queue: List<String>) {
        clearable(ctx, queue).forEach { it.delete() }
        memory.clear()
        Covers.clear()
        cleared++
    }

    /** After a file with the lyrics of [song] was changed. */
    fun lyricsChanged(song: File) { versions[song.path] = (versions[song.path] ?: 0) + 1 }

    /** Null when the file can't be read and has no picture from before. */
    private fun read(ctx: Context, file: File, key: String): Info? {
        val dir = File(ctx.cacheDir, "artwork").apply { mkdirs() }
        val art = File(dir, "$key.jpg")
        val none = File(dir, "$key.none")
        val name = MediaFiles.baseName(file.name)
        val kept = File(dir, key + KEPT)
        // Not without the art or the note that there is none: Android can delete any file in the cache.
        if (art.exists() || none.exists()) runCatching { Json.decodeFromString<Kept>(kept.readText()) }.getOrNull()?.let {
            return Info(it.title ?: name, it.artist, it.durationMs, art.takeIf { f -> f.exists() }, it.quality)
        }
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.path)
            val tags = tags(r, file)
            if (!art.exists() && !none.exists()) {
                val bmp = art(r, file, ART_PX)
                if (bmp != null) save(bmp, art) else none.createNewFile()
            }
            val quality = quality(file, r, tags.lengthMs)
            // Without the quality something went wrong, which may not happen again.
            if (quality != null) runCatching {
                kept.writeText(Json.encodeToString(Kept(tags.title.takeIf { it != name }, tags.artist, tags.lengthMs, quality)))
            }
            return Info(tags.title, tags.artist, tags.lengthMs, art.takeIf { it.exists() }, quality)
        } catch (_: Exception) {
            // Unreadable or not really media: show the file name and the folder icon.
            return if (art.exists()) Info(name, null, 0L, art) else null
        } finally {
            runCatching { r.release() }
        }
    }

    /** Only the tags of [file], which is much faster than [load] when its cover isn't cached. Null when it can't be read. */
    internal fun tags(file: File): SongTags.Tags? {
        memory[file.path]?.takeIf { (key) -> key == key(file) }?.let { (_, i) -> return SongTags.Tags(i.title, i.artist, i.durationMs) }
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(file.path)
            tags(r, file)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    private fun tags(r: MediaMetadataRetriever, file: File): SongTags.Tags {
        val title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
        val artist = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            ?: r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))?.takeIf { it.isNotBlank() }
        val length = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        return SongTags.Tags(title ?: MediaFiles.baseName(file.name), artist, length)
    }

    /** Null when the tracks can't be read, which must not cost the title or the art. */
    private fun quality(file: File, r: MediaMetadataRetriever, durationMs: Long): Quality? {
        val x = MediaExtractor()
        return try {
            x.setDataSource(file.path)
            val tracks = (0 until x.trackCount).map { x.getTrackFormat(it) }
            fun first(type: String) = tracks.firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith(type) == true }
            val audio = first("audio/")
            // An embedded cover can be a video track too, which doesn't make a song a video.
            val video = if (MediaFiles.isVideo(file.name)) first("video/") else null
            MediaQuality.of(
                file.name,
                audioMime = audio?.getString(MediaFormat.KEY_MIME),
                videoMime = video?.getString(MediaFormat.KEY_MIME),
                trackBitRate = audio?.int(MediaFormat.KEY_BIT_RATE),
                sampleRateHz = audio?.int(MediaFormat.KEY_SAMPLE_RATE),
                width = video?.int(MediaFormat.KEY_WIDTH),
                height = video?.int(MediaFormat.KEY_HEIGHT),
            ) { MediaQuality.FileSize(file.length(), r.embeddedPicture?.size?.toLong() ?: 0L, durationMs) }
        } catch (_: Exception) {
            null
        } finally {
            x.release()
        }
    }

    private fun MediaFormat.int(key: String): Int? = if (containsKey(key)) runCatching { getInteger(key) }.getOrNull() else null

    private fun art(r: MediaMetadataRetriever, file: File, px: Int): Bitmap? =
        embedded(r, px) ?: sidecar(file, px) ?: if (MediaFiles.isVideo(file.name)) frame(r, px) else null

    private fun embedded(r: MediaMetadataRetriever, px: Int): Bitmap? =
        r.embeddedPicture?.let { decode(px) { o -> BitmapFactory.decodeByteArray(it, 0, it.size, o) } }

    private fun sidecar(file: File, px: Int): Bitmap? {
        val siblings = file.parentFile?.list()?.toList() ?: return null
        val name = MediaFiles.sidecar(file.name, siblings) ?: return null
        val path = File(file.parentFile, name).path
        return decode(px) { o -> BitmapFactory.decodeFile(path, o) }
    }

    private fun frame(r: MediaMetadataRetriever, px: Int): Bitmap? = runCatching { r.frameAtTime }.getOrNull()?.let { scale(it, px) }

    /** Decodes in two passes: bounds first, then sampled down to about [px]. */
    private inline fun decode(px: Int, block: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        block(bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= px) sample *= 2
        return block(BitmapFactory.Options().apply { inSampleSize = sample })?.let { scale(it, px) }
    }

    private fun scale(b: Bitmap, px: Int): Bitmap {
        val big = maxOf(b.width, b.height)
        if (big <= px) return b
        val f = px.toFloat() / big
        return Bitmap.createScaledBitmap(b, (b.width * f).toInt().coerceAtLeast(1), (b.height * f).toInt().coerceAtLeast(1), true)
    }

    private fun save(b: Bitmap, to: File) = write(to) { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }

    private inline fun write(to: File, block: (OutputStream) -> Unit) {
        // Its own name each time, because a list and the player can save the same picture at once.
        val tmp = File.createTempFile("save", ".tmp", to.parentFile)
        tmp.outputStream().use(block)
        tmp.renameTo(to)
    }
}
