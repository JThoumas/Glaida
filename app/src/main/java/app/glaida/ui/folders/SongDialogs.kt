package app.glaida.ui.folders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.glaida.data.Folders
import app.glaida.data.MediaFiles
import app.glaida.data.MediaInfo
import app.glaida.data.MediaQuality
import app.glaida.data.Storage
import app.glaida.data.db.Destination
import app.glaida.data.transferSongs
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.NavRow
import app.glaida.ui.common.RowScaffold
import app.glaida.ui.common.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun DeleteFilesDialog(files: List<File>, onDismiss: () -> Unit, onDelete: () -> Unit) {
    val one = files.singleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (one != null) "Delete “${MediaInfo.peek(one)?.title ?: MediaFiles.baseName(one.name)}”?" else "Delete ${files.size} files?") },
        text = {
            Text(
                if (one != null) "The file is deleted from your device, with its cover and subtitles."
                else "The files are deleted from your device, with their covers and subtitles.",
            )
        },
        confirmButton = { TextButton(onDelete) { Text("Delete") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

/** Files that are waiting for a folder to be moved or copied to. */
internal data class Transfer(val files: List<File>, val copy: Boolean)

/** Asks where the files of [transfer] go and starts it. [onDone] is called then, and [onDismiss] always. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransferSheet(transfer: Transfer, onDismiss: () -> Unit, onDone: () -> Unit = {}) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val folders by app.db.destinations().observeAll().collectAsState(emptyList())
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var adding by remember { mutableStateOf(false) }
    // With songs from several folders, each of those can still take the others.
    val source = remember(transfer) { transfer.files.map { it.parent }.distinct().singleOrNull() }
    fun send(to: Destination) {
        app.transferSongs(transfer.files, to, transfer.copy)
        onDone()
        scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() }
    }

    ModalBottomSheet(onDismiss, sheetState = sheet) {
        Text(
            if (transfer.copy) "Copy to folder" else "Move to folder", style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = Dimens.RowInset, vertical = Dimens.Inner),
        )
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(folders, key = { it.id }) { f ->
                val here = f.path == source
                RowScaffold(f.name, if (here) "Already here" else Storage.display(f.path), onClick = { send(f) }, enabled = !here)
            }
        }
        NavRow("New folder", null, Icons.Rounded.Add) { adding = true }
    }
    if (adding) FolderDialog(
        null, folders.associate { it.path to it.name }, onDismiss = { adding = false },
        onSave = { d ->
            adding = false
            scope.launch {
                val to = when (val r = Folders.save(app.db, app.settings, d)) {
                    is Folders.SaveResult.Saved -> app.db.destinations().get(r.id)
                    is Folders.SaveResult.DuplicatePath -> r.existing
                }
                to?.let(::send)
            }
        },
    )
}

/** What's known about [file]. Only for reading. */
@Composable
internal fun SongInfoDialog(file: File, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val info by produceState(MediaInfo.peek(file), file) { value = MediaInfo.load(ctx, file) }
    val bytes by produceState(0L, file) { value = withContext(Dispatchers.IO) { file.length() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Song info") },
        text = {
            SelectionContainer {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                    songInfo(file, info, bytes).forEach { (label, value) ->
                        Column {
                            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Close") } },
    )
}

/** The labels and values of [SongInfoDialog], without those that aren't known. */
internal fun songInfo(file: File, info: MediaInfo.Info?, bytes: Long): List<Pair<String, String>> = listOfNotNull(
    "Title" to (info?.title ?: MediaFiles.baseName(file.name)),
    info?.artist?.let { "Artist" to it },
    info?.durationMs?.takeIf { it > 0 }?.let { "Length" to formatDuration(it / 1000) },
    info?.quality?.let(MediaQuality::chips)?.takeIf { it.isNotEmpty() }?.let { "Format" to it.joinToString("  ·  ") },
    bytes.takeIf { it > 0 }?.let { "Size" to Storage.humanSize(it) },
    file.parent?.let { "Folder" to Storage.display(it) },
    "File" to file.name,
)
