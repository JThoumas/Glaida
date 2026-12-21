package app.glaida.ui.folders

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.glaida.data.Storage
import app.glaida.data.db.Destination
import app.glaida.ui.common.ChipChoice

/**
 * Create or edit a destination. Pick a folder with the system picker, or type "Music/Lo-fi". [taken] maps the
 * paths of the other saved folders to their names, so a duplicate is caught before saving.
 */
@Composable
fun FolderDialog(
    initial: Destination?,
    taken: Map<String, String>,
    defaultKind: String = "any",
    onDismiss: () -> Unit,
    onSave: (Destination) -> Unit,
) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var path by remember { mutableStateOf(initial?.path?.let { Storage.display(it) } ?: "") }
    var kind by remember { mutableStateOf(initial?.kind ?: defaultKind) }
    var sub by remember { mutableStateOf(initial?.playlistSubfolder ?: false) }
    val clash = path.takeIf { it.isNotBlank() }?.let { taken[Storage.resolve(it)] }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val p = Storage.treeUriToPath(uri)
            if (p != null) {
                path = Storage.display(p)
                if (name.isBlank()) name = p.substringAfterLast('/').ifBlank { "Folder" }
            } else Toast.makeText(ctx, "Pick a folder on internal storage or an SD card", Toast.LENGTH_SHORT).show()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New folder" else "Edit folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text("Name") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = path, onValueChange = { path = it }, label = { Text("Folder") },
                    placeholder = { Text("Music/Lo-fi") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    isError = clash != null,
                    supportingText = {
                        Text(if (clash != null) "Already saved as “$clash”" else "Relative to internal storage, or browse for any folder.")
                    },
                    trailingIcon = {
                        IconButton({ picker.launch(null) }) { Icon(Icons.Rounded.FolderOpen, "Browse") }
                    },
                )
                Text("Use for", style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
                ChipChoice(
                    listOf("any" to "Anything", "audio" to "Audio", "video" to "Video"),
                    kind, { kind = it },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Playlist subfolders")
                        Text(
                            "Put playlist downloads in a folder named after the playlist",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(sub, { sub = it }, modifier = Modifier.padding(start = 8.dp))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && path.isNotBlank() && clash == null,
                onClick = {
                    onSave(
                        (initial ?: Destination(name = "", path = "")).copy(
                            name = name.trim(), path = Storage.resolve(path), kind = kind, playlistSubfolder = sub,
                        )
                    )
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
