package app.glaida.ui.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job

/** How far the full player is pulled up over the app: 0 is closed, 1 covers the screen. */
@Stable
class PlayerOverlayState(open: Boolean) {
    /** Where it is going to, or already is. */
    var open by mutableStateOf(open)
        private set
    var progress by mutableFloatStateOf(if (open) 1f else 0f)
        private set

    /** The height of the screen in pixels, for turning a drag into [progress]. Known before the first drag starts. */
    var height = 1f

    val visible by derivedStateOf { progress > 0f }
    /** Nothing of the app below shows. */
    val covers by derivedStateOf { progress >= 1f }

    private val mutex = MutatorMutex()
    private var animation: Job? = null

    /** Stops a running animation, so the finger takes over. */
    fun grab() { animation?.cancel() }

    /** Returns the part of [dy] that moved the player: it stops at the top and at the bottom. */
    fun dragBy(dy: Float): Float {
        grab() // A list only knows that it's being dragged once it gets here.
        val before = progress
        progress = (before - dy / height).coerceIn(0f, 1f)
        return (before - progress) * height
    }

    /** A quick flick decides by its direction; otherwise a quarter of the way is enough to open or close. */
    suspend fun settle(velocity: Float, flick: Float) = go(
        when {
            velocity < -flick -> true
            velocity > flick -> false
            else -> if (open) progress > 0.75f else progress > 0.25f
        },
        velocity,
    )

    suspend fun go(open: Boolean, velocity: Float = 0f) {
        this.open = open
        mutex.mutate {
            animation = currentCoroutineContext().job
            animate(progress, if (open) 1f else 0f, -velocity / height, spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 0.0005f)) { v, _ ->
                progress = v.coerceIn(0f, 1f)
            }
        }
    }
}

@Composable
fun rememberPlayerOverlayState(): PlayerOverlayState =
    rememberSaveable(saver = Saver({ it.open }, { PlayerOverlayState(it) })) { PlayerOverlayState(false) }

/** Calls [onUp] after a swipe up. For the sheet, which can't be pulled up with the finger from outside. */
@Composable
fun Modifier.swipesUp(onUp: () -> Unit): Modifier {
    val flick = with(LocalDensity.current) { 400.dp.toPx() }
    val far = with(LocalDensity.current) { 48.dp.toPx() }
    val moved = remember { mutableFloatStateOf(0f) }
    return draggable(
        rememberDraggableState { moved.floatValue += it }, Orientation.Vertical,
        onDragStarted = { moved.floatValue = 0f },
        onDragStopped = { if (it < -flick || (moved.floatValue < -far && it < flick)) onUp() },
    )
}

/** Lets a vertical drag here pull the full player up or down with the finger. */
@Composable
fun Modifier.dragsPlayer(state: PlayerOverlayState): Modifier {
    val flick = with(LocalDensity.current) { 400.dp.toPx() }
    return draggable(
        rememberDraggableState { state.dragBy(it) }, Orientation.Vertical,
        onDragStarted = { state.grab() },
        onDragStopped = { state.settle(it, flick) },
    )
}

/**
 * The same for a list inside the player that scrolls up and down: it takes every vertical drag that starts on it, also
 * when there is nothing to scroll. What it doesn't use itself moves the player.
 */
@Composable
fun Modifier.scrollsPlayer(state: PlayerOverlayState): Modifier {
    val flick = with(LocalDensity.current) { 400.dp.toPx() }
    return nestedScroll(remember(state, flick) { playerScroll(state, flick) })
}

internal fun playerScroll(state: PlayerOverlayState, flick: Float) = object : NestedScrollConnection {
    // On the way back up, the player goes first.
    override fun onPreScroll(available: Offset, source: NestedScrollSource) =
        if (available.y < 0 && !state.covers) drag(available, source) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
        if (available.y > 0) drag(available, source) else Offset.Zero

    private fun drag(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero // Not the rest of a flick.
        return Offset(0f, state.dragBy(available.y))
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (state.covers) {
            if (!state.open) state.go(true) // Pulled back up while it was closing.
            return Velocity.Zero
        }
        state.settle(available.y, flick)
        return available
    }
}
