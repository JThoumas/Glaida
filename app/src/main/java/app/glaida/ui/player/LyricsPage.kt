package app.glaida.ui.player

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.material.icons.rounded.Equalizer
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
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.glaida.R
import app.glaida.data.Lyrics
import app.glaida.data.MediaInfo
import app.glaida.data.savingLyrics
import app.glaida.player.NowPlaying
import app.glaida.ui.common.Dimens
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** Whether it was read [whileSaving] others, which come next. */
private class Loaded(val lyrics: Lyrics?, val whileSaving: Boolean)

/**
 * The lyrics of the song at [path], on a page that the open player turns into: its cover, title and artist move to the top,
 * the rest fades, and the background is still the player's. The text scrolls on its own, a sideways swipe on it changes the
 * song, and every other swipe on the page goes back to the player.
 */
@Composable
internal fun LyricsPage(
    np: NowPlaying, path: String, colors: PlayerColors, state: PlayerOverlayState, flight: CoverFlight, sheet: Boolean,
    onEqualizer: () -> Unit, onMenu: () -> Unit, onAdd: (find: Boolean) -> Unit, onClose: () -> Unit,
) {
    val swipe = rememberSongSwipe(np, hidden = { flight.flying })
    val comes = Modifier.graphicsLayer {
        translationY = (1f - state.progress) * 24.dp.toPx()
        alpha = part(state.progress, 0.65f, 1f) // The title has almost arrived by then.
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }

    val title = stringResource(R.string.tag_lyrics)
    Box(Modifier.fillMaxSize().windowInsetsPadding(playerInsets(sheet)).semantics { paneTitle = title; dismiss { onClose(); true } }) {
        val text = @Composable { modifier: Modifier ->
            SongRow(np, swipe, modifier.then(comes).swipesSongs(swipe, np)) { song, current -> SongLyrics(np, song, current, swipe, colors, state, onAdd) }
        }
        val picture = @Composable { size: Dp, corner: Dp ->
            SideEffect { flight.pageCorner = corner }
            Artwork(path, size, Modifier.onPlaced(flight::pageIsAt).graphicsLayer { alpha = if (flight.flying) 0f else 1f }, corner = corner)
        }
        val name = @Composable { modifier: Modifier -> SongName(np, colors, modifier.fliesToLyrics(flight, MaterialTheme.typography.titleMedium.fontSize, onPage = true)) }
        val edge = Dimens.Gutter + Dimens.Inner
        // In the same places as in the player.
        val sound = @Composable { IconButton(onEqualizer) { Icon(Icons.Rounded.Equalizer, stringResource(R.string.page_equalizer)) } }
        val more = @Composable { IconButton(onMenu) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.song_menu)) } }
        if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            Row(Modifier.fillMaxSize().padding(end = BUTTON + 8.dp)) {
                Column(Modifier.weight(0.8f).fillMaxHeight().padding(start = edge).padding(vertical = Dimens.Inner)) {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                        picture(minOf(maxWidth, maxHeight, 200.dp), 16.dp)
                    }
                    name(Modifier.fillMaxWidth().padding(vertical = Dimens.Inner))
                    Controls(np, colors, state, comes)
                }
                text(Modifier.weight(1.2f).fillMaxHeight())
            }
            Column(Modifier.align(Alignment.TopEnd).padding(4.dp)) { more(); sound() }
        } else {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = edge, end = BUTTON * 2 + 8.dp).padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
                ) { picture(48.dp, 8.dp); name(Modifier.weight(1f)) }
                text(Modifier.weight(1f).fillMaxWidth())
                Controls(np, colors, state, comes.padding(horizontal = Dimens.Gutter).padding(top = Dimens.Inner, bottom = Dimens.Gutter))
            }
            Row(Modifier.align(Alignment.TopEnd).padding(4.dp)) { sound(); more() }
        }
    }
}

/** The width of a button. */
private val BUTTON = 48.dp

/**
 * What the page shows for the song at [path]: the [current] one, or a neighbor that a swipe brings in. A neighbor is at the
 * start of its lyrics, and keeps what it has loaded when it becomes the current song.
 */
@Composable
private fun SongLyrics(np: NowPlaying, path: String, current: Boolean, swipe: SongSwipe, colors: PlayerColors, state: PlayerOverlayState, onAdd: (find: Boolean) -> Unit) {
    // Null while loading. Read again each time the page opens, because a file next to the song can be new.
    var loaded by remember { mutableStateOf<Loaded?>(null) }
    val saving = savingLyrics(path)
    val wanted = if (current) state.visible else state.settled
    LaunchedEffect(MediaInfo.version(path), wanted, saving) { loaded = if (wanted) Loaded(Lyrics.load(File(path)), saving) else null }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val now = loaded ?: return@Box
        val l = now.lyrics
        if (l == null) NoLyrics(np, current, saving || now.whileSaving, colors, state, onAdd)
        else if (l.timed) TimedLines(np, l, current, swipe, colors, state)
        else PlainLines(l, current, swipe, state)
    }
}

