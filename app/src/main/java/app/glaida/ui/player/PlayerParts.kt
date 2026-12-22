package app.glaida.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardTab
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.glaida.data.Cover
import app.glaida.data.Covers
import app.glaida.data.P
import app.glaida.player.NowPlaying
import app.glaida.player.PlayMode
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalSettingsState
import coil.compose.AsyncImage
import com.materialkolor.dynamicColorScheme
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** What the full player is drawn with, which depends on its own settings and not only on the app's theme. */
@Immutable
internal data class PlayerColors(val background: Color, val content: Color, val accent: Color, val onAccent: Color) {
    val dark: Boolean get() = background.luminance() < 0.5f
    val dim: Color get() = content.copy(alpha = 0.65f)
}

/** [solid] is the background when the user picked the theme's color. */
@Composable
internal fun playerColors(cover: Cover?, solid: Color): PlayerColors {
    val st = LocalSettingsState.current
    val theme = MaterialTheme.colorScheme
    val useTheme = st[P.playerBackground] == "solid"
    val background = if (useTheme) solid else Color.Black
    val dark = background.luminance() < 0.5f
    val themeIsDark = theme.surface.luminance() < 0.5f
    // The light theme's primary is too dark for a black background; its inverse is made for that.
    val own = if (dark == themeIsDark) theme.primary to theme.onPrimary else theme.inversePrimary to Color.Black
    val seed = cover?.seed?.takeIf { st[P.playerCoverColors] }
    val (accent, onAccent) = remember(seed, dark, own) {
        seed?.let { dynamicColorScheme(Color(it), isDark = dark, isAmoled = false) }?.let { it.primary to it.onPrimary } ?: own
    }
    return PlayerColors(
        background, if (useTheme) theme.onSurface else Color.White,
        animateColorAsState(accent, tween(400), label = "accent").value, animateColorAsState(onAccent, tween(400), label = "onAccent").value,
    )
}

/** The cover of the song at [path]. Keeps the last song's until the next one is loaded, so the colors fade from one to the other. */
@Composable
internal fun rememberCover(path: String): Cover? {
    val ctx = LocalContext.current
    val cover by produceState(Covers.peek(path)?.cover, path) { value = Covers.load(ctx, path).cover }
    return cover
}

/** The cover's colors, strongly blurred and fading to black. Without a cover, the accent color does the same. */
@Composable
internal fun Backdrop(cover: Cover?, colors: PlayerColors, modifier: Modifier = Modifier) {
    Crossfade(cover, modifier, animationSpec = tween(500), label = "backdrop") { c ->
        val image = remember(c) { c?.backdrop?.asImageBitmap() }
        Canvas(Modifier.fillMaxSize()) {
            if (image != null) drawImage(image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium)
            else drawRect(colors.accent, alpha = 0.5f)
            drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.3f), 0.5f to Color.Black.copy(alpha = 0.65f), 0.85f to Color.Black))
        }
    }
}

/** The covers of this song and its neighbors in a row. Letting go of a swipe past a quarter changes the song. [square] crops them. */
@Composable
internal fun CoverPager(np: NowPlaying, modifier: Modifier, square: Boolean = false) {
    val player = LocalPlayer.current
    val path = np.path ?: return
    var width by remember { mutableIntStateOf(1) }
    // Belongs to the song: once the next one is current, its cover is in the middle without moving.
    val shift = remember(path) { mutableFloatStateOf(0f) }
    val flick = with(LocalDensity.current) { 400.dp.toPx() }

    Box(
        modifier.clipToBounds().onSizeChanged { width = it.width.coerceAtLeast(1) }.draggable(
            rememberDraggableState { d ->
                val to = shift.floatValue + d
                val nothingThere = (to > 0 && np.previousPath == null) || (to < 0 && np.nextPath == null)
                shift.floatValue += if (nothingThere) d / 4 else d
            },
            Orientation.Horizontal,
            onDragStopped = { v ->
                val at = shift.floatValue
                val step = when {
                    np.nextPath != null && at < 0 && (v < -flick || (at < -width / 4f && v < flick)) -> 1
                    np.previousPath != null && at > 0 && (v > flick || (at > width / 4f && v > -flick)) -> -1
                    else -> 0
                }
                animate(at, -step * width.toFloat(), v, tween(220)) { x, _ -> shift.floatValue = x }
                // The song may have ended by itself during the animation.
                if (step != 0 && player.state.value.path == path) {
                    if (step > 0) player.next() else player.previousSong()
                    delay(1000)
                    shift.floatValue = 0f // Still the same song, so the change didn't work.
                }
            },
        ),
    ) {
        val slots = listOf(np.previousPath to -1, path to 0, np.nextPath to 1)
        val seen = mutableMapOf<String, Int>()
        slots.sortedBy { it.second != 0 }.forEach { (p, slot) ->
            if (p == null) return@forEach
            // Keeps each loaded picture when the songs move up by one. Two songs on repeat are each other's both neighbors.
            val copy = seen.merge(p, 1, Int::plus)
            key(p, copy) {
                CoverArt(p, square, Modifier.fillMaxSize().graphicsLayer { translationX = shift.floatValue + slot * size.width })
            }
        }
    }
}

