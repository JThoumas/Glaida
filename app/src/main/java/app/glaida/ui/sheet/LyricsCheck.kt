package app.glaida.ui.sheet

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import app.glaida.R
import app.glaida.data.LrcLib
import app.glaida.data.UiText
import app.glaida.download.LyricsResult
import app.glaida.download.PlaylistEntry
import app.glaida.download.RecentLyrics
import app.glaida.download.hasLyrics

/** Looks up which songs of a playlist have lyrics before they're downloaded. Songs go by their [PlaylistEntry.index]. */
internal class LyricsCheck(results: Map<Int, LyricsResult> = emptyMap()) {
    /** What came of the songs so far. */
    var results by mutableStateOf(results)
        private set

    /** The next of the [chosen] songs to look up, or null if that's done. Without a length, a song can't be told from others. */
    fun next(chosen: List<PlaylistEntry>): PlaylistEntry? = chosen.firstOrNull { it.song != null && it.index !in results }

    /** Lets those that couldn't be looked up have another try. */
    fun retry() { results = results.filterValues { it != LyricsResult.Failed } }

    /**
     * Looks up the [chosen] songs one after another. They can change meanwhile, and none is looked up twice. After two failures
     * in a row it gives up on the rest, because LRCLIB can't be reached then.
     */
    suspend fun run(chosen: () -> List<PlaylistEntry>, search: suspend (String) -> LrcLib.Answer = LrcLib::search, recent: RecentLyrics = RecentLyrics.shared) {
        var inARow = 0
        while (true) {
            val next = next(chosen()) ?: return
            val result = hasLyrics(next.song!!, search, recent)
            inARow = if (result == LyricsResult.Failed) inARow + 1 else 0
            results = results + (next.index to result)
            if (inARow >= 2) results = chosen().filter { it.song != null }.associate { it.index to LyricsResult.Failed } + results
        }
    }

    companion object {
        /** Each result after its song. */
        val Saver = listSaver<LyricsCheck, Int>(
            save = { c -> c.results.flatMap { (song, result) -> listOf(song, result.ordinal) } },
            restore = { l -> LyricsCheck(l.chunked(2).associate { (song, result) -> song to LyricsResult.entries[result] }) },
        )
    }
}

/** What's known about the lyrics of the [chosen] songs, or null if there are none. */
internal fun lyricsStatus(chosen: List<PlaylistEntry>, check: LyricsCheck): UiText? {
    if (chosen.isEmpty()) return null
    val results = chosen.mapNotNull { check.results[it.index] }
    if (check.next(chosen) != null) return UiText(R.string.checking_lyrics, results.size + 1, chosen.count { it.song != null })
    val checked = results.count { it != LyricsResult.Failed }
    val have = results.count { it == LyricsResult.Saved }
    if (checked == 0) return UiText(R.string.could_not_check_lyrics)
    return UiText.joined(
        if (have == 0) UiText(R.string.none_with_lyrics) else UiText.count(R.plurals.songs_with_lyrics, have),
        if (checked == chosen.size) null else UiText.count(R.plurals.songs_not_checked, chosen.size - checked),
        separator = ", ",
    )
}
