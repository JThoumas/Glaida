package app.glaida.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.MediaFiles
import app.glaida.data.MediaInfo
import app.glaida.data.MediaQuality
import app.glaida.data.Quality
import app.glaida.player.NowPlaying
import app.glaida.player.PlayerConnection
import app.glaida.ui.common.Dimens
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

val LocalPlayer = staticCompositionLocalOf<PlayerConnection> { error("Player not provided") }

/** Cover art of the media file at [path], or [fallback] while loading and when it has none. */
@Composable
fun Artwork(
    path: String?, size: Dp, modifier: Modifier = Modifier, fallback: ImageVector = Icons.Rounded.MusicNote, corner: Dp = 8.dp,
    /** Shown when the file has no picture of its own. */
    fallbackUrl: String? = null,
) {
    val ctx = LocalContext.current
    val info by produceState(path?.let { MediaInfo.peek(File(it)) }, path, MediaInfo.version(path)) {
        value = path?.let { MediaInfo.load(ctx, File(it)) }
    }
    val shape = RoundedCornerShape(corner)
    Box(
        modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        val a = info?.art ?: fallbackUrl
        // A picture that was deleted and made again has the same name, and wouldn't be loaded a second time.
        if (a != null) key(info?.artMade ?: 0L) { AsyncImage(a, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        else Icon(fallback, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(size / 2))
    }
}

/** What's known about the media file at [path], or null while loading. */
@Composable
internal fun rememberInfo(path: String?): MediaInfo.Info? {
    val ctx = LocalContext.current
    val info by produceState(path?.let { MediaInfo.peek(File(it)) }, path, MediaInfo.version(path)) {
        // On a track change, don't leave the previous file's up while this one loads.
        value = path?.let { MediaInfo.peek(File(it)) }
        value = path?.let { MediaInfo.load(ctx, File(it)) }
    }
    return info
}

/** Like [rememberInfo], but null for a file that's gone, of which only the name would be known. */
@Composable
internal fun rememberFileInfo(path: String?): MediaInfo.Info? {
    val ctx = LocalContext.current
    val info by produceState(path?.let { MediaInfo.peek(File(it)) }, path, MediaInfo.version(path)) {
        val file = path?.let(::File) ?: return@produceState
        value = if (withContext(Dispatchers.IO) { file.exists() }) MediaInfo.load(ctx, file) else null
    }
    return info
}

/** Format and quality of the media file at [path], or null while loading and when it can't be read. */
@Composable
internal fun rememberQuality(path: String?): Quality? = rememberInfo(path)?.quality

/**
 * Position in ms. The player doesn't push position updates, so it's read while playing (on every frame if [smooth],
 * else twice a second) and after every jump, which also covers seeking while paused. Not at all unless [active].
 */
@Composable
internal fun rememberPosition(player: PlayerConnection, np: NowPlaying, smooth: Boolean, active: Boolean): MutableLongState {
    val pos = remember { mutableLongStateOf(player.positionMs) }
    LaunchedEffect(np.path, np.isPlaying, np.jumps, smooth, active) {
        if (!active) return@LaunchedEffect
        pos.longValue = player.positionMs
        while (np.isPlaying) {
            if (smooth) withFrameMillis {} else delay(500)
            pos.longValue = player.positionMs
        }
    }
    return pos
}

/**
 * The bar with the current song, which is the top of the closed player. Tapping it or swiping it up opens the player,
 * swiping it down stops playing and closes it, and swiping it sideways changes the song.
 */
@Composable
internal fun PlayerBar(np: NowPlaying, state: PlayerOverlayState, flight: CoverFlight, onOpen: () -> Unit) {
    val player = LocalPlayer.current
    val pos = rememberPosition(player, np, smooth = false, active = !state.settled)
    val swipe = rememberSongSwipe(np, hidden = { flight.flying })
    val close = stringResource(R.string.close_player)
    Column(
        Modifier.graphicsLayer { alpha = 1f - part(state.progress, 0f, CoverFlight.BAR_GONE); compositingStrategy = CompositingStrategy.ModulateAlpha }
            // In landscape, the phone's navigation buttons can be at the side.
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)),
    ) {
        Row(
            Modifier.fillMaxWidth().swipesSongs(swipe, np).clickable(onClickLabel = stringResource(R.string.open_player)) { onOpen() }
                .semantics { customActions = listOf(CustomAccessibilityAction(close) { player.close(); true }) }
                .padding(end = Dimens.Gutter).padding(vertical = Dimens.Inner),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
        ) {
            SongRow(np, swipe, Modifier.weight(1f)) { path, current -> BarSong(path, np.takeIf { current }, flight) }
            Row {
                IconButton(player::previous) { Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.player_previous)) }
                IconButton(player::togglePlay) {
                    Icon(if (np.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (np.isPlaying) stringResource(R.string.player_pause) else stringResource(R.string.player_play))
                }
                IconButton(player::next, enabled = np.nextPath != null) { Icon(Icons.Rounded.SkipNext, stringResource(R.string.player_next)) }
            }
        }
        LinearProgressIndicator(
            progress = { if (np.durationMs > 0) (pos.longValue.toFloat() / np.durationMs).coerceIn(0f, 1f) else 0f },
            modifier = Modifier.fillMaxWidth().height(BarCover.Line),
            strokeCap = StrokeCap.Butt, gapSize = 0.dp, drawStopIndicator = {},
        )
    }
}

/** The cover and the text of a song in the bar. [np] is null for the songs next to the current one. */
@Composable
private fun BarSong(path: String, np: NowPlaying?, flight: CoverFlight) {
    val info = rememberInfo(path)
    Row(
        Modifier.fillMaxWidth().padding(start = BarCover.Start),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
    ) {
        Artwork(path, BarCover.Size, Modifier.graphicsLayer { alpha = if (np != null && flight.flying) 0f else 1f })
        Column(Modifier.weight(1f)) {
            Text(
                np?.title ?: info?.title ?: MediaFiles.baseName(File(path).name),
                style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            // The quality keeps its full width; a long artist name is what gets shortened.
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                val artist = if (np != null) np.artist else info?.artist
                artist?.let {
                    Text(it, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                info?.quality?.let {
                    Text(MediaQuality.short(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

/** The cover's place in the bar: in the middle of what's above the progress [Line]. */
internal object BarCover {
    val Start = Dimens.Gutter
    val Size = 44.dp
    val Line = 2.dp
}
