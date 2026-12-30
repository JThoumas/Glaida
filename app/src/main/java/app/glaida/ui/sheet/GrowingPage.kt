package app.glaida.ui.sheet

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Where a [GrowingPage] comes from, and how far it has gone away with the sheet under it. What's below the line looks the same in
 * both, unless it's a line in the [middle] of the sheet.
 */
@Stable
internal class Growth(val middle: Boolean = false) {
    /** The place on the screen of the line that it grows out of. */
    var line by mutableStateOf(Rect.Zero)
        private set
    val away = Progress(0f)

    fun lineIsAt(c: LayoutCoordinates) { line = Rect(c.positionOnScreen(), c.size.toSize()) }

    /** Moves the page down and off the screen. */
    suspend fun leave() { away.moveTo(1f) }
}

private const val DURATION_MS = 300
/** Two frames of most screens. */
private const val MAX_STEP_MS = 34L

/**
 * An animated value from 0 to 1. Building the page and starting a download take much longer than a frame. With the animations of
 * Compose, that time would be missing and the page would jump, so here a frame counts for [MAX_STEP_MS] at most.
 */
@Stable
internal class Progress(start: Float) {
    var value by mutableFloatStateOf(start)
        private set
    private val mutex = MutatorMutex()

    /** Ends the move before it, if that still runs. */
    suspend fun moveTo(end: Float) = mutex.mutate {
        val start = value
        // 0 if animations are off in the settings of the phone.
        val duration = DURATION_MS * (currentCoroutineContext()[MotionDurationScale]?.scaleFactor ?: 1f)
        var played = 0f
        var last = withFrameMillis { it }
        while (played < duration) {
            withFrameMillis { played += (it - last).coerceAtMost(MAX_STEP_MS); last = it }
            value = start + (end - start) * FastOutSlowInEasing.transform((played / duration).coerceAtMost(1f))
        }
        value = end
    }
}

/** Only the [part] of something shows. */
private data class Part(val part: Rect) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rectangle(part)
}

/**
 * A page as large as the screen that grows out of a [line] of the sheet under it, and back into it. A sheet is a window of its own,
 * so this is another one over it: at first it only shows the line and what's below, just as the sheet has it, and then more and
 * more of the [page]. Whatever both have below the line seems to stay where it is. [color] is the background of the sheet, and
 * [line] brings its own.
 */
@Composable
internal fun GrowingPage(growth: Growth, color: Color, onClosed: () -> Unit, line: @Composable () -> Unit, page: @Composable (close: () -> Unit) -> Unit) {
    val scope = rememberCoroutineScope()
    // It's open already after turning the phone.
    var opened by rememberSaveable { mutableStateOf(false) }
    val grown = remember { Progress(if (opened) 1f else 0f) }
    LaunchedEffect(Unit) {
        opened = true
        grown.moveTo(1f)
    }
    val close: () -> Unit = { scope.launch { grown.moveTo(0f); onClosed() } }

    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            // It moves by itself, and the sheet has to look the same until it's covered.
            window?.setWindowAnimations(0)
            window?.setDimAmount(0f)
        }
        var origin by remember { mutableStateOf<Offset?>(null) }
        fun start() = growth.line.translate(-(origin ?: Offset.Zero))
        Box(
            Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionOnScreen() }.graphicsLayer {
                alpha = if (origin == null) 0f else 1f
                translationY = growth.away.value * size.height
                clip = true
                shape = Part(lerp(start().let { if (growth.middle) it else it.copy(bottom = size.height) }, Rect(Offset.Zero, size), grown.value))
            }.background(color),
        ) {
            page(close)
            // Fades soon, so the line isn't in front of the songs for long.
            if (grown.value < LINE_GONE) Box(
                Modifier.offset { start().let { IntOffset(it.left.roundToInt(), it.top.roundToInt()) } }
                    .width(with(LocalDensity.current) { growth.line.width.toDp() })
                    .graphicsLayer { alpha = 1 - grown.value / LINE_GONE },
            ) { line() }
        }
    }
}

private const val LINE_GONE = 0.4f
