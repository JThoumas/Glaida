package app.glaida.ui.player

import androidx.compose.foundation.MarqueeDefaults
import androidx.compose.foundation.basicMarquee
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.Waveform
import app.glaida.player.NowPlaying
import app.glaida.ui.common.Dimens
import java.io.File
import kotlinx.coroutines.flow.first

/**
 * The open player. It fills its place, so that has to have a height. The [classic] style is a skin of it: a square cover, a
 * plain slider and a round play button.
 */
@Composable
internal fun PlayerDesign(np: NowPlaying, colors: PlayerColors, state: PlayerOverlayState, flight: CoverFlight, classic: Boolean) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val edge = Dimens.Gutter + Dimens.Inner
        val short = maxHeight < 640.dp
        if (maxWidth > maxHeight) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            CoverPager(np, flight, square = classic, Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight().padding(end = edge), verticalArrangement = Arrangement.Center) {
                Controls(np, colors, state, flight, classic, compact = true)
            }
        } else Column(Modifier.fillMaxSize()) {
            CoverPager(np, flight, square = classic, Modifier.weight(1f).fillMaxWidth())
            Column(Modifier.fillMaxWidth().padding(horizontal = edge).padding(bottom = edge)) {
                Controls(np, colors, state, flight, classic, compact = short)
            }
        }
    }
}

@Composable
private fun Controls(np: NowPlaying, colors: PlayerColors, state: PlayerOverlayState, flight: CoverFlight, classic: Boolean, compact: Boolean) {
    val player = LocalPlayer.current
    val gap = if (compact) Dimens.Inner / 2 else Dimens.Gutter

    Column(Modifier.fillMaxWidth().fliesToLyrics(flight, MaterialTheme.typography.headlineSmall.fontSize)) {
        Title(np.title, moving = state.settled && !flight.lyricsOpen)
        // Always there, so the controls don't move between songs with and without an artist.
        Text(np.artist.orEmpty(), style = MaterialTheme.typography.bodyLarge, color = colors.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Column(Modifier.fillMaxWidth().leavesForLyrics(flight)) {
        Spacer(Modifier.height(gap))
        Seek(np, colors, state, classic)
        Spacer(Modifier.height(gap))
        val name = rememberModeName()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ModeButton(name, colors)
            ModeName(name, colors, Modifier.weight(1f))
            ShuffleButton(name, colors)
        }
        Spacer(Modifier.height(gap))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            val big = if (compact) 64.dp else 88.dp
            val playIcon = if (np.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
            val playLabel = if (np.isPlaying) stringResource(R.string.player_pause) else stringResource(R.string.player_play)
            Transport(if (classic) Icons.Rounded.SkipPrevious else Icons.Rounded.FastRewind, stringResource(R.string.player_previous), big - 16.dp, onClick = player::previous)
            if (classic) FilledIconButton(
                player::togglePlay, Modifier.size(big),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.accent, contentColor = colors.onAccent),
            ) { Icon(playIcon, playLabel, Modifier.size(big / 2)) }
            else Transport(playIcon, playLabel, big, onClick = player::togglePlay)
            Transport(if (classic) Icons.Rounded.SkipNext else Icons.Rounded.FastForward, stringResource(R.string.player_next), big - 16.dp, enabled = np.nextPath != null, onClick = player::next)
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

/** The waveform or the [classic] slider, with the times and the [InfoBubble] below it. */
@Composable
private fun Seek(np: NowPlaying, colors: PlayerColors, state: PlayerOverlayState, classic: Boolean) {
    val at = rememberSongPosition(np, state)
    val height = Modifier.fillMaxWidth().height(48.dp)
    if (classic) PositionSlider(at, colors, height) else Wave(np, at, colors, state, height)
    SongTimes(at, colors, MaterialTheme.typography.labelLarge, Modifier.padding(top = Dimens.Inner).heightIn(min = 24.dp)) { InfoBubble(np, colors) }
}

@Composable
private fun Wave(np: NowPlaying, at: SongPosition, colors: PlayerColors, state: PlayerOverlayState, modifier: Modifier) {
    val ctx = LocalContext.current
    val res = LocalResources.current
    var wave by remember { mutableStateOf<FloatArray?>(null) }
    LaunchedEffect(np.path) {
        val file = np.path?.let(::File)
        // The last song's bars stay for the moment it takes to look, so they can move to this song's.
        if (wave != null) wave = file?.let { Waveform.cached(ctx, it) }
        if (wave != null) return@LaunchedEffect
        // Decoding waits until the player is all the way up, to keep the movement smooth. A short pull down doesn't stop it.
        snapshotFlow { state.settled }.first { it }
        wave = file?.let { Waveform.load(ctx, it) }
    }
    WaveformBar(
        wave, position = { at.part }, color = colors.accent, enabled = at.known, valueText = { at.spoken.resolve(res) },
        onScrub = { at.finger = it }, onSeek = { at.finger = it; at.letGo() }, onCancel = { at.finger = null }, modifier = modifier,
    )
}
