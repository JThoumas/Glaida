package app.glaida.download

import app.glaida.data.LrcLib
import app.glaida.data.LrcLib.Answer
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

/** What a download says about the lyrics of its songs at its end, or null if all of them have some. */
internal fun lyricsText(songs: Collection<LyricsResult>): String? {
    val without = songs.count { it == LyricsResult.None }
    val failed = songs.count { it == LyricsResult.Failed }
    return when {
        without + failed == 0 -> null
        songs.size == 1 -> if (failed > 0) "couldn't get lyrics" else "no lyrics found"
        else -> listOfNotNull(
            "$without without lyrics".takeIf { without > 0 },
            "couldn't get lyrics for $failed".takeIf { failed > 0 },
        ).joinToString(" · ")
    }
}

/** With their files among the [paths] that lyrics were looked for. [names] are the names of the files that yt-dlp told, by archive key. */
internal fun List<TaskItem>.withFiles(names: Map<String, String>, paths: Collection<String>): List<TaskItem> {
    if (paths.isEmpty()) return this
    val byName = paths.associateBy { File(it).name }
    return map { it.copy(file = names[it.key]?.let(byName::get)) }
}

/** These downloads after the song at [path] got lyrics, or lost them if it [has] none now. */
internal fun List<TaskState>.withLyrics(path: String, has: Boolean): List<TaskState> = map { t ->
    // Shared storage ignores case.
    val known = t.lyrics.keys.firstOrNull { it.equals(path, ignoreCase = true) } ?: return@map t
    // One that couldn't be looked up is still open.
    if (!has && t.lyrics[known] != LyricsResult.Saved) t else t.copy(lyrics = t.lyrics + (known to if (has) LyricsResult.Saved else LyricsResult.None))
}
