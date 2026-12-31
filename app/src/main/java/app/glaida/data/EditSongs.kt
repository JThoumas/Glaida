package app.glaida.data

import android.media.MediaScannerConnection
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.mutableStateMapOf
import app.glaida.GlaidaApp
import app.glaida.R
import app.glaida.update.YtDlpEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Changes the tags and the covers of songs, each in its own way. Songs that can't be changed are left out. It runs in the
 * app scope, so leaving the screen doesn't stop it halfway, and not while songs are moved.
 */
fun GlaidaApp.editSongs(changes: Map<File, TagChanges>): Job = appScope.launch {
    val songs = changes.filter { (song, change) -> TagWriter.canEdit(song.name) && !change.isEmpty }
    if (songs.isEmpty()) return@launch
    val results = fileWork.withLock { edit(songs) }
    withContext(Dispatchers.Main) { Toast.makeText(this@editSongs, editText(results).text(this@editSongs), Toast.LENGTH_LONG).show() }
}

private val TAGS_SAVED = UiText(R.string.tags_saved)

/** The songs whose lyrics are being saved, and how often. Only for the main thread. */
private val savingLyrics = mutableStateMapOf<String, Int>()

fun savingLyrics(path: String): Boolean = path in savingLyrics

/**
 * Saves the lyrics [text] of [song] to where they came [from], see [Lyrics.target], and for the copies of the song that have
 * none. Without any text they're removed, but only from this one.
 */
fun GlaidaApp.saveLyrics(song: File, text: String, from: Lyrics.Source?) {
    savingLyrics.merge(song.path, 1, Int::plus)
    val file = Lyrics.target(song, from)
    val own = appScope.async {
        if (file == null) editText(fileWork.withLock { edit(mapOf(song to TagChanges(mapOf(SongDetails.Tag.Lyrics to text)))) }, LYRICS_SAVED)
        else {
            // The lyrics [from] the tags of a song that can't be changed aren't in this file.
            val ok = fileWork.withLock {
                withContext(Dispatchers.IO) { Lyrics.write(file, text, from?.takeIf { it.file != null }?.text) }.also {
                    if (it) withContext(Dispatchers.Main) { MediaInfo.lyricsChanged(song) }
                    // Before the song can be moved or saved again, or the card would miss it.
                    if (it) tellDownloads(song)
                }
            }
            if (ok) LYRICS_SAVED else UiText(R.string.could_not_save, file.name)
        }
    }
    appScope.launch(Dispatchers.Main) {
        fun say(what: UiText) = Toast.makeText(this@saveLyrics, what.text(this@saveLyrics), Toast.LENGTH_LONG).show()
        val said = try { own.await() } finally { savingLyrics.merge(song.path, -1) { a, b -> (a + b).takeIf { it > 0 } } }
        if (said != LYRICS_SAVED || text.isBlank()) return@launch say(if (said == LYRICS_SAVED) UiText(R.string.lyrics_removed) else said)
        val copies = appScope.async { addToCopies(listOf(song)) }
        // Finding them can take a while the first time, and the song itself is saved already.
        val soon = withTimeoutOrNull(1000) { copies.await() }
        say(lyricsSavedText(soon ?: 0))
        if (soon == null) copies.await().let { if (it > 0) say(lyricsSavedText(it)) }
    }
}

private val LYRICS_SAVED = UiText(R.string.lyrics_saved)

internal fun lyricsSavedText(copies: Int): UiText = if (copies == 0) LYRICS_SAVED else UiText.count(R.plurals.lyrics_saved_copies, copies)

/** One search at a time, so that several downloads don't read the same tags at once. */
private val copyWork = Mutex()

/**
 * Saves the lyrics of these [songs] also for their copies in all of Glaida's folders, if they have none. Returns how many got
 * some. The songs themselves are done, so nothing that goes wrong here matters to them.
 */
suspend fun GlaidaApp.addToCopies(songs: Collection<File>): Int = copyWork.withLock {
    try {
        val open = linkedMapOf<File, String>()
        SongCopies.find(this, songs, db.destinations().getAll().map { File(it.path) }).forEach { (song, copies) ->
            // The ones it has now, because the user can have changed or removed them during the search.
            val text = if (copies.isEmpty()) null else Lyrics.source(song)?.text
            if (text != null) copies.filter { Lyrics.load(it) == null }.forEach { open.putIfAbsent(it, text) }
        }
        if (open.isEmpty()) 0 else open.size - addLyrics(open).size
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("EditSongs", "Lyrics for copies", e)
        0
    }
}

/** Saves [found] for the songs that still have no lyrics, without a message. Returns the ones that couldn't be saved. */
suspend fun GlaidaApp.addLyrics(found: Map<File, String>): Set<File> = fileWork.withLock {
    // Looking them up can take minutes, and the user's own from that time stay.
    val lyrics = found.filterKeys { Lyrics.load(it) == null }
    val (inFiles, inTags) = lyrics.entries.partition { Lyrics.target(it.key, null) != null }
    withContext(Dispatchers.IO) {
        inFiles.forEach { (song, text) -> if (Lyrics.write(Lyrics.target(song, null)!!, text, null)) { MediaInfo.lyricsChanged(song); tellDownloads(song) } }
    }
    if (inTags.isNotEmpty()) edit(inTags.associate { (song, text) -> song to TagChanges(mapOf(SongDetails.Tag.Lyrics to text)) })
    lyrics.keys.filterTo(hashSetOf()) { Lyrics.load(it) == null }
}

/** The card of a download shows which songs have lyrics. A song can still have some elsewhere after they're removed from one place. */
private suspend fun GlaidaApp.tellDownloads(song: File) = downloads.lyricsChanged(song.path, has = Lyrics.load(song) != null)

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
                    if (SongDetails.Tag.Lyrics in songs.getValue(song).tags) tellDownloads(song)
                }
                results.values
            }
        }
    }
    if (scan.isNotEmpty()) MediaScannerConnection.scanFile(this, scan.toTypedArray(), null, null)
    return results
}

/** What to say when it's over. */
internal fun editText(results: List<SongEdit.Result>, saved: UiText = TAGS_SAVED): UiText {
    val done = results.count { it == SongEdit.Result.Done }
    val said = when {
        done == results.size -> if (done == 1) saved else UiText.count(R.plurals.changed_songs, done)
        done == 0 -> UiText.count(R.plurals.could_not_change_songs, results.size)
        else -> UiText.count(R.plurals.changed_some_songs, results.size, done)
    }
    return if (SongEdit.Result.NoSpace in results) UiText.Joined(listOf(said, UiText(R.string.no_free_storage)), ". ") else said
}
