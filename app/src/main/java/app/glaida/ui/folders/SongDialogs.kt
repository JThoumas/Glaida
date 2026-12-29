package app.glaida.ui.folders

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.glaida.data.Folders
import app.glaida.data.MediaFiles
import app.glaida.data.MediaInfo
import app.glaida.data.Storage
import app.glaida.data.db.Destination
import app.glaida.data.transferSongs
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.NavRow
import app.glaida.ui.common.RowScaffold
import kotlinx.coroutines.launch
import java.io.File

/** [from] is where the [files] are, if it's worth telling. */
@Composable
internal fun DeleteFilesDialog(files: List<File>, from: String = "your device", onDismiss: () -> Unit, onDelete: () -> Unit) {
    val one = files.singleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (one != null) "Delete “${MediaInfo.peek(one)?.title ?: MediaFiles.baseName(one.name)}”?" else "Delete ${files.size} files?") },
        text = {
            Text(
                if (one != null) "The file is deleted from $from, with its cover and subtitles."
                else "The files are deleted from $from, with their covers and subtitles.",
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
