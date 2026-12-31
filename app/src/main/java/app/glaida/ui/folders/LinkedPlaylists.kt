package app.glaida.ui.folders

import android.text.format.DateUtils
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import app.glaida.R
import app.glaida.data.P
import app.glaida.data.UiText
import app.glaida.data.db.LinkedPlaylist
import app.glaida.data.string
import app.glaida.download.DownloadOptions
import app.glaida.download.TaskState
import app.glaida.download.TaskStatus
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LinkKeyboard
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.LocalSettingsState
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * The playlists linked to a folder: their last result or live progress, what a sync downloads, Sync, Unlink, and their
 * deleted songs. Two or more can be dragged into the order that the folder's "Original" sort shows their songs in.
 * [onLink] adds one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkedPlaylistsSheet(links: List<LinkedPlaylist>, tasks: List<TaskState>, onLink: () -> Unit, onDismiss: () -> Unit) {
    val app = LocalApp.current
    // The ids as on the screen, which is ahead of the saved order while a playlist is dragged. Only the ids, because a sync
    // can change the links meanwhile.
    var order by remember { mutableStateOf(links.map { it.id }) }
    val shown = links.inOrder(order)
    val rows = rememberLazyListState()
    /** Puts the playlist [id] in the place of the one [at]. */
    fun move(id: Long, at: Long) {
        val ids = links.inOrder(order).map { it.id }
        val to = ids.indexOf(at)
        if (id in ids && to >= 0) order = ids.filter { it != id }.toMutableList().apply { add(to, id) }
    }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    val drag = rememberReorderableLazyListState(rows) { from, to -> move(from.key as Long, to.key as Long) }
    // Not this sheet's scope, which ends when it's closed.
    fun saveOrder() {
        val folder = links.firstOrNull()?.destinationId ?: return
        val ids = links.inOrder(order).map { it.id }
        app.appScope.launch { app.db.playlists().reorder(folder, ids) }
    }
    // A drag handle keeps the function it got first, and that one would save the order from before the last drag.
    val saveDragged by rememberUpdatedState { saveOrder() }

    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = Dimens.Gutter, vertical = Dimens.Inner)) {
            Text("Linked playlists", style = MaterialTheme.typography.titleLarge)
            if (shown.size > 1) Text(
                "Drag to change the order of their songs",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Only as high as its rows, and never so high that the button below leaves the screen.
        LazyColumn(Modifier.weight(1f, fill = false), rows) {
            itemsIndexed(shown, key = { _, link -> link.id }) { i, link ->
                ReorderableItem(drag, key = link.id) { dragging ->
                    PlaylistRow(
                        link, tasks.syncOf(link), lifted = dragging, onOptions = { editing = link.id },
                        handle = if (shown.size > 1) Modifier.draggableHandle(onDragStopped = { saveDragged() }) else null,
                        actions = listOfNotNull(
                            if (i > 0) CustomAccessibilityAction("Move up") { move(link.id, shown[i - 1].id); saveOrder(); true } else null,
                            if (i < shown.lastIndex) CustomAccessibilityAction("Move down") { move(link.id, shown[i + 1].id); saveOrder(); true } else null,
                        ),
                    )
                }
            }
        }
        FilledTonalButton(onLink, Modifier.padding(Dimens.Gutter).fillMaxWidth().height(Dimens.ActionHeight)) {
            Icon(Icons.Rounded.Add, null)
            Spacer(Modifier.width(Dimens.Inner))
            Text("Link playlist")
        }
    }

    links.find { it.id == editing }?.let { link ->
        DownloadOptions.fromJson(link.options)?.let { SyncOptionsSheet(link, it, onDismiss = { editing = null }) }
    }
}

/** In the order of [ids]. One that was linked since is last. */
internal fun List<LinkedPlaylist>.inOrder(ids: List<Long>): List<LinkedPlaylist> = sortedBy { p -> ids.indexOf(p.id).let { if (it < 0) ids.size else it } }

