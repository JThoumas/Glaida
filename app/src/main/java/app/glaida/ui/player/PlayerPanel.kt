package app.glaida.ui.player

import android.graphics.Color as AndroidColor
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import app.glaida.R
import app.glaida.data.P
import app.glaida.player.NowPlaying
import app.glaida.ui.common.LocalSettingsState
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How much of the way from [from] to [to] the player has come, from 0 to 1. The parts of the player fade by this. */
internal fun part(progress: Float, from: Float, to: Float): Float = ((progress - from) / (to - from)).coerceIn(0f, 1f)

/** Where the open player's top edge is. A sheet leaves some of the app visible above it. On its side a phone has no height to spare. */
internal fun panelTop(width: Int, height: Int, statusBar: Int, sheet: Boolean): Int =
    if (!sheet) 0 else if (width > height) statusBar else max(statusBar, (height * 0.1f).roundToInt())

/** The bottom edge of the bar in the panel, which is the part of the panel that shows while it's closed. */
private val BarBottom = HorizontalAlignmentLine(::min)

/**
 * The app's bottom bar: the [navigationBar], if the screen has one, and above it the bar with the current song. That bar
 * is the top of a panel that is as high as the open player, and pulling it up moves the whole panel. It goes to the top
 * of the screen, or less far as a [sheet]. Only its closed height counts for the layout of the screen.
 */
@Composable
internal fun PlayerPanel(
    state: PlayerOverlayState, sheet: Boolean, classic: Boolean, shown: Boolean, onFolder: (Long) -> Unit, modifier: Modifier = Modifier,
    navigationBar: @Composable () -> Unit,
) {
    val player = LocalPlayer.current
    val np by player.state.collectAsState()
    CloseWhenEmpty(np, state)
    val path = np.path?.takeIf { shown }
    val lyrics = rememberPlayerOverlayState()
    val hasLyrics = LocalSettingsState.current[P.playerLyrics]
    // The next time the player opens, it starts with the cover again.
    LaunchedEffect(state.visible, hasLyrics) { if (!state.visible || !hasLyrics) lyrics.go(false) }
    val drag = remember(state, path != null) { MiniPlayerDrag(state, lyrics) }
    drag.hasLyrics = hasLyrics
    val gestures = WindowInsets.navigationBars
    val statusBar = WindowInsets.statusBars
    // The song it was opened for.
    var menu by rememberSaveable { mutableStateOf<String?>(null) }
    menu?.let { SongMenu(it, onFolder, onDismiss = { menu = null }) }
    var equalizer by rememberSaveable { mutableStateOf(false) }
    if (equalizer) EqualizerPage(onDismiss = { equalizer = false })
    // The song that gets lyrics.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var finding by rememberSaveable { mutableStateOf(false) }
    editing?.let { EditLyricsSheet(it, find = finding, onDismiss = { editing = null }) }

    Layout(
        listOf(
            { if (path != null && sheet) Scrim(state) },
            { if (path != null) Panel(
                state, lyrics, np, path, drag, sheet, classic,
                onEqualizer = { equalizer = true }, onMenu = { menu = path }, onAddLyrics = { find -> finding = find; editing = path },
            ) },
            navigationBar,
        ),
        modifier,
    ) { (scrims, panels, bars), c ->
        val top = panelTop(c.maxWidth, c.maxHeight, statusBar.getTop(this), sheet)
        val nav = bars.map { it.measure(Constraints(maxWidth = c.maxWidth, maxHeight = c.maxHeight)) }
        val navHeight = nav.maxOfOrNull { it.height } ?: 0
        val panel = panels.map { it.measure(Constraints.fixed(c.maxWidth, c.maxHeight - top)) }.firstOrNull()
        val scrim = scrims.map { it.measure(Constraints.fixed(c.maxWidth, c.maxHeight)) }.firstOrNull()
        // Without a navigation bar below it, the bar keeps off the phone's own gesture area or buttons.
        val bar = if (panel == null) 0 else panel[BarBottom] + if (navHeight == 0) gestures.getBottom(this) else 0
        val height = bar + navHeight
        val travel = (c.maxHeight - height - top).coerceAtLeast(1).toFloat()
        state.height = travel
        // Half of it is the whole way to the lyrics, which come without moving up themselves.
        lyrics.height = ((c.maxHeight - top) / 2).coerceAtLeast(1).toFloat()
        drag.height = bar.coerceAtLeast(1).toFloat()
        drag.bar = (panel?.get(BarBottom) ?: 1).toFloat()

        // No size at all tells the Scaffold that there's no bottom bar.
        layout(if (height == 0) 0 else c.maxWidth, height) {
            val screen = height - c.maxHeight
            if (state.visible) scrim?.place(0, screen)
            panel?.placeWithLayer(0, screen + top) {
                translationY = (1f - state.progress) * travel + drag.down
                alpha = 1f - drag.down / drag.height
                if (sheet) {
                    shape = SheetShape(28.dp * part(state.progress, 0f, 0.3f))
                    clip = true
                }
            }
            if (!state.settled) nav.forEach { it.placeWithLayer(0, bar) { translationY = state.progress * navHeight } }
        }
    }
}

