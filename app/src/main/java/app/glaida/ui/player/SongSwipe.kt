package app.glaida.ui.player

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.glaida.player.NowPlaying
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** A sideways swipe to the previous or next song. [width] is how far apart the songs are, in pixels. */
@Stable
internal class SongSwipe(val width: MutableIntState) {
    var shift by mutableFloatStateOf(0f)

    /** Where there's no song, it gives way only a little. */
    fun dragBy(dx: Float, previous: Boolean, next: Boolean) {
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

    suspend fun slide(step: Int, velocity: Float) = animate(shift, -step * width.intValue.toFloat(), velocity, tween(220)) { x, _ -> shift = x }
}

/** Belongs to the song at [path]: once the next one is current, that one is in the middle without moving. */
@Composable
internal fun rememberSongSwipe(path: String?): SongSwipe {
    val width = remember { mutableIntStateOf(1) }
    return remember(path) { SongSwipe(width) }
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
