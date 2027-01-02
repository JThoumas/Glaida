package app.glaida.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * Goes before the modifier that drags something, and keeps the whole drag for it. A finger that holds still for a moment leaves
 * touches that nothing takes, and Compose then lets a list or a sheet around it move along with the rest of the drag.
 */
fun Modifier.keepDrag(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        var dragging = false
        do {
            val changes = awaitPointerEvent().changes
            // What's inside has seen them by now, and what's around it hasn't.
            if (changes.any { it.isConsumed && it.positionChangedIgnoreConsumed() }) dragging = true
            if (dragging) changes.forEach { it.consume() }
        } while (changes.any { it.pressed })
    }
}

/** Shows a [lifted] row whole at the edge of its [list] while the finger is further. It's only drawn there, so the drag stays as it is. */
@Composable
internal fun Modifier.keptIn(list: () -> LayoutCoordinates?, lifted: Boolean): Modifier {
    var past by remember { mutableFloatStateOf(0f) }
    val back by animateFloatAsState(if (lifted) past else 0f, if (lifted) snap() else spring(), label = "back")
    return onGloballyPositioned { row ->
        val around = list()?.takeIf { it.isAttached } ?: return@onGloballyPositioned
        past = pastEdge(around.localPositionOf(row, Offset.Zero).y, row.size.height, around.size.height)
    }.drawWithContent { translate(top = if (lifted) past else back) { this@drawWithContent.drawContent() } }
}

/** How far a row at [top] has to move to be inside a list of this height. 0 if it is, or if it doesn't fit. */
internal fun pastEdge(top: Float, row: Int, list: Int): Float = if (row > list) 0f else top.coerceIn(0f, (list - row).toFloat()) - top
