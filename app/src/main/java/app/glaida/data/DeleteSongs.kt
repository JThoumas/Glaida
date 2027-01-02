package app.glaida.data

import android.media.MediaScannerConnection
import android.widget.Toast
import app.glaida.GlaidaApp
import app.glaida.R
import app.glaida.data.db.HistoryItem
import app.glaida.data.db.LinkedPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Deletes [files] from the phone with their covers and subtitles, and takes them out of the history, the play queue and
 * the list of downloads. Also removes the [entries] of the history, except those whose file couldn't be deleted. It runs in the app
 * scope, so closing a dialog or leaving the screen doesn't stop it halfway.
 */
fun GlaidaApp.deleteSongs(files: Collection<File>, entries: List<HistoryItem> = emptyList()): Job = appScope.launch { delete(files, entries) }

/**
 * Deletes the files that the download with this [id] made. It waits for a move to end and only then reads their paths, or a
 * file on its way to another folder would stay there.
 */
fun GlaidaApp.deleteDownload(id: String): Job = appScope.launch {
    fileWork.withLock { delete(downloads.tasks.value.firstOrNull { it.id == id }?.deletable.orEmpty().map(::File), emptyList()) }
}

/** Unlinks the playlist [link] and deletes the songs that came from it. */
fun GlaidaApp.deletePlaylist(link: LinkedPlaylist): Job = appScope.launch {
    val before = downloads.filesOf(link).files
    // Not with the lock, because a sync takes it for its last steps.
    downloads.stopSync(link)
    fileWork.withLock {
        // Unlinking forgets which ones they are.
        val files = (before + downloads.filesOf(link).files).distinct()
        downloads.unlink(link)
        delete(files, emptyList())
    }
}

private suspend fun GlaidaApp.delete(files: Collection<File>, entries: List<HistoryItem>) {
    val result = withContext(Dispatchers.IO) { MediaDelete.run(files) }
    val gone = result.deleted.toSet()
    // First, so the queue and the lists let go of the files even if the history can't be changed.
    deletedFiles.emit(gone)
    downloads.forget(gone)
    db.history().deleteFiles(gone)
    db.plays().deleteFiles(gone)
    db.history().deleteAll(entries.filter { e -> e.filePath.let { it == null || File(it).path in gone } }.map { it.id })
    if (gone.isNotEmpty()) MediaScannerConnection.scanFile(this, gone.toTypedArray(), null, null)
    if (result.failed > 0) withContext(Dispatchers.Main) {
        Toast.makeText(this@delete, UiText.count(R.plurals.could_not_delete_files, result.failed).text(this@delete), Toast.LENGTH_LONG).show()
    }
}
