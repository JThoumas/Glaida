package app.glaida.ui.player

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * A finger on the player: up and down moves [panel], and further down from the closed bar closes the player altogether.
 * In the open player, up opens the page with the [lyrics], and down closes that first.
 */
@Stable
class MiniPlayerDrag(private val panel: PlayerOverlayState, private val lyrics: PlayerOverlayState = PlayerOverlayState(false)) {
    /** Whether swiping up in the open player does anything. */
    var hasLyrics = false

    /** Whether this drag moves the lyrics and not the player. Its first movement decides, null until then. */
    private var onLyrics: Boolean? = null

    /** How far the bar is pulled down, in pixels. */
    var down by mutableFloatStateOf(0f)
        private set

    /** As far as it goes in pixels: the bar, and the phone's own buttons if they are right below it. */
    var height = 1f

    /** The height of the bar alone. */
    var bar = 1f

    /** Only a drag that stays near the bar can close it. Swiping the player down from further up stops at the bar. */
    private var fromBar = false

    /**
     * Whether the player is clearly on its way up: by more than half the bar, or half of its own way in a tiny window.
     * A few pixels don't count, a finger wavers.
     */
    private val opening get() = panel.progress > 0.5f || panel.progress * panel.height > bar / 2
    private var animation: Job? = null

    /** Stops a running animation, so the finger takes over. */
    fun grab() {
        animation?.cancel()
        panel.grab()
        fromBar = !opening
        onLyrics = null
    }

    /**
     * A change of direction first takes back what the finger did before. Only one of the two is ever away from its place:
     * the part that's left over is a rounded number, and isn't always 0 when it should be.
     */
    fun dragBy(dy: Float) {
        val page = onLyrics ?: (panel.settled && (lyrics.visible || (hasLyrics && dy < 0))).also { onLyrics = it }
        if (page) { lyrics.dragBy(dy); return }
        if (dy > 0) {
            val rest = dy - panel.dragBy(dy)
            if (panel.progress == 0f) pull(rest)
        } else {
            val rest = dy - pull(dy)
            if (down == 0f || !fromBar) panel.dragBy(rest)
            if (opening) fromBar = false
        }
    }

    /** Returns the part of [dy] it used. */
    private fun pull(dy: Float): Float {
        if (!fromBar) return 0f
        val before = down
        down = (before + dy).coerceIn(0f, height)
        return down - before
    }

    /** The finger let go. A quick flick decides by its direction; otherwise half the bar is enough. Returns whether it's closed. */
    suspend fun stop(velocity: Float, flick: Float): Boolean {
        if (onLyrics == true) {
            coroutineScope {
                if (!panel.open) launch { panel.go(true) } // It was caught just as it started to close.
                lyrics.settle(velocity, flick)
            }
            return false
        }
        if (down == 0f || panel.progress > 0f) {
            coroutineScope {
                if (down > 0f) launch { slide(0f, 0f) } // The panel was opened while the bar was still sliding back.
                panel.settle(velocity, flick)
            }
            return false
        }
        if (panel.open) panel.go(false) // It was caught while opening.
        val close = velocity > flick || (velocity > -flick && down > bar / 2)
        slide(if (close) height else 0f, velocity)
        return close
    }

    private suspend fun slide(to: Float, velocity: Float) = coroutineScope {
        animation = coroutineContext.job
        animate(down, to, velocity) { v, _ -> down = v.coerceIn(0f, height) }
    }
}

/**
 * Lets a vertical drag here move the player. Not a `draggable`: that one measures the speed inside the panel, which moves
 * along with the finger, and gets about twice the real one.
 */
@Composable
fun Modifier.dragsPlayer(drag: MiniPlayerDrag, onClose: () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val close by rememberUpdatedState(onClose)
    return pointerInput(drag) {
        val flick = 400.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var beyond = 0f
            val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, over -> change.consume(); beyond = over } ?: return@awaitEachGesture
            val speed = DragSpeed(down.uptimeMillis)
            fun move(dy: Float, time: Long) { speed.add(dy, time); drag.dragBy(dy) }
            drag.grab()
            move(beyond, start.uptimeMillis)
            val lifted = verticalDrag(start.id) { move(it.positionChange().y, it.uptimeMillis); it.consume() }
            val up = currentEvent.changes.firstOrNull { it.id == start.id }
            // If the app was busy, the last bit of a flick only comes with lifting the finger.
            if (lifted && up != null && up.positionChangeIgnoreConsumed().y != 0f) move(up.positionChangeIgnoreConsumed().y, up.uptimeMillis)
            val velocity = if (lifted && up != null) speed.at(up.uptimeMillis) else 0f
            scope.launch { if (drag.stop(velocity, flick)) close() }
        }
    }
}

/**
 * How fast a finger moves, in pixels per second: the way it went in the last 100 ms, divided by the time. Compose's own
 * tracker can even get the direction wrong when a busy app gets the events in uneven bunches. [start] is when the finger
 * touched the screen; all times are in milliseconds.
 */
internal class DragSpeed(start: Long) {
    private val times = mutableListOf(start)
    private val places = mutableListOf(0f)

    fun add(delta: Float, time: Long) {
        times += time
        places += places.last() + delta
    }

    /** When the finger is lifted at [time]. One that rested before that isn't moving anymore. */
    fun at(time: Long): Float {
        if (time - times.last() > 40) return 0f
        val from = times.indexOfLast { it <= times.last() - 100 }.coerceAtLeast(0)
        val took = times.last() - times[from]
        return if (took == 0L) 0f else (places.last() - places[from]) * 1000 / took
    }
}
