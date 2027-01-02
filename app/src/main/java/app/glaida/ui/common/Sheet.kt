package app.glaida.ui.common

import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import kotlin.math.min

/** In dp per second. Material closes a sheet at 125, which any swipe reaches. */
private const val HARD_FLICK = 3000f

/** In dp per second. Material opens a sheet again from this speed on. */
private const val PUSHED_UP = 125f

/** In dp. Less than this is a finger that trembles. */
private const val PULLED = 8f

/**
 * Whether letting go at this [velocity] closes a sheet, no matter how far it was [pulled]. Not if the same gesture also [scrolled]
 * what's in it, because that was for getting back to the top. In dp, and dp per second.
 */
internal fun flickCloses(velocity: Float, pulled: Float, scrolled: Float) = velocity >= HARD_FLICK && pulled >= PULLED && scrolled < PULLED

/**
 * What a sheet gets to see of the [velocity] of a swipe, for the same values as [flickCloses]. If the swipe doesn't close it by speed,
 * the distance decides. Material only looks at that while the sheet moves, so a little speed is left: without any, it goes to whichever
 * end is nearer. A swipe that also scrolled and didn't stop was for getting back to the top, so that one opens the sheet again.
 */
internal fun speedLeft(velocity: Float, pulled: Float, scrolled: Float): Float = when {
    flickCloses(velocity, pulled, scrolled) || velocity <= -PUSHED_UP -> velocity
    scrolled >= PULLED && velocity >= PUSHED_UP -> -2 * PUSHED_UP
    else -> 1f
}

/** How far a [sheet] of this height has to be pulled down to close without a flick. In pixels, like the height of the [screen]. */
internal fun closingDistance(screen: Int, sheet: Int): Float = min(screen / 4f, sheet / 2f)

/** What the state of a sheet and its [FlickGuard] tell each other. */
internal class Pull {
    /** Of the whole sheet, with the handle and what's behind the navigation bar. */
    var size by mutableStateOf(IntSize.Zero)

    /** Whether there's a swipe that the guard hasn't seen the end of. */
    var swiping = false
}

/** The state of a [GlaidaSheet]. */
@OptIn(ExperimentalMaterial3Api::class)
class GlaidaSheetState internal constructor(internal val material: SheetState, internal val pull: Pull) {
    suspend fun hide() = material.hide()
}

/** With [confirm], a sheet can refuse to go to a value, such as to close while something isn't saved. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberGlaidaSheetState(confirm: (SheetValue) -> Boolean = { true }): GlaidaSheetState {
    val pull = remember { Pull() }
    val screen by rememberUpdatedState(LocalWindowInfo.current.containerSize.height)
    val confirmNow by rememberUpdatedState(confirm)
    val values = setOf(SheetValue.Hidden, SheetValue.Expanded)
    // Material asks when a swipe ends. If that's before the guard knows, the finger went up, if only by a tremble, and Material
    // compares how far the sheet is from the bottom instead. Real swipes up open it without asking.
    val distance = { closingDistance(screen, pull.size.height).let { if (pull.swiping) pull.size.height - it else it } }
    // Material doesn't use this one for a modal sheet. GlaidaSheet sees to flicks.
    val flick = { Float.MAX_VALUE }
    val material = rememberSaveable(saver = SheetState.Saver(values, distance, flick, { confirmNow(it) })) {
        SheetState(values, distance, flick, SheetValue.Hidden, { confirmNow(it) })
    }
    return remember(material) { GlaidaSheetState(material, pull) }
}

/**
 * A [ModalBottomSheet] that only closes with a long drag or a hard flick, and not with every swipe that goes down. Back, a tap beside
 * it and TalkBack close it as usual.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlaidaSheet(
    onDismiss: () -> Unit, modifier: Modifier = Modifier, state: GlaidaSheetState = rememberGlaidaSheetState(),
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.modalWindowInsets }, content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val guard = Modifier.nestedScroll(remember(state, density) { FlickGuard(state.material, state.pull, density.density) })
        // Material moves the sheet itself where nothing scrolls, and then the guard isn't asked. This takes those drags.
        .scrollable(remember { ScrollableState { 0f } }, Orientation.Vertical, flingBehavior = KeepsSpeed)
    ModalBottomSheet(
        onDismiss, modifier.onSizeChanged { state.pull.size = it }, sheetState = state.material, contentWindowInsets = contentWindowInsets,
        dragHandle = {
            Box {
                BottomSheetDefaults.DragHandle()
                // As wide as the sheet, for drags beside the handle. The handle stays as it is, because a tap on it closes the sheet.
                Box(Modifier.matchParentSize().wrapContentWidth(unbounded = true).width(with(density) { state.pull.size.width.toDp() }).then(guard))
            }
        },
    ) {
        Column(Modifier.fillMaxWidth().then(guard), content = content)
    }
}

/** Keeps the speed of a swipe from the sheet, except for what [speedLeft] leaves it. */
@OptIn(ExperimentalMaterial3Api::class)
private class FlickGuard(private val sheet: SheetState, private val pull: Pull, private val density: Float) : NestedScrollConnection {
    /** Where the sheet was when the finger came down. Null while there's none. */
    private var start: Float? = null
    private var scrolled = 0f
    private var left: (Float) -> Float = { it }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput) {
            if (start == null) start = sheet.requireOffset()
            pull.swiping = true
        }
        return Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && consumed.y > 0) scrolled += consumed.y
        return Offset.Zero
    }

    /** The finger is gone. What scrolls goes on by itself from here, and another finger can end that before [onPostFling]. */
    override suspend fun onPreFling(available: Velocity): Velocity {
        val pulled = start?.let { sheet.requireOffset() - it } ?: 0f
        val before = scrolled
        left = { speedLeft(it / density, pulled / density, before / density) * density }
        start = null
        scrolled = 0f
        pull.swiping = false
        return Velocity.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        Velocity(0f, available.y - left(available.y))
}

private object KeepsSpeed : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float) = initialVelocity
}