/**
 * Round corners at the top. The ones at the bottom are the same, but below the edge: with four equal corners the system
 * does the clipping. With only two, Compose does it with a path, and on Android 9 the sheet sometimes didn't show at all.
 */
internal class SheetShape(private val corner: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { corner.toPx() }
        return Outline.Rounded(RoundRect(0f, 0f, size.width, size.height + r, CornerRadius(r)))
    }
}

/** Dims the app around a sheet. Touching it closes the sheet. */
@Composable
private fun Scrim(state: PlayerOverlayState) {
    val scope = rememberCoroutineScope()
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = state.progress }.background(Color.Black.copy(alpha = 0.32f))
            .pointerInput(state) { detectTapGestures { scope.launch { state.go(false) } } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Panel(
    state: PlayerOverlayState, lyrics: PlayerOverlayState, np: NowPlaying, path: String, drag: MiniPlayerDrag, sheet: Boolean, classic: Boolean,
    onEqualizer: () -> Unit, onMenu: () -> Unit, onAddLyrics: (find: Boolean) -> Unit,
) {
    val player = LocalPlayer.current
    val scope = rememberCoroutineScope()
    val cover = rememberCover(path)
    val colors = playerColors(cover, solid = if (sheet) BottomSheetDefaults.ContainerColor else MaterialTheme.colorScheme.surface)
    val flight = remember(state, lyrics) { CoverFlight(state, lyrics) }
    val gradient = LocalSettingsState.current[P.playerBackground] == "gradient"
    val gestures = WindowInsets.navigationBars
    val barColor = MaterialTheme.colorScheme.surfaceContainerHigh

    // The contents wait below the bar, so the first pull or tap doesn't have to build them. Not before the bar itself is there.
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(500); ready = true }
    if (state.visible) BackCloses(state, lyrics)
    val up by remember(state) { derivedStateOf { state.progress > 0.9f } }
    if (up) SystemBars(lightIcons = colors.dark, status = !sheet)

    Layout(
        listOf(
            {
                Box(Modifier.fillMaxSize().background(barColor)) {
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = part(state.progress, 0f, 0.25f) }.background(colors.background)) {
                        if (gradient) {
                            Backdrop(cover, colors)
                            // Darker behind the lyrics.
                            Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.35f * lyrics.progress }.background(Color.Black))
                        }
                    }
                }
            },
            {
                if (ready || state.visible) CompositionLocalProvider(LocalContentColor provides colors.content) {
                    PanelContents(state, lyrics, flight, drag, sheet, onMinimize = { scope.launch { state.go(false) } }, onEqualizer, onMenu) {
                        PlayerDesign(np, colors, state, flight, classic)
                    }
                }
            },
            { PlayerBar(np, state, flight, onOpen = { scope.launch { state.go(true) } }) },
            { FlyingCover(path, classic, colors.content, flight) },
            {
                // Built as soon as the player is open, so the first swipe doesn't have to.
                if (lyrics.visible || (state.settled && drag.hasLyrics)) CompositionLocalProvider(LocalContentColor provides colors.content) {
                    LyricsPage(np, path, colors, lyrics, flight, sheet, onEqualizer, onMenu, onAddLyrics, onClose = { scope.launch { lyrics.go(false) } })
                }
            },
        ),
        Modifier.onPlaced { flight.panel = it }.dragsPlayer(drag, player::close),
    ) { (backgrounds, contents, bars, covers, pages), c ->
        val all = c.copy(minWidth = c.maxWidth, minHeight = c.maxHeight)
        val background = backgrounds.map { it.measure(all) }
        val content = contents.map { it.measure(all) }
        val bar = bars.map { it.measure(Constraints(minWidth = c.maxWidth, maxWidth = c.maxWidth)) }
        val flying = covers.map { it.measure(all) }
        val page = pages.map { it.measure(all) }
        val barHeight = bar.maxOf { it.height }
        // Not where the bar was placed, because it isn't while the player is open.
        flight.bar = Rect(
            Offset(gestures.getLeft(this, layoutDirection) + BarCover.Start.toPx(), (barHeight - BarCover.Line.toPx() - BarCover.Size.toPx()) / 2),
            Size(BarCover.Size.toPx(), BarCover.Size.toPx()),
        )
        layout(c.maxWidth, c.maxHeight, mapOf(BarBottom to barHeight)) {
            background.forEach { it.place(0, 0) }
            // What isn't placed isn't drawn, takes no touches, and TalkBack doesn't read it.
            if (state.visible && !(state.settled && lyrics.settled)) content.forEach { it.place(0, 0) }
            if (flight.barShows) bar.forEach { it.place(0, 0) }
            flying.forEach { it.place(0, 0) }
            // Above the flying cover, because the player can also close with its lyrics open. They fade like the player then.
            if (state.visible && lyrics.visible) page.forEach {
                it.placeWithLayer(0, 0) { alpha = part(state.progress, 0.3f, 0.8f); compositingStrategy = CompositingStrategy.ModulateAlpha }
            }
        }
    }
}

