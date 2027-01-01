package app.glaida.ui.player

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.glaida.player.NowPlaying
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** How long the screen takes to move to another song. */
internal const val SONG_CHANGE_MS = 450

/** Starts slowly, is fastest in the middle and stops softly. Compose's own curve starts fast, so it hardly seems to speed up. */
internal val SongChangeEasing: Easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)

/** A sideways swipe to the previous or next song. [width] is how far apart the songs are, in pixels. */
@Stable
internal class SongSwipe(val width: MutableIntState, start: Float = 0f) {
    var shift by mutableFloatStateOf(start)
    private var arriving: Job? = null

    /** Where there's no song, it gives way only a little. */
    fun dragBy(dx: Float, previous: Boolean, next: Boolean) {
        arriving?.cancel() // The finger takes over.
        val to = shift + dx
        shift += if ((to > 0 && !previous) || (to < 0 && !next)) dx / 4 else dx
    }

    /** -1 for the previous song, 1 for the next, 0 to stay. A quick flick decides by its direction; otherwise a quarter of the way is enough. */
    fun step(velocity: Float, flick: Float, previous: Boolean, next: Boolean): Int {
        val far = width.intValue / 4f
        return when {
            next && shift < 0 && (velocity < -flick || (shift < -far && velocity < flick)) -> 1
            previous && shift > 0 && (velocity > flick || (shift > far && velocity > -flick)) -> -1
            else -> 0
        }
    }

    suspend fun slide(step: Int, velocity: Float) {
        arriving?.cancel()
        animate(shift, -step * width.intValue.toFloat(), velocity, tween(220)) { x, _ -> shift = x }
    }

    /** Brings a song that became the current one by itself or with a button to the middle. */
    suspend fun arrive() = coroutineScope {
        if (shift != 0f) arriving = launch { animate(shift, 0f, 0f, tween(arriveMs(shift, width.intValue), easing = SongChangeEasing)) { x, _ -> shift = x } }
    }

    /** Waits until only the current song shows. */
    suspend fun rest() { snapshotFlow { shift }.first { it == 0f } }
}

/** Shorter when a finger already brought the song part of the way, but never hectic. */
internal fun arriveMs(shift: Float, width: Int): Int = (SONG_CHANGE_MS * abs(shift) / width).roundToInt().coerceIn(220, SONG_CHANGE_MS)

/**
 * Where the row starts when [now] becomes the current song after the one at [from], so that nothing on the screen jumps: the
 * row was moved by [shift], and the songs moved up by one. After a swipe that's the middle already. A song that isn't next to
 * the last one is there at once.
 */
internal fun startOf(now: NowPlaying, from: String?, shift: Float, width: Float): Float {
    val next = from != null && from == now.previousPath
    val previous = from != null && from == now.nextPath
    val step = when {
        next && previous -> if (now.wentBack) -1 else 1 // Two songs on repeat.
        next -> 1
        previous -> -1
        else -> return 0f
    }
    // There's nothing to show further out, after several quick taps.
    return (shift + step * width).coerceIn(-width, width)
}

/** The song that was current before, and its swipe. */
private class LastSong(var path: String? = null, var swipe: SongSwipe? = null)

/** Belongs to the current song. The next one slides in, unless a finger already brought it to the middle or the row is [hidden]. */
@Composable
internal fun rememberSongSwipe(np: NowPlaying, hidden: () -> Boolean): SongSwipe {
    val width = remember { mutableIntStateOf(1) }
    val last = remember { LastSong() }
    val swipe = remember(np.path) {
        // Without observing, or every step of the animation would compose all of this again.
        Snapshot.withoutReadObservation {
            SongSwipe(width, if (hidden()) 0f else startOf(np, last.path, last.swipe?.shift ?: 0f, width.intValue.toFloat()))
        }
    }
    SideEffect { last.path = np.path; last.swipe = swipe }
    LaunchedEffect(swipe) { swipe.arrive() }
    return swipe
}

/** Lets a sideways drag here move [swipe] and change the song. */
@Composable
internal fun Modifier.swipesSongs(swipe: SongSwipe, np: NowPlaying): Modifier {
    val player = LocalPlayer.current
    val flick = with(LocalDensity.current) { 400.dp.toPx() }
    val previous = np.previousPath != null
    val next = np.nextPath != null
    return draggable(
        rememberDraggableState { swipe.dragBy(it, previous, next) }, Orientation.Horizontal,
        onDragStopped = { v ->
            val step = swipe.step(v, flick, previous, next)
            swipe.slide(step, v)
            // The song may have ended by itself during the animation.
            if (step != 0 && player.state.value.path == np.path) {
                if (step > 0) player.next() else player.previousSong()
                delay(1000)
                swipe.shift = 0f // Still the same song, so the change didn't work.
            }
        },
    )
}

/** The current song and its neighbors in a row, moved sideways by [swipe]. Only the current one shows while it's at rest. */
@Composable
internal fun SongRow(np: NowPlaying, swipe: SongSwipe, modifier: Modifier, song: @Composable (path: String, current: Boolean) -> Unit) {
    // Not clipToBounds: that was lost when the song changed while the bar wasn't on the screen, and the next song showed.
    Box(modifier.drawWithContent { clipRect { this@drawWithContent.drawContent() } }.onSizeChanged { swipe.width.intValue = it.width.coerceAtLeast(1) }) {
        val slots = listOf(np.previousPath to -1, np.path to 0, np.nextPath to 1)
        val seen = mutableMapOf<String, Int>()
        slots.sortedBy { it.second != 0 }.forEach { (p, slot) ->
            if (p == null) return@forEach
            // Keeps each loaded picture when the songs move up by one. Two songs on repeat are each other's both neighbors.
            val copy = seen.merge(p, 1, Int::plus)
            key(p, copy) {
                Box(
                    // Not moved by a graphicsLayer: that was lost for a song that came while the bar wasn't on the screen, and it covered the current one.
                    Modifier.layout { song, c ->
                        val placeable = song.measure(c)
                        layout(placeable.width, placeable.height) { placeable.place((swipe.shift + slot * swipe.width.intValue).roundToInt(), 0) }
                    }
                        .then(if (slot == 0) Modifier else Modifier.clearAndSetSemantics {}),
                ) { song(p, slot == 0) }
            }
        }
    }
}
