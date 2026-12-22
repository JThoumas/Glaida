package app.glaida.ui.player

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import app.glaida.data.MediaQuality
import app.glaida.data.P
import app.glaida.data.Waveform
import app.glaida.player.NowPlaying
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.formatDuration
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The player over the whole screen, above everything else in the app. Swiping it down or Back closes it. */
@Composable
fun FullPlayer(state: PlayerOverlayState) {
    val player = LocalPlayer.current
    val np by player.state.collectAsState()
    val path = np.path
    // Nothing to show, also when the queue was cleared from outside. Right after a rotation it's only not connected yet.
    LaunchedEffect(path == null, np.connected, state.open) {
        if (path == null && state.open) { if (!np.connected) delay(2000); state.go(false) }
    }
    if (path == null || !state.visible) return

    val scope = rememberCoroutineScope()
    val cover = rememberCover(path)
    val colors = playerColors(cover, solid = MaterialTheme.colorScheme.surface)

    // The navigation host registers its own Back handling late after a rotation. This one has to come after it.
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { withFrameNanos {}; ready = true }
    // Also while it's closing, so a second Back doesn't reach the screen below.
    if (ready) BackHandler { scope.launch { state.go(false) } }
    StatusBarIcons(light = colors.dark, active = state.progress > 0.9f)

    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { translationY = (1f - state.progress) * size.height }
            .background(colors.background)
            .pointerInput(Unit) {} // Nothing below may be touched through it.
            .dragsPlayer(state)
            .semantics {
                paneTitle = "Player"
                dismiss { scope.launch { state.go(false) }; true }
            },
    ) {
        if (LocalSettingsState.current[P.playerBackground] == "gradient") Backdrop(cover, colors)
        CompositionLocalProvider(LocalContentColor provides colors.content) {
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                val edge = Dimens.Gutter + Dimens.Inner
                val short = maxHeight < 640.dp
                if (maxWidth > maxHeight) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    CoverPager(np, Modifier.weight(1f).fillMaxHeight())
                    Column(Modifier.weight(1f).fillMaxHeight().padding(end = edge), verticalArrangement = Arrangement.Center) {
                        Controls(np, colors, state, compact = true)
                    }
                } else Column(Modifier.fillMaxSize()) {
                    CoverPager(np, Modifier.weight(1f).fillMaxWidth())
                    Column(Modifier.fillMaxWidth().padding(horizontal = edge).padding(bottom = edge)) {
                        Controls(np, colors, state, compact = short)
                    }
                }
            }
        }
    }
}

/** Light status bar icons over a dark player, whatever the app's own theme needs. */
@Composable
private fun StatusBarIcons(light: Boolean, active: Boolean) {
    val window = LocalActivity.current?.window ?: return
    if (active) DisposableEffect(light) {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        val before = c.isAppearanceLightStatusBars to c.isAppearanceLightNavigationBars
        c.isAppearanceLightStatusBars = !light
        c.isAppearanceLightNavigationBars = !light
        onDispose { c.isAppearanceLightStatusBars = before.first; c.isAppearanceLightNavigationBars = before.second }
    }
}

@Composable
private fun ColumnScope.Controls(np: NowPlaying, colors: PlayerColors, state: PlayerOverlayState, compact: Boolean) {
    val player = LocalPlayer.current
    val gap = if (compact) Dimens.Inner / 2 else Dimens.Gutter

    Text(np.title, Modifier.basicMarquee(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
    // Always there, so the controls don't move between songs with and without an artist.
    Text(np.artist.orEmpty(), style = MaterialTheme.typography.bodyLarge, color = colors.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Spacer(Modifier.height(gap))
    Seek(np, colors, state, if (compact) 48.dp else 72.dp)
    Spacer(Modifier.height(gap))
    val name = rememberModeName()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ModeButton(name, colors)
        ModeName(name, colors, Modifier.weight(1f))
        ShuffleButton(np, colors)
    }
    Spacer(Modifier.height(gap))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        val big = if (compact) 64.dp else 88.dp
        Transport(Icons.Rounded.FastRewind, "Previous", big - 16.dp, onClick = player::previous)
        Transport(if (np.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (np.isPlaying) "Pause" else "Play", big, onClick = player::togglePlay)
        Transport(Icons.Rounded.FastForward, "Next", big - 16.dp, enabled = np.nextPath != null, onClick = player::next)
    }
    Volume(colors, Modifier.padding(top = gap))
}

@Composable
private fun Transport(icon: ImageVector, label: String, size: Dp, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(size), enabled = enabled) { Icon(icon, label, Modifier.size(size * 0.8f)) }
}

/** The waveform, with the times and the quality below it. */
@Composable
private fun Seek(np: NowPlaying, colors: PlayerColors, state: PlayerOverlayState, height: Dp) {
    val player = LocalPlayer.current
    val ctx = LocalContext.current
    val pos = rememberPosition(player, np, smooth = true)
    // While dragging, the bar shows the finger's place and seeks once on release.
    val scrub = remember(np.path) { mutableStateOf<Float?>(null) }
    val duration = np.durationMs.coerceAtLeast(1L)
    // Belongs to the song, so the last one's waveform never shows for this one.
    var wave by remember(np.path) { mutableStateOf<FloatArray?>(null) }
    LaunchedEffect(np.path) {
        // Decoding waits until the player is all the way up, to keep the movement smooth. A short pull down doesn't stop it.
        snapshotFlow { state.covers }.first { it }
        wave = np.path?.let { Waveform.load(ctx, File(it)) }
    }
    val seconds by remember(np.path, duration) {
        derivedStateOf { (scrub.value?.let { (it * duration).toLong() } ?: pos.longValue).coerceIn(0L, duration) / 1000 }
    }
    val total = formatDuration(np.durationMs / 1000).ifEmpty { "0:00" }
    val quality = rememberQuality(np.path)

    WaveformBar(
        wave, position = { scrub.value ?: (pos.longValue.toFloat() / duration) }, color = colors.accent, enabled = np.durationMs > 0,
        valueText = { "${formatDuration(seconds).ifEmpty { "0:00" }} of $total" },
        onScrub = { scrub.value = it },
        onSeek = {
            val target = (it * duration).toLong()
            player.seekTo(target)
            pos.longValue = target // Without this the bar is back at the old position for a frame.
            scrub.value = null
        },
        onCancel = { scrub.value = null },
        modifier = Modifier.fillMaxWidth().height(height),
    )
    Row(Modifier.fillMaxWidth().padding(top = Dimens.Inner).heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        val style = MaterialTheme.typography.labelLarge
        Text(formatDuration(seconds).ifEmpty { "0:00" }, Modifier.weight(1f), style = style, color = colors.dim)
        quality?.let(MediaQuality::full)?.takeIf { it.isNotEmpty() }?.let {
            Text(
                it, Modifier.border(1.dp, colors.content.copy(alpha = 0.25f), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium, color = colors.dim, maxLines = 1,
            )
        }
        Text(total, Modifier.weight(1f), style = style, color = colors.dim, textAlign = TextAlign.End)
    }
}
