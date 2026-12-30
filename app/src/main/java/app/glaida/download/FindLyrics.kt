package app.glaida.download

import app.glaida.data.LrcLib
import app.glaida.data.LrcLib.Answer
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
 * song that was looked up, as soon as it's known.
 */
internal suspend fun <T> findLyrics(
    songs: List<T>, about: suspend (T) -> LrcLib.Song, search: suspend (String) -> Answer,
    texts: MutableMap<T, String> = linkedMapOf(), onResult: (T, LyricsResult) -> Unit = { _, _ -> }, show: (Int) -> Unit = {},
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
        val query = LrcLib.query(known)
        var answer = search(query)
        if (answer is Answer.Failed && answer.waitMs in 1..MAX_WAIT_MS) {
            delay(answer.waitMs)
            answer = search(query)
        }
        when (answer) {
            is Answer.Failed -> { inARow++; result(song, LyricsResult.Failed) }
            is Answer.Results -> {
                inARow = 0
                val (list, clear) = LrcLib.rank(known, answer.list)
                if (clear > 0) texts[song] = list[0].text
                result(song, if (clear > 0) LyricsResult.Saved else LyricsResult.None)
            }
        }
    }
    return FoundLyrics(texts, results)
}

/** Whether a download of [song] would get lyrics. */
internal suspend fun hasLyrics(song: LrcLib.Song, search: suspend (String) -> Answer = LrcLib::search): LyricsResult =
    findLyrics(listOf(song), { it }, search).results.getValue(song)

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

/** With the [lyrics] of the new files, by path. [names] are the names of the files that yt-dlp told, by archive key. */
internal fun List<TaskItem>.withLyrics(names: Map<String, String>, lyrics: Map<String, LyricsResult>): List<TaskItem> {
    if (lyrics.isEmpty()) return this
    val byName = lyrics.mapKeys { File(it.key).name }
    return map { it.copy(lyrics = names[it.key]?.let(byName::get)) }
}
