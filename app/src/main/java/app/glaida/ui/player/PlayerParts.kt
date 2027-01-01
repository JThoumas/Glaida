package app.glaida.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.Cover
import app.glaida.data.Covers
import app.glaida.data.MediaInfo
import app.glaida.data.P
import app.glaida.data.UiText
import app.glaida.player.NowPlaying
import app.glaida.player.PlayMode
import app.glaida.player.PlayerConnection
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.formatDuration
import coil.compose.AsyncImage
import com.materialkolor.dynamicColorScheme
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** What the player is drawn with, which depends on its own settings and not only on the app's theme. */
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
    val cover by produceState(Covers.peek(path)?.cover, path, MediaInfo.version(path)) { value = Covers.load(ctx, path).cover }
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

/** The space around a cover in the player, and its corners. */
internal object CoverSpace {
    val Horizontal = Dimens.Gutter + Dimens.Inner
    val Vertical = Dimens.Gutter
    val Corner = 28.dp
}

/** The covers of this song and its neighbors in a row, for swiping to another song. [square] crops them. */
@Composable
internal fun CoverPager(np: NowPlaying, flight: CoverFlight, square: Boolean, modifier: Modifier) {
    val swipe = rememberSongSwipe(np, hidden = { flight.flying })
    SongRow(
        np, swipe,
        modifier.onPlaced(flight::pagerIsAt).swipesSongs(swipe, np).graphicsLayer { alpha = if (flight.flying) 0f else 1f - part(flight.lyricsProgress, 0f, 0.4f) },
    ) { path, _ -> CoverArt(path, square, Modifier.fillMaxSize()) }
}

/** The whole cover in its own proportions, or cropped to a [square]. */
@Composable
private fun CoverArt(path: String, square: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current
    val loaded by produceState(Covers.peek(path), path, MediaInfo.version(path)) { value = Covers.load(ctx, path) }
    val shape = RoundedCornerShape(CoverSpace.Corner)
    Box(modifier.padding(horizontal = CoverSpace.Horizontal, vertical = CoverSpace.Vertical), contentAlignment = Alignment.Center) {
        val l = loaded ?: return@Box
        val cover = l.cover
        // By the cover, because its file has the same name after it was deleted and made again.
        if (cover != null) key(cover) {
            AsyncImage(cover.file, null, Modifier.aspectRatio(if (square) 1f else cover.width.toFloat() / cover.height).clip(shape), contentScale = ContentScale.Crop)
        } else Box(
            Modifier.aspectRatio(1f).clip(shape).background(LocalContentColor.current.copy(alpha = 0.08f)), contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.MusicNote, null, Modifier.size(96.dp), tint = LocalContentColor.current.copy(alpha = 0.5f)) }
    }
}

/** Where the song is, or the finger while it drags. The song only jumps once, when the finger lets go. */
@Stable
internal class SongPosition(private val player: PlayerConnection, private val now: MutableLongState, private val durationMs: Long) {
    private val duration = durationMs.coerceAtLeast(1L)
    val known get() = durationMs > 0
    var finger by mutableStateOf<Float?>(null)
    /** From 0 to 1. */
    val part get() = finger ?: (now.longValue.toFloat() / duration).coerceIn(0f, 1f)
    /** [part] in steps too small to see. It changes on every frame, and a slider is built again for every new value. */
    val slider by derivedStateOf { finger ?: inSteps(part) }
    private val seconds by derivedStateOf { (finger?.let { (it * duration).toLong() } ?: now.longValue).coerceIn(0L, duration) / 1000 }
    val time get() = formatDuration(seconds).ifEmpty { "0:00" }
    val total = formatDuration(durationMs / 1000).ifEmpty { "0:00" }
    val spoken get() = UiText(R.string.place_of, time, total)

    fun letGo() {
        finger?.let {
            val target = (it * duration).toLong()
            player.seekTo(target)
            now.longValue = target // Without this it's back at the old position for a frame.
        }
        finger = null
    }
}

/** The nearest of 2000 steps. On a phone, each is less than a pixel of a slider. */
internal fun inSteps(part: Float): Float = (part * 2000).roundToInt() / 2000f

@Composable
internal fun rememberSongPosition(np: NowPlaying, state: PlayerOverlayState): SongPosition {
    val player = LocalPlayer.current
    val now = rememberPosition(player, np, smooth = state.settled, active = state.visible)
    return remember(player, np.path, np.durationMs, now) { SongPosition(player, now, np.durationMs) }
}

@Composable
internal fun PositionSlider(at: SongPosition, colors: PlayerColors, modifier: Modifier = Modifier) {
    val name = stringResource(R.string.song_position)
    val res = LocalResources.current
    Slider(
        value = at.slider, onValueChange = { at.finger = it }, onValueChangeFinished = at::letGo,
        modifier = modifier.semantics { contentDescription = name; stateDescription = at.spoken.resolve(res) },
        enabled = at.known,
        colors = SliderDefaults.colors(
            thumbColor = colors.accent, activeTrackColor = colors.accent, inactiveTrackColor = colors.content.copy(alpha = 0.2f),
            disabledThumbColor = colors.dim, disabledActiveTrackColor = colors.dim, disabledInactiveTrackColor = colors.content.copy(alpha = 0.12f),
        ),
    )
}

/** The time and the length of the song, with [middle] between them. */
@Composable
internal fun SongTimes(at: SongPosition, colors: PlayerColors, style: TextStyle, modifier: Modifier = Modifier, middle: @Composable () -> Unit = {}) =
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // The times come first, so a long name can't push them away.
        val width = Modifier.widthIn(min = 56.dp)
        Text(at.time, width, style = style, color = colors.dim, maxLines = 1)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { middle() }
        Text(at.total, width, style = style, color = colors.dim, textAlign = TextAlign.End, maxLines = 1)
    }

/** The slider and the times below it, for the page with the lyrics. On its own, so that only this recomposes as the position moves. */
@Composable
internal fun SeekSlider(np: NowPlaying, colors: PlayerColors, state: PlayerOverlayState) {
    val at = rememberSongPosition(np, state)
    Column(Modifier.fillMaxWidth()) {
        PositionSlider(at, colors)
        SongTimes(at, colors, MaterialTheme.typography.labelMedium)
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
            Text(stringResource(mode.label), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelLarge, color = colors.content, maxLines = 1)
        }
    }
}

@Composable
internal fun ModeButton(name: ModeNameState, colors: PlayerColors) {
    val player = LocalPlayer.current
    val mode by player.mode.collectAsState()
    val label = stringResource(mode.label)
    IconButton({ player.nextMode(); name.taps++ }, Modifier.semantics { stateDescription = label }) { ModeIcon(mode, colors) }
}

@Composable
internal fun ShuffleButton(np: NowPlaying, colors: PlayerColors) {
    val state = stringResource(if (np.shuffle) R.string.on else R.string.off)
    IconButton(LocalPlayer.current::toggleShuffle, Modifier.semantics { stateDescription = state }) {
        Icon(Icons.Rounded.Shuffle, stringResource(R.string.player_shuffle), tint = if (np.shuffle) colors.accent else colors.dim)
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
        Icon(if (mode.repeats) Icons.Rounded.Repeat else Icons.AutoMirrored.Rounded.KeyboardTab, stringResource(R.string.repeat_mode), Modifier.size(24.dp), tint = tint)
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
