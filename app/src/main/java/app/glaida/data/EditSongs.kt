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
 * Changes the tags and the cover of [files]. Songs that can't be changed are left out. It runs in the app scope, so leaving
 * the screen doesn't stop it halfway, and not while songs are moved.
 */
fun GlaidaApp.editSongs(files: Collection<File>, changes: TagChanges): Job = appScope.launch {
    val songs = files.distinct().filter { TagWriter.canEdit(it.name) }
    if (songs.isEmpty() || changes.isEmpty) return@launch
    val results = fileWork.withLock { edit(songs, changes) }
    withContext(Dispatchers.Main) { Toast.makeText(this@editSongs, editText(results), Toast.LENGTH_LONG).show() }
}

private suspend fun GlaidaApp.edit(songs: List<File>, changes: TagChanges): List<SongEdit.Result> {
    if (runCatching { awaitReady() }.isFailure) return songs.map { SongEdit.Result.Failed }
    val scan = mutableListOf<String>()
    val results = withContext(Dispatchers.IO) {
        songs.mapNotNull { it.parentFile }.distinct().forEach(SongEdit::clean)
        TagWriter(YtDlpEngine.python(this@edit)).use { writer ->
            songs.map { song ->
                val key = MediaInfo.key(song)
                val result = SongEdit.run(song) { copy ->
                    runCatching { writer.write(copy, changes) }.onFailure { Log.w("EditSongs", "Couldn't write the tags", it) }.getOrThrow()
                }
                if (result == SongEdit.Result.Done) {
                    scan += song.path
                    if (changes.cover == NewCover.None) SongEdit.deletePicture(song)?.let { scan += it.path }
                    MediaInfo.changed(this@edit, song, key)
                    // After each song, because the player can seek in one at any time, and it opens the file again for that.
                    changedFiles.emit(setOf(song.path))
                }
                result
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