/** The whole cover in its own proportions, or cropped to fill a [square] place. */
@Composable
private fun CoverArt(path: String, square: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current
    val loaded by produceState(Covers.peek(path), path) { value = Covers.load(ctx, path) }
    val shape = RoundedCornerShape(28.dp)
    val space = if (square) Modifier else Modifier.padding(horizontal = Dimens.Gutter + Dimens.Inner, vertical = Dimens.Gutter)
    Box(modifier.then(space), contentAlignment = Alignment.Center) {
        val l = loaded ?: return@Box
        val cover = l.cover
        if (cover != null) AsyncImage(
            cover.file, null, Modifier.aspectRatio(if (square) 1f else cover.width.toFloat() / cover.height).clip(shape), contentScale = ContentScale.Crop,
        ) else Box(
            Modifier.aspectRatio(1f).clip(shape).background(LocalContentColor.current.copy(alpha = 0.08f)), contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.MusicNote, null, Modifier.size(96.dp), tint = LocalContentColor.current.copy(alpha = 0.5f)) }
    }
}

/** Shows the name of a newly picked repeat mode for a moment. */
@Stable
internal class ModeNameState {
    var taps by mutableIntStateOf(0)
    var visible by mutableStateOf(false)
}

@Composable
internal fun rememberModeName(): ModeNameState {
    val s = remember { ModeNameState() }
    LaunchedEffect(s.taps) { if (s.taps > 0) { s.visible = true; delay(2000); s.visible = false } }
    return s
}

@Composable
internal fun ModeName(name: ModeNameState, colors: PlayerColors, modifier: Modifier = Modifier) {
    val mode by LocalPlayer.current.mode.collectAsState()
    Box(modifier, contentAlignment = Alignment.Center) {
        AnimatedVisibility(name.visible, enter = fadeIn(), exit = fadeOut()) {
            Text(mode.label, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelLarge, color = colors.content, maxLines = 1)
        }
    }
}

@Composable
internal fun ModeButton(name: ModeNameState, colors: PlayerColors) {
    val player = LocalPlayer.current
    val mode by player.mode.collectAsState()
    IconButton({ player.nextMode(); name.taps++ }, Modifier.semantics { stateDescription = mode.label }) { ModeIcon(mode, colors) }
}

@Composable
internal fun ShuffleButton(np: NowPlaying, colors: PlayerColors) {
    IconButton(LocalPlayer.current::toggleShuffle, Modifier.semantics { stateDescription = if (np.shuffle) "On" else "Off" }) {
        Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (np.shuffle) colors.accent else colors.dim)
    }
}

/** An arrow that stops at a line or goes around, and what it's about: a song, a folder or all folders. */
@Composable
private fun ModeIcon(mode: PlayMode, colors: PlayerColors) {
    val tint = if (mode.repeats) colors.accent else colors.dim
    val what = when {
        mode.allFolders -> Icons.Rounded.FolderCopy
        mode == PlayMode.SONG_ONCE || mode == PlayMode.SONG_REPEAT -> Icons.Rounded.MusicNote
        else -> Icons.Rounded.Folder
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(if (mode.repeats) Icons.Rounded.Repeat else Icons.AutoMirrored.Rounded.KeyboardTab, "Repeat mode", Modifier.size(24.dp), tint = tint)
        Icon(what, null, Modifier.size(14.dp), tint = tint)
    }
}

/** Nothing if it's turned off in the settings, or if the phone's volume can't be changed. */
@Composable
internal fun Volume(colors: PlayerColors, modifier: Modifier = Modifier) {
    val player = LocalPlayer.current
    val now by player.volume.collectAsState()
    val volume = now?.takeIf { LocalSettingsState.current[P.playerVolume] } ?: return
    // The finger's place while dragging; the phone's own steps are coarser.
    var drag by remember { mutableStateOf<Float?>(null) }
    val steps = volume.max - volume.min
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
        Icon(Icons.AutoMirrored.Rounded.VolumeDown, null, Modifier.size(22.dp), tint = colors.dim)
        VolumeBar(
            drag ?: ((volume.level - volume.min).toFloat() / steps), colors.accent, colors.content.copy(alpha = 0.15f),
            onChange = {
                drag = it
                val level = volume.min + (it * steps).roundToInt()
                if (level != volume.level) player.setVolume(level)
            },
            onDone = { drag = null },
            modifier = Modifier.weight(1f).height(40.dp),
        )
        Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(22.dp), tint = colors.dim)
    }
}
