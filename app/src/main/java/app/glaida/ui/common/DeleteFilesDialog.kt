package app.glaida.ui.common

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.glaida.R
import app.glaida.data.MediaFiles
import app.glaida.data.MediaInfo
import java.io.File

/** [from] names the folders that the [files] are in, if it's worth telling. */
@Composable
internal fun DeleteFilesDialog(files: List<File>, from: String? = null, onDismiss: () -> Unit, onDelete: () -> Unit) {
    val one = files.singleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (one != null) stringResource(R.string.delete_file, MediaInfo.peek(one)?.title ?: MediaFiles.baseName(one.name))
                else pluralStringResource(R.plurals.delete_files, files.size, files.size),
            )
        },
        text = {
            Text(
                if (from == null) stringResource(if (one != null) R.string.delete_file_text else R.string.delete_files_text)
                else stringResource(if (one != null) R.string.delete_file_from else R.string.delete_files_from, from),
            )
        },
        confirmButton = { TextButton(onDelete) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
