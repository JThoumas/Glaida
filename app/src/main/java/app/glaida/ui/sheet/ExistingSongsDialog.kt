package app.glaida.ui.sheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.download.ExistingSongs
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.formatDuration

/**
 * Asks which songs of a playlist are the same as a similar file in the folder. [onContinue] gets the archive keys of
 * the checked ones, which aren't downloaded.
 */
@Composable
fun ExistingSongsDialog(found: ExistingSongs.Matches, folder: String, onDismiss: () -> Unit, onContinue: (List<String>) -> Unit) {
    var same by remember(found) { mutableStateOf(found.near.mapNotNull { it.song.archiveKey }.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Already in $folder?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                val sure = found.sure.size
                Text(
                    (if (sure > 0) "$sure ${if (sure == 1) "song is" else "songs are"} already there. " else "") +
                        "These look like songs you have. Uncheck any that are different, and they'll be downloaded.",
                )
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(found.near, key = { it.song.index }) { n ->
                        val key = n.song.archiveKey ?: return@items
                        NearRow(n, key in same) { same = if (it) same + key else same - key }
                    }
                }
            }
        },
        confirmButton = { TextButton({ onContinue(same.toList()) }) { Text("Continue") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun NearRow(n: ExistingSongs.Near, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
    ) {
        Checkbox(checked, null)
        Column(Modifier.weight(1f)) {
            Text(
                withLength(n.song.title, n.song.durationSec), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "File: " + withLength(n.file.file.name, n.file.durationMs / 1000), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private fun withLength(name: String, sec: Long) = listOf(name, formatDuration(sec)).filter { it.isNotBlank() }.joinToString("  ·  ")