@Composable
private fun SongName(np: NowPlaying, colors: PlayerColors, modifier: Modifier) = Column(modifier) {
    Text(np.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    np.artist?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.dim, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun Controls(np: NowPlaying, colors: PlayerColors, state: PlayerOverlayState, modifier: Modifier = Modifier) {
    val player = LocalPlayer.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(player::previous) { Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.player_previous)) }
        IconButton(player::togglePlay) {
            Icon(if (np.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (np.isPlaying) stringResource(R.string.player_pause) else stringResource(R.string.player_play))
        }
        IconButton(player::next, enabled = np.nextPath != null) { Icon(Icons.Rounded.SkipNext, stringResource(R.string.player_next)) }
        Box(Modifier.weight(1f).padding(start = Dimens.Inner)) { SeekSlider(np, colors, state) }
    }
}

/** Lets a list fade out at its top and bottom. */
private fun Modifier.softEdges() = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
    drawContent()
    val edge = (32.dp.toPx() / size.height).coerceAtMost(0.5f)
    drawRect(Brush.verticalGradient(0f to Color.Transparent, edge to Color.Black, 1f - edge to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}

/** Follows the [playing] song, except for a moment after a finger scrolled it. Tapping a line jumps to it. */
@Composable
private fun TimedLines(np: NowPlaying, lyrics: Lyrics, playing: Boolean, swipe: SongSwipe, colors: PlayerColors, state: PlayerOverlayState) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val player = LocalPlayer.current
    val pos = rememberPosition(player, np, smooth = true, active = playing && state.visible)
    // The position still belongs to the song before it when a neighbor becomes the current one.
    if (!playing) SideEffect { pos.longValue = 0L }
    val current by remember(lyrics, playing) { derivedStateOf { if (playing) lyrics.lineAt(pos.longValue) else -1 } }
    val list = rememberLazyListState(remember { if (playing) lyrics.lineAt(player.positionMs).coerceAtLeast(0) else 0 })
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
    LaunchedEffect(current, byHand, lyrics, playing) {
        if (!playing) {
            byHand = false
            swipe.rest() // It may still be sliding out.
            list.scrollToItem(0)
        }
        else if (!byHand) list.animateScrollToItem(current.coerceAtLeast(0))
    }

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
                Modifier.fillMaxWidth().clickable(playing, onClickLabel = stringResource(R.string.play_from_here)) {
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
private fun PlainLines(lyrics: Lyrics, playing: Boolean, swipe: SongSwipe, state: PlayerOverlayState) {
    val list = rememberLazyListState()
    LaunchedEffect(playing) { if (!playing) { swipe.rest(); list.scrollToItem(0) } }
    LazyColumn(
        Modifier.fillMaxSize().scrollsPlayer(state).softEdges(), list,
        contentPadding = PaddingValues(horizontal = Dimens.Gutter + Dimens.Inner, vertical = 32.dp),
    ) {
        itemsIndexed(lyrics.lines) { _, line ->
            if (line.text.isBlank()) Spacer(Modifier.height(Dimens.Gutter * 1.5f))
            else Text(line.text, Modifier.fillMaxWidth().padding(vertical = 4.dp), style = MaterialTheme.typography.titleLarge)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoLyrics(np: NowPlaying, playing: Boolean, saving: Boolean, colors: PlayerColors, state: PlayerOverlayState, onAdd: (find: Boolean) -> Unit) {
    val ctx = LocalContext.current
    Column(
        Modifier.scrollsPlayer(state).verticalScroll(rememberScrollState()).fillMaxWidth().padding(horizontal = Dimens.Gutter * 2, vertical = Dimens.Gutter),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Dimens.Gap),
    ) {
        Text(if (saving) stringResource(R.string.progress_saving) else stringResource(R.string.no_lyrics_found), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        if (saving) return@Column
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.Inner, Alignment.CenterHorizontally)) {
            val button = ButtonDefaults.textButtonColors(contentColor = colors.accent)
            // All are about the current song, so they do nothing while a neighbor slides in.
            TextButton({ if (playing) onAdd(true) }, colors = button) { Text(stringResource(R.string.find_lyrics)) }
            TextButton({ if (playing) onAdd(false) }, colors = button) { Text(stringResource(R.string.add_lyrics)) }
            TextButton({ if (playing) openLyricsApp(ctx, np.title, np.artist) }, colors = button) { Text(stringResource(R.string.open_lyrics_app)) }
        }
    }
}

/** Searches for the lyrics in the browser that the user picks. */
private fun openLyricsApp(ctx: Context, title: String, artist: String?) {
    val search = "https://www.google.com/search?q=" + Uri.encode(listOfNotNull(title, artist, "lyrics").joinToString(" "))
    val view = Intent(Intent.ACTION_VIEW, search.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    // By itself, Android only lists the default browser, if there is one.
    val apps = ctx.packageManager.queryIntentActivities(view, PackageManager.MATCH_ALL).map { Intent(view).setClassName(it.activityInfo.packageName, it.activityInfo.name) }
    runCatching { ctx.startActivity(Intent.createChooser(view, null).putExtra(Intent.EXTRA_ALTERNATE_INTENTS, apps.toTypedArray())) }
}
