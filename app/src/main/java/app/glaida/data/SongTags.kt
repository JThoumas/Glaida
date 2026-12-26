package app.glaida.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/**
 * The tags that a folder can be sorted by. Reading them takes seconds for some hundred songs, so each folder has a small
 * file with them in `cacheDir/tags`. A song that has changed is read again.
 */
object SongTags {
    @Serializable
    data class Tags(val title: String, val artist: String?, val lengthMs: Long)

    @Serializable
    private data class Kept(val bytes: Long, val modified: Long, val tags: Tags)

    /** The tags of [files], which are all in [dir]. Those that can't be read are left out. */
    suspend fun load(ctx: Context, dir: File, files: List<File>): Map<File, Tags> {
        val name = MessageDigest.getInstance("SHA-1").digest(dir.path.toByteArray()).joinToString("") { "%02x".format(it) }
        return load(File(File(ctx.cacheDir, "tags"), "$name.json"), files, MediaInfo::tags)
    }

    internal suspend fun load(cache: File, files: List<File>, read: (File) -> Tags?): Map<File, Tags> = withContext(Dispatchers.IO) {
        val old = runCatching { Json.decodeFromString<Map<String, Kept>>(cache.readText()) }.getOrDefault(emptyMap())
        val turns = Semaphore(4)
        val new = coroutineScope {
            files.map { f ->
                async {
                    val bytes = f.length(); val modified = f.lastModified()
                    val kept = old[f.name]?.takeIf { it.bytes == bytes && it.modified == modified }
                    f to (kept ?: turns.withPermit { read(f) }?.let { Kept(bytes, modified, it) })
                }
            }.awaitAll()
        }.mapNotNull { (f, kept) -> kept?.let { f to it } }.toMap()
        val keep = new.mapKeys { it.key.name }
        // Without it the next time only takes longer.
        if (keep != old) runCatching {
            cache.parentFile?.mkdirs()
            // Its own name each time, because the list and the queue can save at once.
            val tmp = File.createTempFile("save", ".tmp", cache.parentFile)
            tmp.writeText(Json.encodeToString(keep))
            tmp.renameTo(cache)
        }
        new.mapValues { it.value.tags }
    }
}
