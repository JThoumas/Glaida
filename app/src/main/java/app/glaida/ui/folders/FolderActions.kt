package app.glaida.ui.folders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import app.glaida.GlaidaApp
import app.glaida.data.Folders
import app.glaida.data.MediaDelete
import app.glaida.data.MediaFiles
import app.glaida.data.Storage
import app.glaida.data.db.Destination
import app.glaida.data.deleteSongs
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.count
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Gives several folders one name with numbers. [others] are the names of the folders that aren't renamed. */
@Composable
fun RenameFoldersDialog(folders: List<Destination>, others: List<String>, onDismiss: () -> Unit, onRename: (Map<Long, String>) -> Unit) {
    var name by remember { mutableStateOf("") }
    val names = Folders.numbered(name.trim(), folders.map { it.id }, others)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename ${folders.size} folders") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                OutlinedTextField(
                    name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    supportingText = {
                        val shown = names.values.take(3).joinToString(", ") + if (names.size > 3) "…" else ""
                        Text(if (name.isBlank()) "Each folder gets this name and a number." else shown)
                    },
                )
                Text("Only the names in Glaida change, not the folders on your device.")
            }
        },
        confirmButton = { TextButton({ onRename(names) }, enabled = name.isNotBlank()) { Text("Rename") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

/** Asks whether the files of [folders] go too, and says how many there are and how much space they take. */
@Composable
fun RemoveFoldersDialog(folders: List<Destination>, onDismiss: () -> Unit, onRemove: (files: Boolean) -> Unit) {
    val size by produceState<MediaDelete.Size?>(null, folders) {
        value = withContext(Dispatchers.IO) {
            val all = folders.map { MediaDelete.size(File(it.path)) }
            MediaDelete.Size(all.sumOf { it.media }, all.sumOf { it.extras }, all.sumOf { it.bytes })
        }
    }
    var files by remember { mutableStateOf(false) }
    val one = folders.singleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (one != null) "Remove “${one.name}”?" else "Remove ${folders.size} folders?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                Text(
                    (if (one != null) "The folder is removed from Glaida, and playlists linked to it stop syncing. "
                    else "The folders are removed from Glaida, and playlists linked to them stop syncing. ") +
                        if (files) "Other files and the folders inside stay on your device." else "The files stay on your device.",
                )
                val s = size
                if (s == null || s.media > 0) Row(
                    Modifier.fillMaxWidth().toggleable(files, enabled = s != null, role = Role.Checkbox) { files = it },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
                ) {
                    Checkbox(files, null, enabled = s != null)
                    Column {
                        Text("Delete the files too", style = MaterialTheme.typography.titleMedium)
                        Text(if (s == null) "Counting files…" else filesText(s), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton({ onRemove(files) }) {
                if (files) Text("Remove and delete files", color = MaterialTheme.colorScheme.error) else Text("Remove")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

internal fun filesText(s: MediaDelete.Size): String {
    val extras = if (s.extras > 0) " with ${count(s.extras, "cover or subtitle file")}" else ""
    return "${if (s.media == 1) "1 song or video" else "${s.media} songs and videos"}$extras, ${Storage.humanSize(s.bytes)}"
}

/** Removes [folders] from Glaida and, with [files], deletes the songs and videos directly in them. */
fun GlaidaApp.removeFolders(folders: List<Destination>, files: Boolean) = appScope.launch {
    if (files) folders.forEach { downloads.stopInto(it.id) }
    folders.forEach { downloads.removeFolder(it) }
    if (files) deleteSongs(withContext(Dispatchers.IO) { folders.flatMap { MediaFiles.list(File(it.path)) } })
}
