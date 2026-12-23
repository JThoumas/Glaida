package app.glaida.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.download.ItemStatus
import app.glaida.download.TaskItem
import app.glaida.download.TaskState
import app.glaida.download.TaskStatus
import coil.compose.AsyncImage

/** A download with its progress and, for a playlist, its songs behind the arrow. [onOpen] opens its folder. */
@Composable
fun TaskCard(t: TaskState, onOpen: (() -> Unit)? = null) {
    val app = LocalApp.current
    var unfolded by rememberSaveable(t.id) { mutableStateOf(false) }
    ContentCard(onClick = onOpen) {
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
                    "${if (t.options.isAudio) "Audio" else if (t.options.type == "video") "Video" else "Command"} → ${t.options.destinationName}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (t.active) IconButton({ app.downloads.cancel(t.id) }) { Icon(Icons.Rounded.Cancel, "Cancel") }
            else Row {
                if (t.status == TaskStatus.Failed || t.status == TaskStatus.Canceled) {
                    IconButton({ app.downloads.retry(t.id) }) { Icon(Icons.Rounded.Refresh, "Retry") }
                }
                IconButton({ app.downloads.dismiss(t.id) }) { Icon(Icons.Rounded.Close, "Dismiss") }
            }
        }
        if (t.active) LinearProgressIndicator(t)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val failed = t.status == TaskStatus.Failed
            when (t.status) {
                TaskStatus.Failed -> StatusIcon(Icons.Rounded.ErrorOutline, null, MaterialTheme.colorScheme.error)
                TaskStatus.Done -> StatusIcon(Icons.Rounded.CheckCircle, null, MaterialTheme.colorScheme.primary)
                TaskStatus.Skipped -> StatusIcon(Icons.Rounded.SkipNext, null, MaterialTheme.colorScheme.tertiary)
                else -> Unit
            }
            Text(
                if (failed) t.error.orEmpty() else if (t.status == TaskStatus.Queued) "Waiting…" else t.line,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (t.active) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
            )
            if (t.isPlaylist && t.items.isNotEmpty()) IconButton({ unfolded = !unfolded }) {
                if (unfolded) Icon(Icons.Rounded.ExpandLess, "Hide the list") else Icon(Icons.Rounded.ExpandMore, "Show the list")
            }
        }
        AnimatedVisibility(unfolded && t.items.isNotEmpty()) { ItemList(t.items) }
    }
}

@Composable
private fun LinearProgressIndicator(t: TaskState) {
    if (t.indeterminate) LinearProgressIndicator(Modifier.fillMaxWidth())
    else LinearProgressIndicator(progress = { t.progress / 100f }, modifier = Modifier.fillMaxWidth())
}

/** Its own scrolling area, so a playlist of hundreds stays smooth. Opens at the song being downloaded. */
@Composable
private fun ItemList(items: List<TaskItem>) {
    val at = items.indexOfFirst { it.status == ItemStatus.Downloading }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (at - 1).coerceAtLeast(0))
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp), state) {
        items(items) { ItemRow(it) }
    }
}

@Composable
private fun ItemRow(item: TaskItem) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
    ) {
        when (item.status) {
            ItemStatus.Waiting -> StatusIcon(Icons.Rounded.Schedule, "Waiting", quiet)
            ItemStatus.Downloading -> CircularProgressIndicator(
                Modifier.size(18.dp).semantics { contentDescription = "Downloading" }, strokeWidth = 2.dp,
            )
            ItemStatus.Done -> StatusIcon(Icons.Rounded.CheckCircle, "Saved", MaterialTheme.colorScheme.primary)
            ItemStatus.Skipped -> StatusIcon(Icons.Rounded.SkipNext, "Skipped", quiet)
            ItemStatus.Unavailable -> StatusIcon(Icons.Rounded.CloudOff, "Unavailable", quiet)
            ItemStatus.Failed -> StatusIcon(Icons.Rounded.ErrorOutline, "Failed", MaterialTheme.colorScheme.error)
        }
        Column(Modifier.weight(1f)) {
            Text(
                item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                color = if (item.status == ItemStatus.Skipped || item.status == ItemStatus.Unavailable) quiet else MaterialTheme.colorScheme.onSurface,
            )
            item.reason?.let {
                Text(
                    it, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                    color = if (item.status == ItemStatus.Failed) MaterialTheme.colorScheme.error else quiet,
                )
            }
        }
    }
}

@Composable
private fun StatusIcon(icon: ImageVector, description: String?, tint: Color) = Icon(icon, description, Modifier.size(18.dp), tint)
