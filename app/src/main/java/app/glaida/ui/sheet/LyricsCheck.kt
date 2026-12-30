package app.glaida.ui.sheet

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.glaida.data.LrcLib
import app.glaida.download.LyricsResult
import app.glaida.download.PlaylistEntry
import app.glaida.download.findLyrics
import app.glaida.ui.common.Dimens

/**
 * Looks up which songs of a playlist have lyrics before they're downloaded, but only once the user asks for it. Songs go by
 * their [PlaylistEntry.index].
 */
internal class LyricsCheck(results: Map<Int, LyricsResult> = emptyMap(), asked: Set<Int> = emptySet()) {
    /** What came of the songs so far. */
    var results by mutableStateOf(results)
        private set
    /** The songs of the check that is running, also those that are done. Empty if none is. */
    var asked by mutableStateOf(asked)
        private set

    fun start(songs: Set<Int>) { results = results - songs; asked = songs }
    fun stop() { asked = emptySet() }

    /** Checks those that were [asked] for and have no result yet, so it goes on where it was after the phone was turned. */
    suspend fun run(entries: List<PlaylistEntry>, search: suspend (String) -> LrcLib.Answer = LrcLib::search) {
        val songs = entries.filter { it.index in asked && it.index !in results && it.song != null }
        val all = findLyrics(songs, { it.song!! }, search, onResult = { song, result -> results = results + (song.index to result) })
        // Also those that it didn't get to because LRCLIB can't be reached.
        results = results + all.results.mapKeys { it.key.index }
        stop()
    }

    companion object {
        /** The number of [asked] songs, those songs, and then each result after its song. */
        val Saver = listSaver<LyricsCheck, Int>(
            save = { c -> listOf(c.asked.size) + c.asked + c.results.flatMap { (song, result) -> listOf(song, result.ordinal) } },
            restore = { l ->
                val (asked, results) = l.drop(1).let { it.take(l[0]) to it.drop(l[0]) }
                LyricsCheck(results.chunked(2).associate { (song, result) -> song to LyricsResult.entries[result] }, asked.toSet())
            },
        )
    }
}

/**
 * What's shown about the lyrics of the chosen songs: [found] is what came of the ones that were checked, [progress] is there
 * while a check runs, and [check] is the offer to check the [open] ones.
 */
internal data class LyricsStatus(val found: String? = null, val progress: String? = null, val check: String? = null, val open: Set<Int> = emptySet())

internal fun lyricsStatus(chosen: List<PlaylistEntry>, results: Map<Int, LyricsResult>, asked: Set<Int>): LyricsStatus {
    if (asked.isNotEmpty()) {
        val at = (asked.count(results::containsKey) + 1).coerceAtMost(asked.size)
        return LyricsStatus(progress = "Checking for lyrics…" + if (asked.size > 1) " $at of ${asked.size}" else "")
    }
    fun songs(n: Int) = if (n == 1) "1 song" else "$n songs"
    // Without a length, a song can't be told from others. A playlist has none for videos that are gone, for example.
    val (songs, unclear) = chosen.partition { it.song != null }
    if (songs.isEmpty()) return LyricsStatus(found = if (unclear.isEmpty()) null else "Can't check ${songs(unclear.size)} for lyrics")
    val (open, checked) = songs.partition { (results[it.index] ?: LyricsResult.Failed) == LyricsResult.Failed }
    val failed = open.count { it.index in results }
    val have = checked.count { results[it.index] == LyricsResult.Saved }
    return LyricsStatus(
        found = if (checked.isEmpty()) null else listOfNotNull(
            "$have of ${checked.size} ${if (open.isEmpty()) "" else "checked "}songs ${if (have == 1) "has" else "have"} lyrics",
            "can't check ${unclear.size}".takeIf { unclear.isNotEmpty() },
        ).joinToString(" · "),
        check = when {
            open.isEmpty() -> null
            failed > 0 -> "Couldn't check ${songs(failed)}. Try again"
            checked.isEmpty() -> "Check ${songs(open.size)} for lyrics"
            else -> "Check ${open.size} more for lyrics"
        },
        open = open.mapTo(linkedSetOf()) { it.index },
    )
}

/** Offers to [check] the [chosen] songs for lyrics, and says what came of it. [onShow] opens the list with the result of each song. */
@Composable
internal fun LyricsCheckLines(check: LyricsCheck, chosen: List<PlaylistEntry>, modifier: Modifier = Modifier, onShow: (() -> Unit)? = null) {
    val status = remember(check.results, check.asked, chosen) { lyricsStatus(chosen, check.results, check.asked) }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier) {
        status.progress?.let { Line(it, quiet, Icons.Rounded.Close, "Stop", check::stop) }
        status.found?.let { Line(it, quiet, Icons.AutoMirrored.Rounded.KeyboardArrowRight.takeIf { onShow != null }, "Show songs", onShow) }
        status.check?.let { Line(it, MaterialTheme.colorScheme.primary, null, null) { check.start(status.open) } }
    }
}

@Composable
private fun Line(text: String, color: Color, icon: ImageVector?, action: String?, onClick: (() -> Unit)?) = Row(
    (if (onClick == null) Modifier else Modifier.clickable(onClickLabel = action, onClick = onClick)).fillMaxWidth().heightIn(min = 48.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Inner),
) {
    Text(text, Modifier.weight(1f), color = color, style = MaterialTheme.typography.bodyMedium)
    icon?.let { Icon(it, null, tint = color) }
}
