package app.glaida.ui.player

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job

/**
 * A finger on the mini player: up opens the full player, down closes the mini player. [full] follows the finger, or is
 * null for the sheet, which can't be pulled up from outside and only opens once the finger lets go.
 */
@Stable
class MiniPlayerDrag(private val full: PlayerOverlayState?) {
    enum class End { NONE, OPEN, CLOSE }

    /** How far the bar is pulled down, in pixels. */
    var down by mutableFloatStateOf(0f)
        private set

    /** The height of the bar in pixels, which is as far as it goes. */
    var height = 1f

    private var up = 0f
    private var animation: Job? = null

    /** Stops a running animation, so the finger takes over. */
    fun grab() {
        animation?.cancel()
        full?.grab()
        up = 0f
    }

    /** A change of direction first takes back what the finger did before. */
    fun dragBy(dy: Float) {
        if (dy > 0) pull(dy - raise(dy)) else raise(dy - pull(dy))
    }

    /** Both return the part of [dy] they used. */
    private fun pull(dy: Float): Float {
        val before = down
        down = (before + dy).coerceIn(0f, height)
        return down - before
    }

    private fun raise(dy: Float): Float {
        if (full != null) return full.dragBy(dy)
        val before = up
        up = (before + dy).coerceAtMost(0f)
        return up - before
    }

    /** The finger let go. A quick flick decides by its direction; otherwise half the bar closes it and [far] opens the sheet. */
    suspend fun stop(velocity: Float, flick: Float, far: Float): End {
        if (down > 0f) {
            if (full?.open == true) full.go(false) // It was caught while opening.
            val close = velocity > flick || (velocity > -flick && down > height / 2)
            slide(if (close) height else 0f, velocity)
            return if (close) End.CLOSE else End.NONE
        }
        if (full != null) full.settle(velocity, flick)
        else if (velocity < -flick || (up < -far && velocity < flick)) return End.OPEN
        return End.NONE
    }

    private suspend fun slide(to: Float, velocity: Float) = coroutineScope {
        animation = coroutineContext.job
        animate(down, to, velocity) { v, _ -> down = v.coerceIn(0f, height) }
    }
}

@Composable
fun Modifier.dragsMiniPlayer(drag: MiniPlayerDrag, onOpen: () -> Unit, onClose: () -> Unit): Modifier {
    val flick = with(LocalDensity.current) { 400.dp.toPx() }
    val far = with(LocalDensity.current) { 48.dp.toPx() }
    return draggable(
        rememberDraggableState(drag::dragBy), Orientation.Vertical,
        onDragStarted = { drag.grab() },
        onDragStopped = {
            when (drag.stop(it, flick, far)) {
                MiniPlayerDrag.End.OPEN -> onOpen()
                MiniPlayerDrag.End.CLOSE -> onClose()
                MiniPlayerDrag.End.NONE -> Unit
            }
        },
    )
}
