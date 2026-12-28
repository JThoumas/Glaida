package app.glaida.ui.player

import androidx.compose.foundation.MarqueeDefaults
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.glaida.data.MediaQuality
import app.glaida.data.Waveform
import app.glaida.player.NowPlaying
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.formatDuration
import java.io.File
import kotlinx.coroutines.flow.first

/** The design with the whole cover and the waveform. It fills its place, so that has to have a height. */
@Composable
internal fun ModernPlayer(np: NowPlaying, colors: PlayerColors, state: PlayerOverlayState, flight: CoverFlight) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val edge = Dimens.Gutter + Dimens.Inner
        val short = maxHeight < 640.dp
        if (maxWidth > maxHeight) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            CoverPager(np, flight, Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight().padding(end = edge), verticalArrangement = Arrangement.Center) {
                Controls(np, colors, state, flight, compact = true)
            }
        } else Column(Modifier.fillMaxSize()) {
            CoverPager(np, flight, Modifier.weight(1f).fillMaxWidth())
            Column(Modifier.fillMaxWidth().padding(horizontal = edge).padding(bottom = edge)) {
                Controls(np, colors, state, flight, compact = short)
            }
        }
    }
}

@Composable
private fun Controls(np: NowPlaying, colors: PlayerColors, state: PlayerOverlayState, flight: CoverFlight, compact: Boolean) {
    val player = LocalPlayer.current
    val gap = if (compact) Dimens.Inner / 2 else Dimens.Gutter

    Column(Modifier.fillMaxWidth().fliesToLyrics(flight, MaterialTheme.typography.headlineSmall.fontSize)) {
        Title(np.title, moving = state.settled && !flight.lyricsOpen)
        // Always there, so the controls don't move between songs with and without an artist.
        Text(np.artist.orEmpty(), style = MaterialTheme.typography.bodyLarge, color = colors.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Column(Modifier.fillMaxWidth().leavesForLyrics(flight)) {
        Spacer(Modifier.height(gap))
        Seek(np, colors, state)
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
}

/** A long title moves through, but not while nobody can see it. */
@Composable
private fun Title(text: String, moving: Boolean) {
    Text(
        text, Modifier.basicMarquee(iterations = if (moving) MarqueeDefaults.Iterations else 0),
        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, maxLines = 1,
    )
}

@Composable
private fun Transport(icon: ImageVector, label: String, size: Dp, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(size), enabled = enabled) { Icon(icon, label, Modifier.size(size * 0.8f)) }
}

/** The waveform, with the times and the quality below it. */
@Composable
private fun Seek(np: NowPlaying, colors: PlayerColors, state: PlayerOverlayState) {
    val player = LocalPlayer.current
    val ctx = LocalContext.current
    val pos = rememberPosition(player, np, smooth = state.settled, active = state.visible)
    // While dragging, the bar shows the finger's place and seeks once on release.
    val scrub = remember(np.path) { mutableStateOf<Float?>(null) }
    val duration = np.durationMs.coerceAtLeast(1L)
    // Belongs to the song, so the last one's waveform never shows for this one.
    var wave by remember(np.path) { mutableStateOf<FloatArray?>(null) }
    LaunchedEffect(np.path) {
        // Decoding waits until the player is all the way up, to keep the movement smooth. A short pull down doesn't stop it.
        snapshotFlow { state.settled }.first { it }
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
        modifier = Modifier.fillMaxWidth().height(48.dp),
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
