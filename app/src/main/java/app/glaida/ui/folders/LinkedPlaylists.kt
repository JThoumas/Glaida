package app.glaida.ui.folders

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import app.glaida.R
import app.glaida.data.MediaDelete
import app.glaida.data.P
import app.glaida.data.UiText
import app.glaida.data.db.LinkedPlaylist
import app.glaida.data.deletePlaylist
import app.glaida.data.string
import app.glaida.download.DownloadOptions
import app.glaida.download.PlaylistFiles
import app.glaida.download.TaskState
import app.glaida.download.TaskStatus
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.GlaidaSheet
import app.glaida.ui.common.LinkKeyboard
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.keepDrag
import app.glaida.ui.common.keptIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * The playlists linked to a folder: their last result or live progress, what a sync downloads, Sync, Unlink, Delete, and
 * their deleted songs. Two or more can be dragged into the order that the folder's "Original" sort shows their songs in.
 * [onLink] adds one, and [onSponsorBlock] opens the settings for what a sync cuts out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkedPlaylistsSheet(links: List<LinkedPlaylist>, tasks: List<TaskState>, onLink: () -> Unit, onSponsorBlock: () -> Unit, onDismiss: () -> Unit) {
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
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)
    val drag = rememberReorderableLazyListState(rows) { from, to -> move(from.key as Long, to.key as Long) }
    // Not this sheet's scope, which ends when it's closed.
    fun saveOrder() {
        val folder = links.firstOrNull()?.destinationId ?: return
        val ids = links.inOrder(order).map { it.id }
        app.appScope.launch { app.db.playlists().reorder(folder, ids) }
    }
    // A drag handle keeps the function it got first, and that one would save the order from before the last drag.
    val saveDragged by rememberUpdatedState { saveOrder() }

    GlaidaSheet(onDismiss) {
        Column(Modifier.padding(horizontal = Dimens.Gutter, vertical = Dimens.Inner)) {
            Text(stringResource(R.string.linked_playlists), style = MaterialTheme.typography.titleLarge)
            if (shown.size > 1) Text(
                stringResource(R.string.playlists_drag),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Only as high as its rows, and never so high that the button below leaves the screen.
        var list by remember { mutableStateOf<LayoutCoordinates?>(null) }
        LazyColumn(Modifier.weight(1f, fill = false).onPlaced { list = it }, rows) {
            itemsIndexed(shown, key = { _, link -> link.id }) { i, link ->
                ReorderableItem(drag, key = link.id) { dragging ->
                    PlaylistRow(
                        link, tasks.syncOf(link), lifted = dragging, Modifier.keptIn({ list }, dragging), onOptions = { editing = link.id },
                        handle = if (shown.size > 1) Modifier.keepDrag().draggableHandle(onDragStopped = { saveDragged() }) else null,
                        actions = listOfNotNull(
                            if (i > 0) CustomAccessibilityAction(moveUp) { move(link.id, shown[i - 1].id); saveOrder(); true } else null,
                            if (i < shown.lastIndex) CustomAccessibilityAction(moveDown) { move(link.id, shown[i + 1].id); saveOrder(); true } else null,
                        ),
                    )
                }
            }
        }
        FilledTonalButton(onLink, Modifier.padding(Dimens.Gutter).fillMaxWidth().height(Dimens.ActionHeight)) {
            Icon(Icons.Rounded.Add, null)
            Spacer(Modifier.width(Dimens.Inner))
            Text(stringResource(R.string.link_playlist))
        }
    }

    links.find { it.id == editing }?.let { link ->
        DownloadOptions.fromJson(link.options)?.let { SyncOptionsSheet(link, it, onSponsorBlock, onDismiss = { editing = null }) }
    }
}

/** In the order of [ids]. One that was linked since is last. */
internal fun List<LinkedPlaylist>.inOrder(ids: List<Long>): List<LinkedPlaylist> = sortedBy { p -> ids.indexOf(p.id).let { if (it < 0) ids.size else it } }

/** With a [handle] it can be dragged by that. It's [lifted] while it is, and TalkBack also offers the [actions]. */
@Composable
private fun PlaylistRow(
    link: LinkedPlaylist, task: TaskState?, lifted: Boolean, modifier: Modifier, onOptions: () -> Unit, handle: Modifier?,
    actions: List<CustomAccessibilityAction>,
) {
    val app = LocalApp.current
    // Null if they can't be read. A sync then says so.
    val options = remember(link.options) { DownloadOptions.fromJson(link.options) }
    val st = LocalSettingsState.current
    val customFormat = st[P.customFormat] && st[P.customFormatValue].isNotBlank()
    var menu by remember { mutableStateOf(false) }
    var unlinking by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val failed = task?.status == TaskStatus.Failed

    ListItem(
        modifier = modifier.fillMaxWidth()
            .then(if (options != null) Modifier.clickable(onClickLabel = stringResource(R.string.sync_options), onClick = onOptions) else Modifier)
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
                if (options != null) Text(syncSummary(options.forSync(st[P.sponsorBlock]), customFormat).string())
                DownloadAgain(link, enabled = task?.active != true)
            }
        },
        trailingContent = {
            Row {
                val active = task?.takeIf { it.active }
                if (active != null) IconButton({ app.downloads.cancel(active.id) }) { Icon(Icons.Rounded.Cancel, stringResource(R.string.cancel_sync)) }
                else IconButton({ app.downloads.sync(link) }) { Icon(Icons.Rounded.Sync, stringResource(R.string.sync)) }
                IconButton({ menu = true }) {
                    Icon(Icons.Rounded.MoreVert, stringResource(R.string.options))
                    DropdownMenu(menu, { menu = false }) {
                        if (options != null) DropdownMenuItem({ Text(stringResource(R.string.sync_options)) }, { menu = false; onOptions() })
                        DropdownMenuItem({ Text(stringResource(R.string.unlink)) }, { menu = false; unlinking = true })
                        DropdownMenuItem({ Text(stringResource(R.string.delete)) }, { menu = false; deleting = true })
                    }
                }
            }
        },
    )

    // Not this row's scope, which ends as soon as the link is gone and would skip the rest of the cleanup.
    fun unlink() { app.appScope.launch { app.downloads.unlink(link) } }
    if (unlinking) AlertDialog(
        onDismissRequest = { unlinking = false },
        title = { Text(stringResource(R.string.unlink_playlist, link.title)) },
        text = { Text(stringResource(R.string.unlink_text)) },
        confirmButton = { TextButton({ unlinking = false; unlink() }) { Text(stringResource(R.string.unlink)) } },
        dismissButton = { TextButton({ unlinking = false }) { Text(stringResource(R.string.cancel)) } },
    )
    if (deleting) DeletePlaylistDialog(link, task, { deleting = false }, onUnlink = ::unlink) { app.deletePlaylist(link) }
}

