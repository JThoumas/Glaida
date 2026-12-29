package app.glaida.data

import android.media.MediaScannerConnection
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.mutableStateMapOf
import app.glaida.GlaidaApp
import app.glaida.update.YtDlpEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Changes the tags and the covers of songs, each in its own way. Songs that can't be changed are left out. It runs in the
 * app scope, so leaving the screen doesn't stop it halfway, and not while songs are moved. [saved] is said about a single song.
 */
fun GlaidaApp.editSongs(changes: Map<File, TagChanges>, saved: String = TAGS_SAVED): Job = appScope.launch {
    val songs = changes.filter { (song, change) -> TagWriter.canEdit(song.name) && !change.isEmpty }
    if (songs.isEmpty()) return@launch
    val results = fileWork.withLock { edit(songs) }
    withContext(Dispatchers.Main) { Toast.makeText(this@editSongs, editText(results, saved), Toast.LENGTH_LONG).show() }
}

private const val TAGS_SAVED = "Tags saved"

/** The songs whose lyrics are being saved, and how often. Only for the main thread. */
private val savingLyrics = mutableStateMapOf<String, Int>()

fun savingLyrics(path: String): Boolean = path in savingLyrics

/** Saves the lyrics [text] of [song] to where they came [from], see [Lyrics.target]. Without any text they're removed. */
fun GlaidaApp.saveLyrics(song: File, text: String, from: Lyrics.Source?) {
    savingLyrics.merge(song.path, 1, Int::plus)
    val said = if (text.isBlank()) "Lyrics removed" else "Lyrics saved"
    val file = Lyrics.target(song, from)
    val job = if (file == null) editSongs(mapOf(song to TagChanges(mapOf(SongDetails.Tag.Lyrics to text))), said) else appScope.launch {
        // The lyrics [from] the tags of a song that can't be changed aren't in this file.
        val ok = fileWork.withLock { withContext(Dispatchers.IO) { Lyrics.write(file, text, from?.takeIf { it.file != null }?.text) } }
        withContext(Dispatchers.Main) {
            if (ok) MediaInfo.lyricsChanged(song)
            Toast.makeText(this@saveLyrics, if (ok) said else "Couldn't save ${file.name}", Toast.LENGTH_LONG).show()
        }
    }
    appScope.launch(Dispatchers.Main) { job.join(); savingLyrics.merge(song.path, -1) { a, b -> (a + b).takeIf { it > 0 } } }
}

/** Saves [found] for the songs that still have no lyrics, without a message. Returns how many couldn't be saved. */
suspend fun GlaidaApp.addLyrics(found: Map<File, String>): Int = fileWork.withLock {
    // Looking them up can take minutes, and the user's own from that time stay.
    val lyrics = found.filterKeys { Lyrics.load(it) == null }
    val (inFiles, inTags) = lyrics.entries.partition { Lyrics.target(it.key, null) != null }
    val written = withContext(Dispatchers.IO) {
        inFiles.count { (song, text) -> Lyrics.write(Lyrics.target(song, null)!!, text, null).also { if (it) MediaInfo.lyricsChanged(song) } }
    }
    val edited = if (inTags.isEmpty()) 0
    else edit(inTags.associate { (song, text) -> song to TagChanges(mapOf(SongDetails.Tag.Lyrics to text)) }).count { it == SongEdit.Result.Done }
    lyrics.size - written - edited
}

private suspend fun GlaidaApp.edit(songs: Map<File, TagChanges>): List<SongEdit.Result> {
    if (runCatching { awaitReady() }.isFailure) return songs.keys.map { SongEdit.Result.Failed }
    val scan = mutableListOf<String>()
    val results = withContext(Dispatchers.IO) {
        songs.keys.mapNotNull { it.parentFile }.distinct().forEach(SongEdit::clean)
        TagWriter(YtDlpEngine.python(this@edit)).use { writer ->
            // A shared picture file goes once all its songs are saved, and before their covers are read again.
            val (bare, others) = songs.keys.partition { songs.getValue(it).cover == NewCover.None }
            (SongEdit.sharing(bare) + others.map(::listOf)).flatMap { group ->
                val keys = group.associateWith(MediaInfo::key)
                val results = group.associateWith { song ->
                    SongEdit.run(song) { copy ->
                        runCatching { writer.write(copy, songs.getValue(song)) }.onFailure { Log.w("EditSongs", "Couldn't write the tags", it) }.getOrThrow()
                    }
                }
                val done = results.filterValues { it == SongEdit.Result.Done }.keys
                SongEdit.deletePictures(done.filter { songs.getValue(it).cover == NewCover.None }).forEach { scan += it.path }
                for (song in done) {
                    scan += song.path
                    MediaInfo.changed(this@edit, song, keys.getValue(song))
                    // Right away, because the player can seek in a song at any time, and it opens the file again for that.
                    changedFiles.emit(setOf(song.path))
                }
                results.values
            }
        }
    }
    if (scan.isNotEmpty()) MediaScannerConnection.scanFile(this, scan.toTypedArray(), null, null)
    return results
}

/** What to say when it's over. */
internal fun editText(results: List<SongEdit.Result>, saved: String = TAGS_SAVED): String {
    fun songs(n: Int) = if (n == 1) "1 song" else "$n songs"
    val done = results.count { it == SongEdit.Result.Done }
    val said = when {
        done == results.size -> if (done == 1) saved else "Changed ${songs(done)}"
        done == 0 -> "Couldn't change ${songs(results.size)}"
        else -> "Changed $done of ${songs(results.size)}"
    }
    return if (SongEdit.Result.NoSpace in results) "$said. There isn't enough free storage." else said
}
