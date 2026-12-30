package app.glaida.ui.common

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import app.glaida.data.MediaFiles
import app.glaida.data.MediaInfo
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
