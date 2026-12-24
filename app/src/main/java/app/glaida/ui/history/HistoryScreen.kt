package app.glaida.ui.history

import android.content.ActivityNotFoundException
import android.content.Intent
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.glaida.data.Storage
import app.glaida.data.db.HistoryItem
import app.glaida.data.deleteSongs
import app.glaida.ui.common.ChipChoice
import app.glaida.ui.common.ContentCard
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.EmptyState
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.PageFrame
import app.glaida.ui.common.Selection
import app.glaida.ui.common.SelectionMark
import app.glaida.ui.common.bar
import app.glaida.ui.common.rememberSelection
import app.glaida.ui.common.selectable
import app.glaida.ui.player.Artwork
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun HistoryScreen() {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    // Null while loading.
    val all by app.db.history().observeAll().collectAsState(null)
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var confirmClear by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<List<HistoryItem>>(emptyList()) }
    val selection = rememberSelection<Long>()

    val items = remember(all, query, filter) {
        all?.filter {
            (filter == "all" || (filter == "audio") == it.isAudio) &&
                (query.isBlank() || it.title.contains(query, true) || it.destinationName.contains(query, true))
        }
    }
    val ids = remember(items) { items?.map { it.id } }

    PageFrame(
        "History", onBack = null,
        actions = { if (!all.isNullOrEmpty()) IconButton({ confirmClear = true }) { Icon(Icons.Rounded.DeleteSweep, "Clear history") } },
        selection = selection.bar(ids) {
            IconButton({ deleting = items.orEmpty().filter { it.id in selection } }) { Icon(Icons.Rounded.Delete, "Delete") }
        },
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(Dimens.Gutter, Dimens.Inner, Dimens.Gutter, Dimens.Gutter),
            verticalArrangement = Arrangement.spacedBy(Dimens.Gap),
        ) {
            item("search") {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = MaterialTheme.shapes.extraLarge,
                    placeholder = { Text("Search downloads") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                )
            }
            item("filter") { ChipChoice(listOf("all" to "All", "audio" to "Audio", "video" to "Video"), filter, { filter = it }) }
            if (items != null && items.isEmpty()) item("empty") {
                EmptyState(if (all.isNullOrEmpty()) "Nothing here yet. Finished downloads show up in this list." else "No matches.")
            }
            items(items.orEmpty(), key = { it.id }) { h -> HistoryCard(h, selection, onDelete = { deleting = listOf(h) }) }
        }
    }

    if (deleting.isNotEmpty()) DeleteDialog(deleting, onDismiss = { deleting = emptyList() }, onDeleted = selection::clear)
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear history?") },
            text = { Text("Your downloaded files stay where they are.") },
            confirmButton = { TextButton({ scope.launch { app.db.history().clear() }; confirmClear = false }) { Text("Clear") } },
            dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } },
        )
    }
}

/** One download. A tap opens its file, as the button does, and a long press selects it. */
@Composable
private fun HistoryCard(h: HistoryItem, selection: Selection<Long>, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val exists by produceState(true, h.filePath) { value = withContext(Dispatchers.IO) { h.filePath?.let { File(it).exists() } == true } }
    val selected = h.id in selection
    // Off while selecting, so a tap that misses doesn't open or delete just this one.
    val buttons = !selection.active
    ContentCard(
        Modifier.clip(MaterialTheme.shapes.extraLarge).selectable(selection, h.id) { if (exists) openFile(ctx, h, share = false) },
        containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                SelectionMark(selected, corner = 12.dp) {
                    Artwork(
                        h.filePath, 56.dp, fallback = if (h.isAudio) Icons.Rounded.MusicNote else Icons.Rounded.Movie, corner = 12.dp,
                        fallbackUrl = h.thumbnail,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(h.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${h.destinationName} · ${Storage.humanSize(h.sizeBytes)} · " +
                            DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(h.createdAt)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!exists) Text("File moved or deleted", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Icon(if (h.isAudio) Icons.Rounded.Headphones else Icons.Rounded.Movie, null, tint = MaterialTheme.colorScheme.primary)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                IconButton({ openFile(ctx, h, share = false) }, enabled = exists && buttons) { Icon(Icons.Rounded.PlayArrow, "Open") }
                IconButton({ openFile(ctx, h, share = true) }, enabled = exists && buttons) { Icon(Icons.Rounded.Share, "Share") }
                IconButton(onDelete, enabled = buttons) { Icon(Icons.Rounded.Delete, "Delete") }
            }
        }
    }
}

/** Asks whether to forget [items] or delete their files too, and does it. */
@Composable
fun DeleteDialog(items: List<HistoryItem>, onDismiss: () -> Unit, onDeleted: () -> Unit = {}) {
    val app = LocalApp.current
    val one = items.singleOrNull()
    fun delete(files: Boolean) {
        if (files) app.deleteSongs(items.mapNotNull { h -> h.filePath?.let(::File) }, items)
        // Not this dialog's own scope, which ends when it closes and could stop the work halfway.
        else app.appScope.launch { app.db.history().deleteAll(items.map { it.id }) }
        onDeleted(); onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (one != null) "Delete “${one.title}”?" else "Delete ${items.size} downloads?") },
        text = {
            Text(
                if (one != null) "Remove it from history only, or delete the file from your device too?"
                else "Remove them from history only, or delete the files from your device too?",
            )
        },
        confirmButton = { TextButton({ delete(files = true) }) { Text(if (one != null) "Delete file" else "Delete files") } },
        dismissButton = {
            Row {
                TextButton({ delete(files = false) }) { Text("History only") }
                TextButton(onDismiss) { Text("Cancel") }
            }
        },
    )
}

private fun openFile(ctx: android.content.Context, h: HistoryItem, share: Boolean) {
    val path = h.filePath ?: return
    val file = File(path)
    val uri = runCatching { FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file) }.getOrNull() ?: return
    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
    val intent = if (share) Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null,
    ) else Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try { ctx.startActivity(intent) } catch (e: ActivityNotFoundException) {
        Toast.makeText(ctx, "No app can open this file", Toast.LENGTH_SHORT).show()
    }
}
