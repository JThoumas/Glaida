package app.glaida.ui.common

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Where an item is on the screen, in pixels from the corner of its list. */
data class Place<K>(val key: K, val left: Float, val right: Float, val top: Float)

/** The item at or closest to [at]: the row it's in or below, and in that row the closest one. */
fun <K> List<Place<K>>.nearest(at: Offset): K? {
    val top = (filter { it.top <= at.y }.maxByOrNull { it.top } ?: minByOrNull { it.top } ?: return null).top
    return filter { it.top == top }.minByOrNull { maxOf(it.left - at.x, at.x - it.right, 0f) }?.key
}

/** How fast to scroll with a finger at [y] in a list of this [height], from -1 (up) to 1 (down). It's 0 outside the [zone] at both ends. */
fun edgeSpeed(y: Float, height: Float, zone: Float): Float {
    val z = minOf(zone, height / 4)
    return when {
        z <= 0 -> 0f
        y < z -> -((z - y) / z).coerceAtMost(1f)
        y > height - z -> ((y - height + z) / z).coerceAtMost(1f)
        else -> 0f
    }
}

/** Lets a long press on a [selectable] item go on as a drag that selects the items on its way. [keys] are those of all of them, in order. */
@Composable
fun <K : Any> Modifier.dragSelect(selection: Selection<K>, keys: List<K>, list: LazyListState): Modifier =
    dragSelect(selection, keys, list, { list.layoutInfo.viewportSize.height }) {
        val info = list.layoutInfo
        info.visibleItemsInfo.map { Place(it.key, 0f, info.viewportSize.width.toFloat(), (it.offset - info.viewportStartOffset).toFloat()) }
    }

/** The same for a grid with [side] as the padding at its left and right. */
@Composable
fun <K : Any> Modifier.dragSelect(selection: Selection<K>, keys: List<K>, grid: LazyGridState, side: Dp): Modifier {
    val padding by rememberUpdatedState(side)
    return dragSelect(selection, keys, grid, { grid.layoutInfo.viewportSize.height }) {
        val info = grid.layoutInfo
        info.visibleItemsInfo.map {
            val left = it.offset.x + padding.toPx()
            Place(it.key, left, left + it.size.width, (it.offset.y - info.viewportStartOffset).toFloat())
        }
    }
}

@Composable
private fun <K : Any> Modifier.dragSelect(
    selection: Selection<K>, keys: List<K>, list: ScrollableState, height: () -> Int, places: Density.() -> List<Place<Any>>,
): Modifier {
    val shown by rememberUpdatedState(keys)
    // The list has other items too, such as the search field.
    val known by rememberUpdatedState(remember(keys) { keys.associateBy<K, Any> { it } })
    return pointerInput(selection, list) {
        fun select(at: Offset) {
            val here = Offset(at.x, at.y.coerceIn(0f, height().toFloat()))
            places().mapNotNull { p -> known[p.key]?.let { Place(it, p.left, p.right, p.top) } }.nearest(here)?.let { selection.dragTo(it, shown) }
        }
        coroutineScope {
            awaitEachGesture {
                // Ahead of the items and of the list, so that neither gets the drag.
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                selection.release()
                var at = down.position
                // Since the long press. The list can move under the finger, so positions in it can't be compared.
                var moved = Offset.Zero
                var speed = 0f
                var leftEdge = false
                var dragging: Job? = null
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val finger = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!finger.pressed) break
                        if (!selection.held) continue
                        moved += finger.positionChangeIgnoreConsumed()
                        at = finger.position
                        event.changes.forEach { it.consume() }
                        val slop = viewConfiguration.touchSlop
                        if (dragging == null && moved.getDistance() <= slop) continue

                        // An item that was held at an edge doesn't scroll the list until the finger goes further that way.
                        val edge = edgeSpeed(at.y, height().toFloat(), EdgeZone.toPx())
                        if (edge == 0f) leftEdge = true
                        speed = if (leftEdge || (if (edge > 0) moved.y > slop else moved.y < -slop)) edge * EdgeSpeed.toPx() else 0f
                        select(at)
                        if (dragging == null) dragging = launch {
                            var last = withFrameNanos { it }
                            while (isActive && selection.held) {
                                val now = withFrameNanos { it }
                                // A slow frame doesn't make it jump.
                                val seconds = ((now - last) / 1e9f).coerceAtMost(0.05f)
                                last = now
                                if (speed != 0f) { list.scrollBy(speed * seconds); select(at) }
                            }
                        }
                    }
                } finally {
                    dragging?.cancel()
                    selection.release()
                }
            }
        }
    }
}

private val EdgeZone = 72.dp

/** In a second, with the finger all the way at the edge. */
private val EdgeSpeed = 1000.dp
