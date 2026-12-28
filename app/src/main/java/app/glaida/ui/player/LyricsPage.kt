package app.glaida.ui.player

import android.content.res.Configuration
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.data.Cover
import app.glaida.data.Lyrics
import app.glaida.data.MediaInfo
import app.glaida.data.TagWriter
import app.glaida.player.NowPlaying
import app.glaida.ui.common.Dimens
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

private class Loaded(val lyrics: Lyrics?)

/**
 * The lyrics of the song at [path], on a page that slides up over the open player. Its text scrolls on its own, and
 * every other swipe on it moves the page.
 */
@Composable
internal fun LyricsPage(
    np: NowPlaying, path: String, cover: Cover?, colors: PlayerColors, gradient: Boolean, state: PlayerOverlayState, sheet: Boolean,
    onMenu: () -> Unit, onAdd: () -> Unit, onClose: () -> Unit,
) {
    // Null while loading. Read again each time the page opens, because a file next to the song can be new.
    var loaded by remember(path) { mutableStateOf<Loaded?>(null) }
    LaunchedEffect(path, MediaInfo.version(path), state.visible) { loaded = if (state.visible) Loaded(Lyrics.load(File(path))) else null }

    Box(Modifier.fillMaxSize().background(colors.background).semantics { paneTitle = "Lyrics"; dismiss { onClose(); true } }) {
        if (gradient) {
            Backdrop(cover, colors)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
        }
        val text = @Composable { modifier: Modifier ->
            Box(modifier, contentAlignment = Alignment.Center) {
                loaded?.lyrics.let { l ->
                    if (l == null) { if (loaded != null) NoLyrics(np, path, colors, state, onAdd) }
                    else if (l.timed) TimedLines(np, l, colors, state)
                    else PlainLines(l, state)
                }
            }
        }
        val menu = @Composable { IconButton(onMenu) { Icon(Icons.Rounded.MoreVert, "Song menu") } }
        val edge = Dimens.Gutter + Dimens.Inner
        val inner = Modifier.fillMaxSize().windowInsetsPadding(playerInsets(sheet))
        if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) Row(inner) {
            Column(Modifier.weight(0.8f).fillMaxHeight().padding(start = edge).padding(vertical = Dimens.Inner)) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    Artwork(path, minOf(maxWidth, maxHeight, 200.dp), corner = 16.dp)
                }
                Row(Modifier.padding(top = Dimens.Inner), verticalAlignment = Alignment.CenterVertically) { SongName(np, colors, Modifier.weight(1f)); menu() }
                Controls(np, colors, state)
            }
            text(Modifier.weight(1.2f).fillMaxHeight())
        } else Column(inner) {
            Row(
                Modifier.fillMaxWidth().padding(start = edge, end = 4.dp).padding(vertical = Dimens.Gap),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
            ) { Artwork(path, 56.dp); SongName(np, colors, Modifier.weight(1f)); menu() }
            text(Modifier.weight(1f).fillMaxWidth())
            Controls(np, colors, state, Modifier.padding(horizontal = Dimens.Gutter).padding(top = Dimens.Inner, bottom = Dimens.Gutter))
        }
    }
}

