package app.glaida.data

import android.media.MediaScannerConnection
import android.util.Log
import android.widget.Toast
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
 * app scope, so leaving the screen doesn't stop it halfway, and not while songs are moved.
 */
fun GlaidaApp.editSongs(changes: Map<File, TagChanges>): Job = appScope.launch {
    val songs = changes.filter { (song, change) -> TagWriter.canEdit(song.name) && !change.isEmpty }
    if (songs.isEmpty()) return@launch
    val results = fileWork.withLock { edit(songs) }
    withContext(Dispatchers.Main) { Toast.makeText(this@editSongs, editText(results), Toast.LENGTH_LONG).show() }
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
internal fun editText(results: List<SongEdit.Result>): String {
    fun songs(n: Int) = if (n == 1) "1 song" else "$n songs"
    val done = results.count { it == SongEdit.Result.Done }
    val said = when {
        done == results.size -> if (done == 1) "Tags saved" else "Changed ${songs(done)}"
        done == 0 -> "Couldn't change ${songs(results.size)}"
        else -> "Changed $done of ${songs(results.size)}"
    }
    return if (SongEdit.Result.NoSpace in results) "$said. There isn't enough free storage." else said
}
