package app.glaida.ui.folders

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.data.db.LinkedPlaylist
import app.glaida.download.TaskState
import app.glaida.download.TaskStatus
import app.glaida.ui.common.LocalApp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** A playlist linked to the open folder: its last result or live progress, Sync, and Unlink in the menu. */
@Composable
fun PlaylistRow(link: LinkedPlaylist) {
    val app = LocalApp.current
    val task by remember(link.id) {
        app.downloads.tasks.map { all -> all.lastOrNull { it.playlistId == link.id } }.distinctUntilChanged()
    }.collectAsState(null)
    var menu by remember { mutableStateOf(false) }
    var unlinking by remember { mutableStateOf(false) }
    val failed = task?.status == TaskStatus.Failed

    ListItem(
        modifier = Modifier.fillMaxWidth(),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        // As wide as the artwork of the files below, so the text lines up.
        leadingContent = {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null, tint = MaterialTheme.colorScheme.primary)
            }
        },
        headlineContent = { Text(link.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                status(link, task), maxLines = if (failed) 3 else 2, overflow = TextOverflow.Ellipsis,
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Row {
                val active = task?.takeIf { it.active }
                if (active != null) IconButton({ app.downloads.cancel(active.id) }) { Icon(Icons.Rounded.Cancel, "Cancel sync") }
                else IconButton({ app.downloads.sync(link) }) { Icon(Icons.Rounded.Sync, "Sync") }
                IconButton({ menu = true }) {
                    Icon(Icons.Rounded.MoreVert, "Playlist options")
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Unlink") }, { menu = false; unlinking = true })
                    }
                }
            }
        },
    )

    if (unlinking) AlertDialog(
        onDismissRequest = { unlinking = false },
        title = { Text("Unlink “${link.title}”?") },
        text = { Text("The songs you downloaded are kept. Glaida only stops syncing this playlist.") },
        // Not this row's scope, which ends as soon as the link is gone and would skip the rest of the cleanup.
        confirmButton = { TextButton({ unlinking = false; app.appScope.launch { app.downloads.unlink(link) } }) { Text("Unlink") } },
        dismissButton = { TextButton({ unlinking = false }) { Text("Cancel") } },
    )
}

private fun status(link: LinkedPlaylist, task: TaskState?): String = when (task?.status) {
    TaskStatus.Queued -> "Waiting…"
    TaskStatus.Running -> if (task.progress > 0f) "${task.progress.toInt()}%  ${task.line}" else task.line
    TaskStatus.Failed -> task.error.orEmpty()
    TaskStatus.Done, TaskStatus.Skipped -> task.line
    TaskStatus.Canceled, null -> link.lastSyncedAt?.let { "Last synced ${ago(it)}" } ?: "Not synced yet"
}

internal fun ago(at: Long, now: Long = System.currentTimeMillis()): String {
    if (now - at < DateUtils.MINUTE_IN_MILLIS) return "just now"
    val text = DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS).toString()
    // From a week on it's a date, such as "Dec 3", which keeps its capital.
    return if (now - at < DateUtils.WEEK_IN_MILLIS) text.replaceFirstChar { it.lowercase() } else text
}

/** Asks for the address of the playlist to link. [onLink] gets the first link in the text. */
@Composable
fun LinkDialog(onDismiss: () -> Unit, onLink: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val url = Regex("https?://\\S+").find(text)?.value
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Link playlist") },
        text = {
            OutlinedTextField(
                text, { text = it }, label = { Text("Playlist link") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton({ url?.let(onLink) }, enabled = url != null) { Text("Next") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