@Composable
private fun SongName(np: NowPlaying, colors: PlayerColors, modifier: Modifier) = Column(modifier) {
    Text(np.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    np.artist?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.dim, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun Controls(np: NowPlaying, colors: PlayerColors, state: PlayerOverlayState, modifier: Modifier = Modifier) {
    val player = LocalPlayer.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(player::previous) { Icon(Icons.Rounded.SkipPrevious, "Previous") }
        IconButton(player::togglePlay) {
            Icon(if (np.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (np.isPlaying) "Pause" else "Play")
        }
        IconButton(player::next, enabled = np.nextPath != null) { Icon(Icons.Rounded.SkipNext, "Next") }
        Box(Modifier.weight(1f).padding(start = Dimens.Inner)) { SeekSlider(np, colors, state) }
    }
}

/** Lets a list fade out at its top and bottom. */
private fun Modifier.softEdges() = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
    drawContent()
    val edge = (32.dp.toPx() / size.height).coerceAtMost(0.5f)
    drawRect(Brush.verticalGradient(0f to Color.Transparent, edge to Color.Black, 1f - edge to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}

/** Follows the song, except for a moment after a finger scrolled it. Tapping a line jumps to it. */
@Composable
private fun TimedLines(np: NowPlaying, lyrics: Lyrics, colors: PlayerColors, state: PlayerOverlayState) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val player = LocalPlayer.current
    val pos = rememberPosition(player, np, smooth = true, active = state.visible)
    val current by remember(lyrics) { derivedStateOf { lyrics.lineAt(pos.longValue) } }
    val list = rememberLazyListState(remember { lyrics.lineAt(player.positionMs).coerceAtLeast(0) })
    val dragged by list.interactionSource.collectIsDraggedAsState()
    var byHand by remember { mutableStateOf(false) }
    LaunchedEffect(dragged) {
        if (dragged) byHand = true
        else if (byHand) {
            snapshotFlow { list.isScrollInProgress }.first { !it }
            delay(3000)
            byHand = false
        }
    }
    LaunchedEffect(current, byHand, lyrics) { if (!byHand) list.animateScrollToItem(current.coerceAtLeast(0)) }

    // The list's own start is where the current line goes, so also the first and the last one can get there.
    LazyColumn(
        Modifier.fillMaxSize().scrollsPlayer(state).softEdges(), list,
        contentPadding = PaddingValues(top = maxHeight * 0.35f, bottom = maxHeight * 0.6f),
    ) {
        itemsIndexed(lyrics.lines) { i, line ->
            if (line.text.isEmpty()) { Spacer(Modifier.height(Dimens.Gutter)); return@itemsIndexed }
            // Lines that start together are the same one in several languages.
            val now = current >= 0 && line.timeMs == lyrics.lines[current].timeMs
            val color by animateColorAsState(if (now) colors.content else colors.content.copy(alpha = 0.5f), label = "line")
            Text(
                line.text,
                Modifier.fillMaxWidth().clickable(onClickLabel = "Play from here") {
                    player.seekTo(line.timeMs)
                    pos.longValue = line.timeMs // Without this the last line is the current one for another frame.
                    byHand = false
                }.semantics { selected = now }.heightIn(min = 48.dp).padding(horizontal = Dimens.Gutter + Dimens.Inner, vertical = Dimens.Inner),
                color = color, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun PlainLines(lyrics: Lyrics, state: PlayerOverlayState) = LazyColumn(
    Modifier.fillMaxSize().scrollsPlayer(state).softEdges(),
    contentPadding = PaddingValues(horizontal = Dimens.Gutter + Dimens.Inner, vertical = 32.dp),
) {
    itemsIndexed(lyrics.lines) { _, line ->
        if (line.text.isBlank()) Spacer(Modifier.height(Dimens.Gutter * 1.5f))
        else Text(line.text, Modifier.fillMaxWidth().padding(vertical = 4.dp), style = MaterialTheme.typography.titleLarge)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoLyrics(np: NowPlaying, path: String, colors: PlayerColors, state: PlayerOverlayState, onAdd: () -> Unit) {
    val uris = LocalUriHandler.current
    Column(
        Modifier.scrollsPlayer(state).verticalScroll(rememberScrollState()).fillMaxWidth().padding(horizontal = Dimens.Gutter * 2, vertical = Dimens.Gutter),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Dimens.Gap),
    ) {
        Text("No lyrics found", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.Inner, Alignment.CenterHorizontally)) {
            val button = ButtonDefaults.textButtonColors(contentColor = colors.accent)
            if (remember(path) { TagWriter.canEdit(File(path).name) }) TextButton(onAdd, colors = button) { Text("Add lyrics") }
            TextButton({ runCatching { uris.openUri(lyricsSearch(np.title, np.artist)) } }, colors = button) { Text("Search the web") }
        }
        Text(
            "A .lrc file with the song's name in the same folder works too.",
            style = MaterialTheme.typography.bodyMedium, color = colors.dim, textAlign = TextAlign.Center,
        )
    }
}

/** Opened in the phone's browser. Glaida itself never looks up lyrics. */
private fun lyricsSearch(title: String, artist: String?): String =
    "https://www.google.com/search?q=" + Uri.encode(listOfNotNull(title, artist, "lyrics").joinToString(" "))
