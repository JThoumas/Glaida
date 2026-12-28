package app.glaida.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.glaida.data.MediaQuality
import app.glaida.player.NowPlaying
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.formatDuration

/** The design with a square cover and a plain slider. It does everything [ModernPlayer] does, and is only as high as it needs to be. */
@Composable
internal fun ClassicPlayer(np: NowPlaying, colors: PlayerColors, state: PlayerOverlayState, flight: CoverFlight) {
    BoxWithConstraints {
        val pad = Modifier.fillMaxWidth().padding(horizontal = Dimens.Gutter * 2).padding(bottom = Dimens.Gutter * 2)
        if (maxWidth > maxHeight) Row(pad, horizontalArrangement = Arrangement.spacedBy(Dimens.Gutter * 2), verticalAlignment = Alignment.CenterVertically) {
            CoverPager(np, flight, Modifier.weight(0.7f).aspectRatio(1f), square = true)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) { Controls(np, colors, state, flight, Dimens.Inner) }
        } else Column(pad, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
            // Gives way to the controls on a short screen.
            CoverPager(np, flight, Modifier.weight(1f, fill = false).padding(bottom = Dimens.Inner).widthIn(max = 360.dp).aspectRatio(1f), square = true)
            Controls(np, colors, state, flight, Dimens.Gap)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Controls(np: NowPlaying, colors: PlayerColors, state: PlayerOverlayState, flight: CoverFlight, gap: Dp) {
    val player = LocalPlayer.current
    val chips = rememberQuality(np.path)?.let(MediaQuality::chips).orEmpty()
    val name = rememberModeName()

    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().fliesToLyrics(flight, MaterialTheme.typography.titleLarge.fontSize)) {
            Text(np.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            np.artist?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = colors.dim, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (chips.isNotEmpty()) FlowRow(
            Modifier.leavesForLyrics(flight).padding(top = Dimens.Inner),
            horizontalArrangement = Arrangement.spacedBy(Dimens.Inner), verticalArrangement = Arrangement.spacedBy(Dimens.Inner),
        ) {
            chips.forEach {
                Text(
                    it, Modifier.clip(RoundedCornerShape(8.dp)).background(colors.accent.copy(alpha = 0.2f)).padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
    Column(Modifier.fillMaxWidth().leavesForLyrics(flight), verticalArrangement = Arrangement.spacedBy(gap)) {
        SeekSlider(np, colors, state, name)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            ShuffleButton(np, colors)
            IconButton(player::previous, Modifier.size(56.dp)) { Icon(Icons.Rounded.SkipPrevious, "Previous", Modifier.size(32.dp)) }
            FilledIconButton(
                player::togglePlay, Modifier.size(72.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.accent, contentColor = colors.onAccent),
            ) { Icon(if (np.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (np.isPlaying) "Pause" else "Play", Modifier.size(36.dp)) }
            IconButton(player::next, Modifier.size(56.dp), enabled = np.nextPath != null) { Icon(Icons.Rounded.SkipNext, "Next", Modifier.size(32.dp)) }
            ModeButton(name, colors)
        }
        Volume(colors)
    }
}

/** The slider and the times below it. On its own, so that only this recomposes as the position moves. */
@Composable
internal fun SeekSlider(np: NowPlaying, colors: PlayerColors, state: PlayerOverlayState, name: ModeNameState? = null) {
    val player = LocalPlayer.current
    val pos = rememberPosition(player, np, smooth = state.settled, active = state.visible)
    // While dragging, the slider shows the drag position and seeks once on release.
    var drag by remember(np.path) { mutableStateOf<Float?>(null) }
    val duration = np.durationMs.coerceAtLeast(1L)
    val shown = drag ?: (pos.longValue.toFloat() / duration).coerceIn(0f, 1f)
    val time = formatDuration((shown * duration).toLong() / 1000).ifEmpty { "0:00" }
    val total = formatDuration(np.durationMs / 1000).ifEmpty { "0:00" }

    Column(Modifier.fillMaxWidth()) {
        Slider(
            value = shown,
            onValueChange = { drag = it },
            onValueChangeFinished = {
                drag?.let {
                    val target = (it * duration).toLong()
                    player.seekTo(target)
                    pos.longValue = target // Without this the thumb is back at the old position for a frame.
                }
                drag = null
            },
            modifier = Modifier.semantics { contentDescription = "Position in the song"; stateDescription = "$time of $total" },
            enabled = np.durationMs > 0,
            colors = SliderDefaults.colors(
                thumbColor = colors.accent, activeTrackColor = colors.accent, inactiveTrackColor = colors.content.copy(alpha = 0.2f),
                disabledThumbColor = colors.dim, disabledActiveTrackColor = colors.dim, disabledInactiveTrackColor = colors.content.copy(alpha = 0.12f),
            ),
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(time, style = MaterialTheme.typography.labelMedium, color = colors.dim)
            if (name != null) ModeName(name, colors, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
            Text(total, style = MaterialTheme.typography.labelMedium, color = colors.dim)
        }
    }
}
