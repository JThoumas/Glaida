package app.glaida.ui.player

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import app.glaida.player.NowPlaying
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

val LocalPlayerOpener = staticCompositionLocalOf<PlayerOpener> { error("Player opener not provided") }

/** Opens the big player for a song whose cover was tapped. */
class PlayerOpener(private val now: StateFlow<NowPlaying>, private val scope: CoroutineScope, private val show: suspend () -> Unit) {
    private var waiting: Job? = null

    /** [start] plays the song at [path]. It isn't called for the current song, which goes on or stays paused. */
    fun open(path: String, start: () -> Unit) {
        waiting?.cancel()
        if (now.value.path != path) start()
        waiting = scope.launch {
            // An open player without a song closes itself. If the song can't be played at all, it stays closed.
            val playing = withTimeoutOrNull(3000) { now.first { it.path == path } }
            // On its own, because the next tap ends this wait, and the player would stop halfway up.
            if (playing != null) scope.launch { show() }
        }
    }
}

/** For TalkBack, a row and its cover are one item. So what a tap on the cover does is an extra action of the row. */
fun Modifier.coverAction(onCover: () -> Unit): Modifier = semantics { customActions = listOf(openPlayerAction(onCover)) }

internal fun openPlayerAction(onCover: () -> Unit) = CustomAccessibilityAction("Open player") { onCover(); true }
