package app.glaida.ui.history

import android.content.ActivityNotFoundException
import android.content.Intent
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.glaida.data.Storage
import app.glaida.data.db.HistoryItem
import app.glaida.ui.common.ChipChoice
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.PageScaffold
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun HistoryScreen() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val all by app.db.history().observeAll().collectAsState(emptyList())
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var confirmClear by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<HistoryItem?>(null) }

    val items = all.filter {
        (filter == "all" || (filter == "audio") == it.isAudio) &&
            (query.isBlank() || it.title.contains(query, true) || it.destinationName.contains(query, true))
    }

    PageScaffold(
        "History", onBack = null,
        actions = { if (all.isNotEmpty()) IconButton({ confirmClear = true }) { Icon(Icons.Rounded.DeleteSweep, "Clear history") } },
    ) {
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = MaterialTheme.shapes.extraLarge,
            placeholder = { Text("Search downloads") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
        )
        ChipChoice(listOf("all" to "All", "audio" to "Audio", "video" to "Video"), filter, { filter = it })

        if (items.isEmpty()) {
            Text(
                if (all.isEmpty()) "Nothing here yet. Finished downloads show up in this list." else "No matches.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp),
            )
        }
        items.forEach { h ->
            val exists by produceState(true, h.filePath) { value = withContext(Dispatchers.IO) { h.filePath?.let { File(it).exists() } == true } }
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AsyncImage(
                            h.thumbnail, null,
                            Modifier.size(56.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            contentScale = ContentScale.Crop,
                        )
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
                        IconButton({ openFile(ctx, h, share = false) }, enabled = exists) { Icon(Icons.Rounded.PlayArrow, "Open") }
                        IconButton({ openFile(ctx, h, share = true) }, enabled = exists) { Icon(Icons.Rounded.Share, "Share") }
                        IconButton({ deleting = h }) { Icon(Icons.Rounded.Delete, "Delete") }
                    }
                }
            }
        }
    }

    deleting?.let { h ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete “${h.title}”?") },
            text = { Text("Remove it from history only, or delete the file from your device too?") },
            confirmButton = {
                TextButton({
                    scope.launch {
                        h.filePath?.let { File(it).delete(); android.media.MediaScannerConnection.scanFile(ctx, arrayOf(it), null, null) }
                        app.db.history().delete(h)
                    }
                    deleting = null
                }) { Text("Delete file") }
            },
            dismissButton = {
                Row {
                    TextButton({ scope.launch { app.db.history().delete(h) }; deleting = null }) { Text("History only") }
                    TextButton({ deleting = null }) { Text("Cancel") }
                }
            },
        )
    }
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
