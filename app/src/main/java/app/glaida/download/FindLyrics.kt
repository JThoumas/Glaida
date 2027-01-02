package app.glaida.download

import app.glaida.R
import app.glaida.data.LrcLib
import app.glaida.data.LrcLib.Answer
import app.glaida.data.MediaFiles
import app.glaida.data.UiText
import app.glaida.data.db.LinkedSong
import app.glaida.download.RecentLyrics.Lookup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.File

/** The lyrics that were found, and what came of every song. */
internal data class FoundLyrics<T>(val texts: Map<T, String>, val results: Map<T, LyricsResult>)

/** The longest that a download waits when LRCLIB gets too many requests. */
private const val MAX_WAIT_MS = 120_000L

/**
 * Looks for the lyrics of [songs], one after another, and takes only clear matches, because nobody checks them. After two
 * failures in a row it stops, so that a long playlist doesn't wait for a site that is down. [show] gets the number of the song.
 * The lyrics go into [texts] right away, so the ones found so far are there when it's canceled. [onResult] gets what came of each
 * song that was looked up, as soon as it's known. What [recent] has isn't asked for again.
 */
internal suspend fun <T> findLyrics(
    songs: List<T>, about: suspend (T) -> LrcLib.Song, search: suspend (String) -> Answer,
    texts: MutableMap<T, String> = linkedMapOf(), onResult: (T, LyricsResult) -> Unit = { _, _ -> }, recent: RecentLyrics = RecentLyrics(),
    show: (Int) -> Unit = {},
): FoundLyrics<T> {
    // Also for the ones it doesn't get to.
    val results = songs.associateWithTo(linkedMapOf()) { LyricsResult.Failed }
    fun result(song: T, result: LyricsResult) { results[song] = result; onResult(song, result) }
    var inARow = 0
    for ((i, song) in songs.withIndex()) {
        if (inARow == 2) break
        show(i + 1)
        // One file that can't be read says nothing about the others.
        val known = try { about(song) } catch (e: CancellationException) { throw e } catch (_: Exception) { result(song, LyricsResult.Failed); continue }
        if (!LrcLib.canMatch(known)) { result(song, LyricsResult.None); continue }
        var found = recent.lookUp(known, search)
        if (found is Lookup.Failed && found.waitMs in 1..MAX_WAIT_MS) {
            delay(found.waitMs)
            found = recent.lookUp(known, search)
        }
        inARow = if (found is Lookup.Failed) inARow + 1 else 0
        when (found) {
            is Lookup.Failed -> result(song, LyricsResult.Failed)
            is Lookup.None -> result(song, LyricsResult.None)
            is Lookup.Found -> { texts[song] = found.text; result(song, LyricsResult.Saved) }
        }
    }
    return FoundLyrics(texts, results)
}

/** Whether a download of [song] would get lyrics. If so, they're in [recent] for it. */
internal suspend fun hasLyrics(
    song: LrcLib.Song, search: suspend (String) -> Answer = LrcLib::search, recent: RecentLyrics = RecentLyrics.shared,
): LyricsResult = findLyrics(listOf(song), { it }, search, recent = recent).results.getValue(song)

/**
 * The files of the [songs] of a playlist among [files] that have no lyrics. Not those with the paths in [done], in lowercase, which
 * the sync has just looked up. That's checked first, because [hasLyrics] has to read the file.
 */
internal suspend fun withoutLyrics(songs: List<LinkedSong>, files: List<File>, done: Set<String>, hasLyrics: suspend (File) -> Boolean): List<File> {
    val names = songs.mapTo(hashSetOf()) { it.name }
    return files.filter { it.name in names && MediaFiles.isMedia(it.name) && !MediaFiles.isVideo(it.name) }
        .filter { it.path.lowercase() !in done }
        // One that can't be read can't get any either.
        .filter { try { !hasLyrics(it) } catch (e: CancellationException) { throw e } catch (_: Exception) { false } }
}

/**
 * The [found] lyrics without those for files that are about another song by now, because their tags were edited during the lookup.
 * [asked] is what was looked up for a file, and [about] what it's about now.
 */
