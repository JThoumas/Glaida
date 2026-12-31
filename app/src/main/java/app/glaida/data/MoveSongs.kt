package app.glaida.data

import android.media.MediaScannerConnection
import android.widget.Toast
import app.glaida.GlaidaApp
import app.glaida.R
import app.glaida.data.db.Destination
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** One at a time, so two of them never want the same free name, and a song isn't moved while its tags are saved or its download is deleted. */
internal val fileWork = Mutex()

/** Copying more than this takes long enough to say that it has started. */
private const val SLOW_BYTES = 50_000_000L

/**
 * Moves [files] to the folder [to], or copies them there, with their covers and subtitles. The history and the play queue
 * follow a moved file. It runs in the app scope, so leaving the screen doesn't stop it halfway.
 */
fun GlaidaApp.transferSongs(files: Collection<File>, to: Destination, copy: Boolean): Job = appScope.launch { fileWork.withLock { transfer(files, to, copy) } }

private suspend fun GlaidaApp.transfer(files: Collection<File>, to: Destination, copy: Boolean) {
    suspend fun say(text: UiText) = withContext(Dispatchers.Main) { Toast.makeText(this@transfer, text.text(this@transfer), Toast.LENGTH_LONG).show() }
    val dir = File(to.path)
    val groups = withContext(Dispatchers.IO) { SongTransfer.plan(files, dir, copy) }
    if (groups.isEmpty()) return
    val bytes = withContext(Dispatchers.IO) { SongTransfer.bytesToCopy(groups) }
    if (!withContext(Dispatchers.IO) { Storage.ensureDir(to.path) }) return say(UiText(R.string.could_not_open, to.name))
    if (withContext(Dispatchers.IO) { dir.usableSpace } < bytes) return say(UiText(R.string.not_enough_storage, Storage.humanSize(bytes)))
    if (bytes > SLOW_BYTES) say(UiText(if (copy) R.string.copying_to else R.string.moving_to, to.name))

    val results = groups.map { group ->
        val r = withContext(Dispatchers.IO) {
            SongTransfer.run(group).also { r -> r.moved.filter { MediaFiles.isMedia(File(it.to).name) }.forEach { MediaInfo.moved(this@transfer, File(it.from), File(it.to)) } }
        }
        // After each song, because the queue can reach a moved one at any time. For a copy it only refreshes the lists.
        val paths = r.moved.associate { it.from to it.to }
        movedFiles.emit(paths)
        downloads.moved(paths)
        Folders.relinkHistory(db, r.moved)
        r
    }
    val changed = results.flatMap { r -> r.moved.flatMap { listOf(it.from, it.to) } + r.copied }
    if (changed.isNotEmpty()) MediaScannerConnection.scanFile(this@transfer, changed.toTypedArray(), null, null)
    say(transferText(copy, to.name, done = results.sumOf { it.done }, failed = results.sumOf { it.failed }, leftover = results.sumOf { it.leftover }))
}

/** What to say when it's over. */
internal fun transferText(copy: Boolean, folder: String, done: Int, failed: Int, leftover: Int): UiText {
    val said = when {
        done == 0 -> UiText.count(if (copy) R.plurals.could_not_copy_files else R.plurals.could_not_move_files, failed)
        failed > 0 -> UiText.count(if (copy) R.plurals.copied_some_files else R.plurals.moved_some_files, done + failed, done, folder)
        else -> UiText.count(if (copy) R.plurals.copied_files else R.plurals.moved_files, done, folder)
    }
    return if (leftover == 0) said else UiText.Joined(listOf(said, UiText.count(R.plurals.files_left_behind, leftover)), ". ")
}