/** Says what goes with the playlist [link] and what stays. Without a file to delete, it can only be unlinked. */
@Composable
private fun DeletePlaylistDialog(link: LinkedPlaylist, sync: TaskState?, onDismiss: () -> Unit, onUnlink: () -> Unit, onDelete: () -> Unit) {
    val app = LocalApp.current
    // Counted again when a [sync] has added songs.
    val found by produceState<Pair<PlaylistFiles, MediaDelete.Size>?>(null, link, sync?.created?.size, sync?.active) {
        value = withContext(Dispatchers.IO) { app.downloads.filesOf(link).let { it to MediaDelete.size(it.files) } }
    }
    val (files, size) = found ?: (null to null)
    // A sync that's running can still add some.
    val none = files?.files?.isEmpty() == true && sync?.active != true
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (none) R.string.unlink_playlist else R.string.delete_playlist, link.title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                Text(stringResource(if (none) R.string.delete_playlist_no_files else R.string.delete_playlist_text))
                if (size == null) Text(stringResource(R.string.counting_files))
                else if (size.media > 0) Text(filesText(size).string(), style = MaterialTheme.typography.titleMedium)
                files?.staying?.takeIf { it > 0 }?.let { Text(pluralStringResource(R.plurals.delete_playlist_staying, it, it)) }
            }
        },
        confirmButton = {
            TextButton({ onDismiss(); if (none) onUnlink() else onDelete() }, enabled = files != null) {
                if (none) Text(stringResource(R.string.unlink))
                else Text(stringResource(R.string.delete), color = if (files != null) MaterialTheme.colorScheme.error else Color.Unspecified)
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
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
            Icon(Icons.Rounded.Sync, stringResource(R.string.syncing), Modifier.graphicsLayer { rotationZ = turn })
        } else Icon(Icons.Rounded.Sync, stringResource(R.string.sync))
    }
}

private fun List<TaskState>.syncOf(link: LinkedPlaylist) = lastOrNull { it.playlistId == link.id }

internal fun syncStatus(link: LinkedPlaylist, task: TaskState?, now: Long = System.currentTimeMillis()): UiText {
    val last = link.lastSyncedAt?.let { UiText.Ago(it, now) }
    return when (task?.status) {
        TaskStatus.Queued -> UiText(R.string.download_waiting)
        TaskStatus.Running -> task.line
        TaskStatus.Failed -> task.error
        TaskStatus.Done, TaskStatus.Skipped -> UiText.joined(task.said, last?.let { UiText(R.string.synced_ago, it) })
        TaskStatus.Canceled, null -> last?.let { UiText(R.string.last_synced_ago, it) } ?: UiText(R.string.not_synced_yet)
    } ?: UiText.Plain("")
}

/** One line about all the playlists of a folder. The time is that of the one that waited longest. */
internal fun folderSyncStatus(links: List<LinkedPlaylist>, tasks: List<TaskState>, now: Long = System.currentTimeMillis()): UiText {
    val syncs = links.associateWith { tasks.syncOf(it) }
    val failed = links.filter { syncs[it]?.status == TaskStatus.Failed }
    val syncing = syncs.values.any { it?.active == true }
    val never = links.count { it.lastSyncedAt == null }
    fun last() = UiText.Ago(links.minOf { it.lastSyncedAt!! }, now)
    if (links.size == 1) return when {
        syncing -> UiText(R.string.sync_running)
        failed.isNotEmpty() -> UiText(R.string.sync_failed)
        never > 0 -> UiText(R.string.not_synced_yet)
        else -> UiText(R.string.last_synced_ago, last())
    }
    val state = when {
        syncing -> UiText(R.string.playlists_syncing)
        failed.size > 1 -> UiText.count(R.plurals.playlists_failed, failed.size)
        failed.size == 1 -> UiText(R.string.playlist_failed, failed[0].title)
        never > 0 -> UiText(if (never == links.size) R.string.playlists_not_synced else R.string.playlists_not_all_synced)
        else -> UiText(R.string.playlists_last_synced, last())
    }
    return UiText.Joined(listOf(UiText.count(R.plurals.playlists, links.size), state), " · ")
}

/** Asks for the address of the playlist to link. [onLink] gets the first link in the text. */
@Composable
fun LinkDialog(onDismiss: () -> Unit, onLink: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val url = Regex("https?://\\S+").find(text)?.value
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.link_playlist)) },
        text = {
            OutlinedTextField(
                text, { text = it }, label = { Text(stringResource(R.string.playlist_link)) }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = LinkKeyboard,
            )
        },
        confirmButton = { TextButton({ url?.let(onLink) }, enabled = url != null) { Text(stringResource(R.string.next)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
