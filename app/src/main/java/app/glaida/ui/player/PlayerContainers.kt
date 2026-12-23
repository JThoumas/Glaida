package app.glaida.ui.player

import android.graphics.Color
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.core.view.WindowCompat
import app.glaida.data.P
import app.glaida.player.NowPlaying
import app.glaida.ui.common.LocalSettingsState
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What's inside the player: [ModernPlayer] or [ClassicPlayer]. Both work in both containers below. `settled` turns true
 * once the container is all the way up, for work that would make its movement stutter.
 */
internal typealias PlayerDesign = @Composable (np: NowPlaying, colors: PlayerColors, settled: () -> Boolean) -> Unit

/** The player over the whole screen, above everything else in the app. Swiping it down or Back closes it. */
@Composable
internal fun FullScreenPlayer(state: PlayerOverlayState, design: PlayerDesign) {
    val np by LocalPlayer.current.state.collectAsState()
    CloseWhenEmpty(np, state.open) { state.go(false) }
    val path = np.path
    if (path == null || !state.visible) return

    val scope = rememberCoroutineScope()
    val cover = rememberCover(path)
    val colors = playerColors(cover, solid = MaterialTheme.colorScheme.surface)

    // The navigation host registers its own Back handling late after a rotation. This one has to come after it.
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { withFrameNanos {}; ready = true }
    // Also while it's closing, so a second Back doesn't reach the screen below.
    if (ready) BackHandler { scope.launch { state.go(false) } }
    SystemBars(lightIcons = colors.dark, active = state.progress > 0.9f)

    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { translationY = (1f - state.progress) * size.height }
            .background(colors.background)
            .pointerInput(Unit) {} // Nothing below may be touched through it.
            .dragsPlayer(state)
            .scrollsPlayer(state)
            .semantics {
                paneTitle = "Player"
                dismiss { scope.launch { state.go(false) }; true }
            },
    ) {
        if (LocalSettingsState.current[P.playerBackground] == "gradient") Backdrop(cover, colors)
        CompositionLocalProvider(LocalContentColor provides colors.content) {
            Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) { design(np, colors) { state.covers } }
        }
    }
}

/** The player as a sheet, with the app still showing above it. [tall] for a design that fills its place instead of having a height of its own. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SheetPlayer(onDismiss: () -> Unit, tall: Boolean, design: PlayerDesign) {
    val np by LocalPlayer.current.state.collectAsState()
    CloseWhenEmpty(np, open = true) { onDismiss() }
    val path = np.path ?: return

    val cover = rememberCover(path)
    val colors = playerColors(cover, solid = BottomSheetDefaults.ContainerColor)
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismiss, Modifier.statusBarsPadding(), sheetState = sheet,
        containerColor = colors.background, contentColor = colors.content,
        // Both are inside instead, so the backdrop is behind them too.
        dragHandle = null, contentWindowInsets = { WindowInsets(0) },
    ) {
        Box(if (tall) Modifier.tallSheet() else Modifier) {
            if (LocalSettingsState.current[P.playerBackground] == "gradient") Backdrop(cover, colors, Modifier.matchParentSize())
            Column(Modifier.navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                BottomSheetDefaults.DragHandle(color = colors.dim)
                design(np, colors) { sheet.currentValue == SheetValue.Expanded }
            }
        }
    }
}

/** Most of the height, so the app stays visible above. On its side a phone has none to spare. */
private fun Modifier.tallSheet() = layout { measurable, c ->
    val height = if (c.maxWidth > c.maxHeight) c.maxHeight else (c.maxHeight * 0.9f).roundToInt()
    val p = measurable.measure(c.copy(minHeight = height, maxHeight = height))
    layout(p.width, p.height) { p.place(0, 0) }
}

/** Nothing to show, also when the queue was cleared from outside. Right after a rotation it's only not connected yet. */
@Composable
private fun CloseWhenEmpty(np: NowPlaying, open: Boolean, close: suspend () -> Unit) {
    val empty = np.path == null
    LaunchedEffect(empty, np.connected, open) { if (empty && open) { if (!np.connected) delay(2000); close() } }
}

/** Light icons in the system bars over a dark player, whatever the app's own theme needs. */
@Suppress("DEPRECATION") // From Android 10 on, the navigation bar is always clear and this changes nothing.
@Composable
private fun SystemBars(lightIcons: Boolean, active: Boolean) {
    val window = LocalActivity.current?.window ?: return
    if (active) DisposableEffect(lightIcons) {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        val before = c.isAppearanceLightStatusBars to c.isAppearanceLightNavigationBars
        val barColor = window.navigationBarColor
        c.isAppearanceLightStatusBars = !lightIcons
        c.isAppearanceLightNavigationBars = !lightIcons
        // Android 8 and 9 put the color of the app's theme behind the buttons, which hides light ones.
        window.navigationBarColor = Color.TRANSPARENT
        onDispose {
            c.isAppearanceLightStatusBars = before.first
            c.isAppearanceLightNavigationBars = before.second
            window.navigationBarColor = barColor
        }
    }
}
