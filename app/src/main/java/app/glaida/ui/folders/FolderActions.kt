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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import app.glaida.GlaidaApp
import app.glaida.R
import app.glaida.data.Folders
import app.glaida.data.MediaDelete
import app.glaida.data.MediaFiles
import app.glaida.data.Storage
import app.glaida.data.UiText
import app.glaida.data.db.Destination
import app.glaida.data.deleteSongs
import app.glaida.data.string
import app.glaida.ui.common.Dimens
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
        title = { Text(stringResource(R.string.rename_folders, folders.size)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                OutlinedTextField(
                    name, { name = it }, label = { Text(stringResource(R.string.folder_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    supportingText = {
                        val shown = names.values.take(3).joinToString(stringResource(R.string.list_separator)) + if (names.size > 3) "…" else ""
                        Text(if (name.isBlank()) stringResource(R.string.rename_folders_hint) else shown)
                    },
                )
                Text(stringResource(R.string.rename_folders_text))
            }
        },
        confirmButton = { TextButton({ onRename(names) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.rename)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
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
        title = { Text(if (one != null) stringResource(R.string.remove_folder, one.name) else stringResource(R.string.remove_folders, folders.size)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                Text(
                    stringResource(
                        if (files) { if (one != null) R.string.remove_folder_files_text else R.string.remove_folders_files_text }
                        else if (one != null) R.string.remove_folder_text else R.string.remove_folders_text,
                    ),
                )
                val s = size
                if (s == null || s.media > 0) Row(
                    Modifier.fillMaxWidth().toggleable(files, enabled = s != null, role = Role.Checkbox) { files = it },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
                ) {
                    Checkbox(files, null, enabled = s != null)
                    Column {
                        Text(stringResource(R.string.delete_files_too), style = MaterialTheme.typography.titleMedium)
                        Text(if (s == null) stringResource(R.string.counting_files) else filesText(s).string(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton({ onRemove(files) }) {
                if (files) Text(stringResource(R.string.remove_and_delete), color = MaterialTheme.colorScheme.error) else Text(stringResource(R.string.remove))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

internal fun filesText(s: MediaDelete.Size): UiText {
    val media = UiText.count(R.plurals.songs_and_videos, s.media)
    val size = Storage.humanSize(s.bytes)
    return if (s.extras == 0) UiText(R.string.files_and_size, media, size)
    else UiText(R.string.files_extras_and_size, media, UiText.count(R.plurals.cover_or_subtitle_files, s.extras), size)
}

/** Removes [folders] from Glaida and, with [files], deletes the songs and videos directly in them. */
fun GlaidaApp.removeFolders(folders: List<Destination>, files: Boolean) = appScope.launch {
    if (files) folders.forEach { downloads.stopInto(it.id) }
    folders.forEach { downloads.removeFolder(it) }
    if (files) deleteSongs(withContext(Dispatchers.IO) { folders.flatMap { MediaFiles.list(File(it.path)) } })
}
