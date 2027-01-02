package app.glaida.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.UiText
import app.glaida.data.deleteDownload
import app.glaida.data.string
import app.glaida.download.ItemStatus
import app.glaida.download.LyricsResult
import app.glaida.download.SongLyrics
import app.glaida.download.Target
import app.glaida.download.TaskItem
import app.glaida.download.TaskState
import app.glaida.download.TaskStatus
import app.glaida.ui.theme.success
import app.glaida.ui.player.EditLyricsSheet
import coil.compose.AsyncImage
import java.io.File

/**
 * A download with its progress and, for a playlist, a list of its songs. [onOpen] opens its folder. Then only the lower row
 * shows and hides the list; without it, the whole card does.
 */
@Composable
fun TaskCard(t: TaskState, onOpen: (() -> Unit)? = null) {
    val app = LocalApp.current
    var unfolded by rememberSaveable(t.id) { mutableStateOf(false) }
    var deleting by remember(t.id) { mutableStateOf(false) }
    // The song that gets lyrics from the user, and whether they're looked up first.
    var adding by rememberSaveable(t.id) { mutableStateOf<String?>(null) }
    var find by rememberSaveable(t.id) { mutableStateOf(false) }
    // LRCLIB was asked already, unless that failed.
    fun add(song: String, result: LyricsResult) { find = result == LyricsResult.Failed; adding = song }
    val hasList = t.isPlaylist && t.items.isNotEmpty()
    val label = if (unfolded) stringResource(R.string.hide_list) else stringResource(R.string.show_list)
    val toggle = { unfolded = !unfolded }
    val touch = remember { MutableInteractionSource() }
    ContentCard(
        // The touch effect is only on the arrow: over the whole card, it would grow along with the card.
        if (hasList && onOpen == null) Modifier.clip(MaterialTheme.shapes.extraLarge).clickable(touch, null, onClickLabel = label, onClick = toggle)
        else Modifier,
        onClick = onOpen,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
            AsyncImage(
                t.thumbnail, null,
                Modifier.size(width = 80.dp, height = 48.dp).clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentScale = ContentScale.Crop,
            )
            Column(Modifier.weight(1f)) {
                Text(t.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(if (t.options.isAudio) R.string.audio else if (t.options.type == "video") R.string.video else R.string.command) +
                        " → " + t.options.folders.map { it.name }.joinToString(stringResource(R.string.list_separator)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (t.active) IconButton({ app.downloads.cancel(t.id) }) { Icon(Icons.Rounded.Cancel, stringResource(R.string.cancel)) }
            else Column(horizontalAlignment = Alignment.End) {
                Row {
                    if (t.status == TaskStatus.Failed || t.status == TaskStatus.Canceled) {
                        IconButton({ app.downloads.retry(t.id) }) { Icon(Icons.Rounded.Refresh, stringResource(R.string.retry)) }
                    }
                    IconButton({ app.downloads.dismiss(t.id) }) { Icon(Icons.Rounded.Check, stringResource(R.string.dismiss), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                if (t.deletable.isNotEmpty()) IconButton({ deleting = true }) {
                    Icon(Icons.Rounded.Delete, stringResource(R.string.delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (t.active) LinearProgressIndicator(t)
        Row(
            if (!hasList) Modifier
            else (if (onOpen == null) Modifier else Modifier.clip(MaterialTheme.shapes.small).clickable(onClickLabel = label, onClick = toggle))
                .fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val failed = t.status == TaskStatus.Failed
            when (t.status) {
                TaskStatus.Failed -> StatusIcon(Icons.Rounded.ErrorOutline, null, MaterialTheme.colorScheme.error)
                TaskStatus.Done -> StatusIcon(Icons.Rounded.CheckCircle, null, MaterialTheme.colorScheme.primary)
                else -> Unit
            }
            Text(
                (if (failed) t.error else if (t.status == TaskStatus.Queued) UiText(R.string.download_waiting) else t.said)?.string().orEmpty(),
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f, fill = t.ownLyrics == null),
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                // A playlist has the longest text, and its row is high enough for two lines.
                maxLines = if (t.active) 2 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
            )
            t.ownLyrics?.let { l ->
                val it = l.result ?: return@let
                Text(
                    if (it == LyricsResult.Failed) stringResource(R.string.could_not_get_lyrics) else stringResource(R.string.tag_lyrics),
                    Modifier.padding(start = 6.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                )
                LyricsIcon(it, if (it == LyricsResult.Saved) stringResource(R.string.saved) else if (it == LyricsResult.None) stringResource(R.string.none_found) else null)
                l.without?.let { song -> TextButton({ add(song, it) }) { Text(stringResource(R.string.add_lyrics)) } }
            }
            // As far from the edge as the buttons above it.
            if (hasList) Icon(
                if (unfolded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null,
                Modifier.padding(end = 12.dp).indication(touch, ripple(bounded = false, radius = 20.dp)),
            )
        }
        AnimatedVisibility(unfolded && hasList) { ItemList(t.items, t.lyrics, ::add) }
    }
    adding?.let { EditLyricsSheet(it, find, onDismiss = { adding = null }) }
    // The card goes away once its files are deleted.
    if (deleting && t.deletable.isNotEmpty()) DeleteDialog(t) { deleting = false }
}

@Composable
private fun DeleteDialog(t: TaskState, onDismiss: () -> Unit) {
    val app = LocalApp.current
    // With the names and paths they have now, which can be others than when the download started.
    val folders by remember { app.db.destinations().observeAll() }.collectAsState(null)
    val from = if (t.options.alsoTo.isEmpty()) null else t.deletesFrom(folders?.map(::Target) ?: return)?.string()
    DeleteFilesDialog(t.deletable.map(::File), from, onDismiss) { app.deleteDownload(t.id); onDismiss() }
}

@Composable
private fun LinearProgressIndicator(t: TaskState) {
    if (t.indeterminate) LinearProgressIndicator(Modifier.fillMaxWidth())
    else LinearProgressIndicator(progress = { t.progress / 100f }, modifier = Modifier.fillMaxWidth())
}

/** Its own scrolling area, so a playlist of hundreds stays smooth. Opens at the song being downloaded. Keeps its taps from the card. */
@Composable
private fun ItemList(items: List<TaskItem>, lyrics: Map<String, SongLyrics>, onAdd: (String, LyricsResult) -> Unit) {
    val at = items.indexOfFirst { it.status == ItemStatus.Downloading }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (at - 1).coerceAtLeast(0))
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp).scrollsAlone(state).pointerInput(Unit) { detectTapGestures {} }, state) {
        items(items) { ItemRow(it, lyrics[it.file], onAdd) }
    }
}

@Composable
private fun ItemRow(item: TaskItem, song: SongLyrics?, onAdd: (String, LyricsResult) -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val lyrics = song?.result
    val without = song?.without
    val addLyrics = stringResource(R.string.add_lyrics)
    val downloading = stringResource(R.string.item_downloading)
    Row(
        (if (without == null) Modifier else Modifier.clip(MaterialTheme.shapes.small).clickable(onClickLabel = addLyrics) { onAdd(without, lyrics!!) })
            .fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
    ) {
        when (item.status) {
            ItemStatus.Waiting -> StatusIcon(Icons.Rounded.Schedule, stringResource(R.string.item_waiting), quiet)
            ItemStatus.Downloading -> CircularProgressIndicator(
                Modifier.size(18.dp).semantics { contentDescription = downloading }, strokeWidth = 2.dp,
            )
            ItemStatus.Done -> StatusIcon(Icons.Rounded.CheckCircle, stringResource(R.string.saved), MaterialTheme.colorScheme.primary)
            // The reason below the title says it.
            ItemStatus.There -> StatusIcon(Icons.Rounded.CheckCircle, null, quiet)
            ItemStatus.Skipped -> StatusIcon(Icons.Rounded.SkipNext, stringResource(R.string.item_skipped), quiet)
            ItemStatus.Unavailable -> StatusIcon(Icons.Rounded.CloudOff, stringResource(R.string.item_unavailable), quiet)
            ItemStatus.Failed -> StatusIcon(Icons.Rounded.ErrorOutline, stringResource(R.string.item_failed), MaterialTheme.colorScheme.error)
        }
        Column(Modifier.weight(1f)) {
            Text(
                item.shownTitle.string(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                color = if (item.status == ItemStatus.There || item.status == ItemStatus.Skipped || item.status == ItemStatus.Unavailable) quiet else MaterialTheme.colorScheme.onSurface,
            )
            item.reason?.let {
                Text(
                    it.string(), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                    color = if (item.status == ItemStatus.Failed) MaterialTheme.colorScheme.error else quiet,
                )
            }
            if (without != null) Text(addLyrics, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        lyrics?.let {
            LyricsIcon(it, if (it == LyricsResult.Saved) stringResource(R.string.lyrics_saved) else if (it == LyricsResult.None) stringResource(R.string.no_lyrics_found) else stringResource(R.string.could_not_get_lyrics))
        }
    }
}

@Composable
internal fun LyricsIcon(result: LyricsResult, description: String?) =
    if (result == LyricsResult.Saved) StatusIcon(Icons.Rounded.Check, description, MaterialTheme.colorScheme.success)
    else StatusIcon(Icons.Rounded.Close, description, MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun StatusIcon(icon: ImageVector, description: String?, tint: Color) = Icon(icon, description, Modifier.size(18.dp), tint)