internal suspend fun stillFor(found: Map<File, String>, asked: Map<File, LrcLib.Song>, about: suspend (File) -> LrcLib.Song): Map<File, String> =
    found.filter { (file, _) ->
        val before = asked[file] ?: return@filter true
        try { about(file) == before } catch (e: CancellationException) { throw e } catch (_: Exception) { true }
    }

/** How many songs of a playlist the files with these [paths] are. A copy in another folder of the playlist has the same name. */
internal fun countSongs(paths: Collection<String>): Int = paths.distinctBy { File(it).name }.size

/** What a download says about the lyrics of its songs at its end, or null if all have some. A [sync] has more songs than these. */
internal fun lyricsText(songs: Collection<LyricsResult>, sync: Boolean = false): UiText? {
    val without = songs.count { it == LyricsResult.None }
    val failed = songs.count { it == LyricsResult.Failed }
    return when {
        without + failed == 0 -> null
        songs.size == 1 && !sync -> UiText(if (failed > 0) R.string.lyrics_failed else R.string.lyrics_none)
        else -> UiText.joined(
            UiText.count(R.plurals.songs_without_lyrics, without).takeIf { without > 0 },
            UiText.count(R.plurals.songs_lyrics_failed, failed).takeIf { failed > 0 },
        )
    }
}

/** With their files among the [songs] that lyrics are looked for. [paths] are the files that yt-dlp told, by archive key. */
internal fun List<TaskItem>.withFiles(paths: Map<String, String>, songs: Set<String>): List<TaskItem> =
    if (songs.isEmpty()) this else map { it.copy(file = paths[it.key]?.takeIf(songs::contains)) }

/**
 * The songs that a sync shows, with the ones in [files], which were there before, in the order of the playlist. [songs] has the key
 * of each file, and [entries] is the playlist. A song that's in the list already isn't added again.
 */
internal fun List<TaskItem>.withExisting(files: List<String>, songs: List<LinkedSong>, entries: List<PlaylistEntry>): List<TaskItem> {
    val keys = songs.associate { it.name to it.key }
    val byKey = entries.associateBy { it.archiveKey }
    return files.fold(this) { items, path ->
        val name = File(path).name
        val key = keys[name]
        val at = if (key == null) -1 else items.indexOfFirst { it.key == key && it.file == null }
        if (at >= 0) return@fold items.mapIndexed { i, item -> if (i == at) item.copy(file = path) else item }
        val entry = key?.let(byKey::get)
        val title = entry?.takeUnless { it.isUntitled }?.title ?: MediaFiles.baseName(name)
        items + TaskItem(entry?.index ?: Int.MAX_VALUE, title, key, ItemStatus.There, UiText(R.string.already_in_this_folder), path)
    }.sortedBy { it.index }
}

/**
 * This download after its songs were looked up. [found] is what came of them, by their key in [TaskState.lyrics], and the files in
 * [unsaved] couldn't be changed. What the user did in the meantime stays.
 */
internal fun TaskState.withResults(found: Map<String, LyricsResult>, unsaved: Set<String> = emptySet()): TaskState =
    copy(lyrics = lyrics.mapValues { (song, l) ->
        SongLyrics(l.files.mapValues { (path, known) -> known ?: if (path in unsaved) LyricsResult.Failed else found[song] ?: LyricsResult.Failed })
    })

/** These downloads after the file at [path], which can be any copy of a song, got lyrics, or lost them if it [has] none now. */
internal fun List<TaskState>.withLyrics(path: String, has: Boolean): List<TaskState> = map { t ->
    t.copy(lyrics = t.lyrics.mapValues { (_, l) ->
        SongLyrics(l.files.mapValues { (file, known) ->
            when {
                // Shared storage ignores case.
                !file.equals(path, ignoreCase = true) -> known
                has -> LyricsResult.Saved
                // One that couldn't be looked up is still open.
                else -> if (known == LyricsResult.Saved) LyricsResult.None else known
            }
        })
    })
}
