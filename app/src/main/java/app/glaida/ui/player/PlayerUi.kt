package app.glaida.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import app.glaida.data.MediaInfo
import app.glaida.data.MediaQuality
import app.glaida.data.Quality
import app.glaida.player.NowPlaying
import app.glaida.player.PlayerConnection
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.formatDuration
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.io.File

val LocalPlayer = staticCompositionLocalOf<PlayerConnection> { error("Player not provided") }

/** Cover art of the media file at [path], or [fallback] while loading and when it has none. */
@Composable
fun Artwork(path: String?, size: Dp, modifier: Modifier = Modifier, fallback: ImageVector = Icons.Rounded.MusicNote, corner: Dp = 8.dp) {
    val ctx = LocalContext.current
    val art by produceState(path?.let { MediaInfo.peek(File(it))?.art }, path) {
        value = path?.let { MediaInfo.load(ctx, File(it)).art }
    }
    val shape = RoundedCornerShape(corner)
    Box(
        modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        val a = art
        if (a != null) AsyncImage(a, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(fallback, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(size / 2))
    }
}

/** Format and quality of the media file at [path], or null while loading and when it can't be read. */
@Composable
private fun rememberQuality(path: String?): Quality? {
    val ctx = LocalContext.current
    val q by produceState(path?.let { MediaInfo.peek(File(it))?.quality }, path) {
        // On a track change, don't leave the previous file's label up while this one loads.
        value = path?.let { MediaInfo.peek(File(it))?.quality }
        value = path?.let { MediaInfo.load(ctx, File(it)).quality }
    }
    return q
}

/**
 * Position in ms. The player doesn't push position updates, so it's read while playing (on every frame if [smooth],
 * else twice a second) and after every jump, which also covers seeking while paused.
 */
@Composable
private fun rememberPosition(player: PlayerConnection, np: NowPlaying, smooth: Boolean): MutableLongState {
    val pos = remember { mutableLongStateOf(player.positionMs) }
    LaunchedEffect(np.path, np.isPlaying, np.jumps, smooth) {
        pos.longValue = player.positionMs
        while (np.isPlaying) {
            if (smooth) withFrameMillis {} else delay(500)
            pos.longValue = player.positionMs
        }
    }
    return pos
}

/** The bar above the navigation bar while something is queued. [insetBottom] when no nav bar is below it. */
@Composable
fun MiniPlayer(insetBottom: Boolean) {
    val player = LocalPlayer.current
    val np by player.state.collectAsState()
    if (np.path == null) return
    var open by remember { mutableStateOf(false) }
    val pos = rememberPosition(player, np, smooth = false)
    val quality = rememberQuality(np.path)

    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(if (insetBottom) Modifier.navigationBarsPadding() else Modifier) {
            LinearProgressIndicator(
                progress = { if (np.durationMs > 0) (pos.longValue.toFloat() / np.durationMs).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                drawStopIndicator = {},
            )
            Row(
                Modifier.fillMaxWidth().clickable { open = true }.padding(horizontal = Dimens.Gutter, vertical = Dimens.Inner),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
            ) {
                Artwork(np.path, 44.dp)
                Column(Modifier.weight(1f)) {
                    Text(np.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // The quality keeps its full width; a long artist name is what gets shortened.
                    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                        np.artist?.let {
                            Text(it, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        quality?.let {
                            Text(MediaQuality.short(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
                IconButton(player::togglePlay) {
                    Icon(if (np.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (np.isPlaying) "Pause" else "Play")
                }
                IconButton(player::next, enabled = np.hasNext) { Icon(Icons.Rounded.SkipNext, "Next") }
            }
        }
    }
    if (open) PlayerSheet(np, onDismiss = { open = false })
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PlayerSheet(np: NowPlaying, onDismiss: () -> Unit) {
    val player = LocalPlayer.current
    val chips = rememberQuality(np.path)?.let(MediaQuality::chips).orEmpty()

    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Dimens.Gutter * 2).padding(bottom = Dimens.Gutter * 2),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Dimens.Gap),
        ) {
            Box(Modifier.fillMaxWidth().widthIn(max = 360.dp).aspectRatio(1f), contentAlignment = Alignment.Center) {
                Artwork(np.path, 320.dp, Modifier.fillMaxSize(), corner = 24.dp)
            }
            Spacer(Modifier.height(Dimens.Inner))
            Column(Modifier.fillMaxWidth()) {
                Text(np.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                np.artist?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (chips.isNotEmpty()) {
                    FlowRow(
                        Modifier.padding(top = Dimens.Inner),
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Inner), verticalArrangement = Arrangement.spacedBy(Dimens.Inner),
                    ) { chips.forEach { QualityChip(it) } }
                }
            }
            SeekBar(player, np)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                ToggleIcon(Icons.Rounded.Shuffle, "Shuffle", np.shuffle, player::toggleShuffle)
                IconButton(player::previous, Modifier.size(56.dp)) { Icon(Icons.Rounded.SkipPrevious, "Previous", Modifier.size(32.dp)) }
                FilledIconButton(player::togglePlay, Modifier.size(72.dp)) {
                    Icon(if (np.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (np.isPlaying) "Pause" else "Play", Modifier.size(36.dp))
                }
                IconButton(player::next, Modifier.size(56.dp), enabled = np.hasNext) { Icon(Icons.Rounded.SkipNext, "Next", Modifier.size(32.dp)) }
                ToggleIcon(
                    if (np.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    when (np.repeatMode) { Player.REPEAT_MODE_ONE -> "Repeat one"; Player.REPEAT_MODE_ALL -> "Repeat all"; else -> "Repeat off" },
                    np.repeatMode != Player.REPEAT_MODE_OFF, player::cycleRepeat,
                )
            }
        }
    }
}

/** The slider and the times below it. On its own, so that only this recomposes as the position moves. */
@Composable
private fun SeekBar(player: PlayerConnection, np: NowPlaying) {
    val pos = rememberPosition(player, np, smooth = true)
    // While dragging, the slider shows the drag position and seeks once on release.
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val dur = np.durationMs.coerceAtLeast(1L)
    val shown = if (dragging) (dragValue * dur).toLong() else pos.longValue

    Column(Modifier.fillMaxWidth()) {
        Slider(
            value = if (dragging) dragValue else (shown.toFloat() / dur).coerceIn(0f, 1f),
            onValueChange = { dragging = true; dragValue = it },
            onValueChangeFinished = {
                val target = (dragValue * dur).toLong()
                player.seekTo(target)
                pos.longValue = target // Without this the thumb is back at the old position for a frame.
                dragging = false
            },
            enabled = np.durationMs > 0,
        )
        Row(Modifier.fillMaxWidth()) {
            Text(formatDuration(shown / 1000).ifEmpty { "0:00" }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text(formatDuration(np.durationMs / 1000), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun QualityChip(text: String) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer, shape = RoundedCornerShape(8.dp)) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ToggleIcon(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick,
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) { Icon(icon, label) }
}
