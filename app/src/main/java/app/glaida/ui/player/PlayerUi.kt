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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.glaida.data.MediaInfo
import app.glaida.data.MediaQuality
import app.glaida.data.Quality
import app.glaida.player.NowPlaying
import app.glaida.player.PlayerConnection
import app.glaida.ui.common.Dimens
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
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
    val art by produceState(path?.let { MediaInfo.peek(File(it))?.art }, path) {
        value = path?.let { MediaInfo.load(ctx, File(it)).art }
    }
    val shape = RoundedCornerShape(corner)
    Box(
        modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        val a = art ?: fallbackUrl
        if (a != null) AsyncImage(a, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(fallback, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(size / 2))
    }
}

/** Format and quality of the media file at [path], or null while loading and when it can't be read. */
@Composable
internal fun rememberQuality(path: String?): Quality? {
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
internal fun rememberPosition(player: PlayerConnection, np: NowPlaying, smooth: Boolean): MutableLongState {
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

/**
 * The bar above the navigation bar while something is queued. Tapping it or swiping it up opens the full player,
 * and swiping it down stops playing and closes it. [full] is null when the player is a sheet. [insetBottom] when no nav
 * bar is below it.
 */
@Composable
fun MiniPlayer(insetBottom: Boolean, full: PlayerOverlayState?, onOpen: () -> Unit) {
    val player = LocalPlayer.current
    val np by player.state.collectAsState()
    if (np.path == null) return
    val pos = rememberPosition(player, np, smooth = false)
    val quality = rememberQuality(np.path)
    val drag = remember(full) { MiniPlayerDrag(full) }
    // In landscape, the phone's navigation buttons can be at the side.
    val sides = if (insetBottom) WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom else WindowInsetsSides.Horizontal

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        // The drag comes before the layer, so what it measures doesn't move with the bar.
        modifier = Modifier.fillMaxWidth().onSizeChanged { drag.height = it.height.toFloat().coerceAtLeast(1f) }
            .dragsMiniPlayer(drag, onOpen, player::close)
            .graphicsLayer { translationY = drag.down; alpha = 1f - drag.down / drag.height },
    ) {
        Column(Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(sides))) {
            LinearProgressIndicator(
                progress = { if (np.durationMs > 0) (pos.longValue.toFloat() / np.durationMs).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                drawStopIndicator = {},
            )
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = "Open player") { onOpen() }
                    .semantics { customActions = listOf(CustomAccessibilityAction("Close player") { player.close(); true }) }
                    .padding(horizontal = Dimens.Gutter, vertical = Dimens.Inner),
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
                Row {
                    IconButton(player::previous) { Icon(Icons.Rounded.SkipPrevious, "Previous") }
                    IconButton(player::togglePlay) {
                        Icon(if (np.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (np.isPlaying) "Pause" else "Play")
                    }
                    IconButton(player::next, enabled = np.nextPath != null) { Icon(Icons.Rounded.SkipNext, "Next") }
                }
            }
        }
    }
}