/** With a [handle] it can be dragged by that. It's [lifted] while it is, and TalkBack also offers the [actions]. */
@Composable
private fun PlaylistRow(
    link: LinkedPlaylist, task: TaskState?, lifted: Boolean, onOptions: () -> Unit, handle: Modifier?, actions: List<CustomAccessibilityAction>,
) {
    val app = LocalApp.current
    // Null if they can't be read. A sync then says so.
    val options = remember(link.options) { DownloadOptions.fromJson(link.options) }
    val st = LocalSettingsState.current
    val customFormat = st[P.customFormat] && st[P.customFormatValue].isNotBlank()
    var menu by remember { mutableStateOf(false) }
    var unlinking by remember { mutableStateOf(false) }
    val failed = task?.status == TaskStatus.Failed

    ListItem(
        modifier = Modifier.fillMaxWidth()
            .then(if (options != null) Modifier.clickable(onClickLabel = "Sync options", onClick = onOptions) else Modifier)
            .semantics { customActions = actions },
        colors = ListItemDefaults.colors(containerColor = if (lifted) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent),
        // A button, because it keeps the press to itself. TalkBack has the actions instead.
        leadingContent = handle?.let { { IconButton({}, it.clearAndSetSemantics {}) { Icon(Icons.Rounded.DragHandle, null) } } },
        headlineContent = { Text(link.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                Text(
                    syncStatus(link, task).string(), maxLines = if (failed) 3 else 2, overflow = TextOverflow.Ellipsis,
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (options != null) Text(syncSummary(options, customFormat))
                DownloadAgain(link, enabled = task?.active != true)
            }
        },
        trailingContent = {
            Row {
                val active = task?.takeIf { it.active }
                if (active != null) IconButton({ app.downloads.cancel(active.id) }) { Icon(Icons.Rounded.Cancel, "Cancel sync") }
                else IconButton({ app.downloads.sync(link) }) { Icon(Icons.Rounded.Sync, "Sync") }
                IconButton({ menu = true }) {
                    Icon(Icons.Rounded.MoreVert, "Options")
                    DropdownMenu(menu, { menu = false }) {
                        if (options != null) DropdownMenuItem({ Text("Sync options") }, { menu = false; onOptions() })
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

/** Syncs all of [links]. It spins until they're done. */
@Composable
fun SyncButton(links: List<LinkedPlaylist>, tasks: List<TaskState>) {
    val app = LocalApp.current
    val syncing = links.any { tasks.syncOf(it)?.active == true }
    // One that's already syncing isn't started again.
    IconButton({ links.forEach { app.downloads.sync(it) } }) {
        if (syncing) {
            val turn by rememberInfiniteTransition(label = "sync").animateFloat(
                0f, -360f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "turn",
            )
            Icon(Icons.Rounded.Sync, "Syncing", Modifier.graphicsLayer { rotationZ = turn })
        } else Icon(Icons.Rounded.Sync, "Sync")
    }
}

private fun List<TaskState>.syncOf(link: LinkedPlaylist) = lastOrNull { it.playlistId == link.id }

internal fun syncStatus(link: LinkedPlaylist, task: TaskState?, now: Long = System.currentTimeMillis()): UiText {
    val last = link.lastSyncedAt?.let { ago(it, now) }
    return when (task?.status) {
        TaskStatus.Queued -> UiText(R.string.download_waiting)
        TaskStatus.Running -> task.line
        TaskStatus.Failed -> task.error
        TaskStatus.Done, TaskStatus.Skipped -> UiText.joined(task.said, last?.let { UiText(R.string.synced_ago, it) })
        TaskStatus.Canceled, null -> last?.let { UiText(R.string.last_synced_ago, it) } ?: UiText(R.string.not_synced_yet)
    } ?: UiText.Plain("")
}

/** One line about all the playlists of a folder. The time is that of the one that waited longest. */
internal fun folderSyncStatus(links: List<LinkedPlaylist>, tasks: List<TaskState>, now: Long = System.currentTimeMillis()): String {
    val syncs = links.associateWith { tasks.syncOf(it) }
    val failed = links.filter { syncs[it]?.status == TaskStatus.Failed }
    val state = when {
        syncs.values.any { it?.active == true } -> "Syncing…"
        failed.size > 1 -> "${failed.size} couldn't be synced"
        failed.size == 1 -> if (links.size == 1) "Couldn't be synced" else "“${failed[0].title}” couldn't be synced"
        links.any { it.lastSyncedAt == null } -> if (links.all { it.lastSyncedAt == null }) "Not synced yet" else "Not all synced yet"
        else -> "Last synced ${ago(links.minOf { it.lastSyncedAt!! }, now)}"
    }
    return if (links.size == 1) state else "${links.size} playlists · ${state.replaceFirstChar { it.lowercase() }}"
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
                text, { text = it }, label = { Text("Playlist link") }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = LinkKeyboard,
            )
        },
        confirmButton = { TextButton({ url?.let(onLink) }, enabled = url != null) { Text("Next") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