/** Everything of the open player except its background: the row at the top, and the [design] in the rest. */
@Composable
private fun PanelContents(
    state: PlayerOverlayState, lyrics: PlayerOverlayState, flight: CoverFlight, drag: MiniPlayerDrag, sheet: Boolean,
    onMinimize: () -> Unit, onEqualizer: () -> Unit, onMenu: () -> Unit, design: @Composable () -> Unit,
) {
    val title = stringResource(R.string.page_player)
    val showLyrics = stringResource(R.string.show_lyrics)
    val scope = rememberCoroutineScope()
    val flick = with(LocalDensity.current) { 400.dp.toPx() }
    val modifier = Modifier.fillMaxSize()
        .graphicsLayer { alpha = part(state.progress, 0.3f, 0.8f); compositingStrategy = CompositingStrategy.ModulateAlpha }
        .semantics {
            paneTitle = title
            dismiss { scope.launch { state.go(false) }; true }
        }
        .nestedScroll(remember(state, lyrics, drag, flick) { lyricsScroll(lyrics, flick) { drag.hasLyrics && state.settled } })
        .scrollsPlayer(state)
        .windowInsetsPadding(playerInsets(sheet))
    // There's no button for the lyrics. TalkBack, which can't swipe, finds them in the actions of the buttons at the top.
    val action = if (!drag.hasLyrics) Modifier
    else Modifier.semantics { customActions = listOf(CustomAccessibilityAction(showLyrics) { scope.launch { lyrics.go(true) }; true }) }
    val minimize = @Composable { IconButton(onMinimize, action.leavesForLyrics(flight)) { Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.minimize_player)) } }
    // The page with the lyrics has its own two in the same places.
    val stays = Modifier.graphicsLayer { alpha = if (flight.onLyrics) 0f else 1f }
    val sound = @Composable { IconButton(onEqualizer, stays) { Icon(Icons.Rounded.Equalizer, stringResource(R.string.page_equalizer)) } }
    val more = @Composable { IconButton(onMenu, action.then(stays)) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.song_menu)) } }
    // On its side, the height is what's short.
    if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) Row(modifier) {
        Box(Modifier.fillMaxHeight().padding(4.dp)) { minimize() }
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { design() }
        Column(Modifier.fillMaxHeight().padding(4.dp)) { more(); sound() }
    } else Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.SpaceBetween) { minimize(); Row { sound(); more() } }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { design() }
    }
}

/** What the open player keeps its contents away from. */
@Composable
internal fun playerInsets(sheet: Boolean): WindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    .only(if (sheet) WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom else WindowInsetsSides.Horizontal + WindowInsetsSides.Vertical)

/** The [lyrics] first, if they're open. Also while the player is closing, so a second Back doesn't reach the screen below. */
@Composable
private fun BackCloses(state: PlayerOverlayState, lyrics: PlayerOverlayState) {
    val scope = rememberCoroutineScope()
    // The navigation host registers its own Back handling late after a rotation. This one has to come after it.
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { withFrameNanos {}; ready = true }
    if (ready) BackHandler { scope.launch { if (lyrics.open) lyrics.go(false) else state.go(false) } }
}

/** Nothing to show, also when the queue was cleared from outside. Right after a rotation it's only not connected yet. */
@Composable
private fun CloseWhenEmpty(np: NowPlaying, state: PlayerOverlayState) {
    val scope = rememberCoroutineScope()
    val empty = np.path == null
    val up = state.open || state.visible // Also one that a finger was still pulling up.
    LaunchedEffect(empty, np.connected, up) {
        if (!empty || !up) return@LaunchedEffect
        if (!np.connected) delay(2000)
        // Not in here: a new song would stop it half way.
        scope.launch { state.go(false) }
    }
}

/** Light icons in the system bars over a dark player, whatever the app's own theme needs. The [status] bar isn't always over it. */
@Suppress("DEPRECATION") // From Android 10 on, the navigation bar is always clear and this changes nothing.
@Composable
private fun SystemBars(lightIcons: Boolean, status: Boolean) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(lightIcons, status) {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        val before = c.isAppearanceLightStatusBars to c.isAppearanceLightNavigationBars
        val barColor = window.navigationBarColor
        if (status) c.isAppearanceLightStatusBars = !lightIcons
        c.isAppearanceLightNavigationBars = !lightIcons
        // Android 8 and 9 put the color of the app's theme behind the buttons, which hides light ones.
        window.navigationBarColor = AndroidColor.TRANSPARENT
        onDispose {
            c.isAppearanceLightStatusBars = before.first
            c.isAppearanceLightNavigationBars = before.second
            window.navigationBarColor = barColor
        }
    }
}
