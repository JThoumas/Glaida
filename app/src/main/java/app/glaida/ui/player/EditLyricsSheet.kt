package app.glaida.ui.player

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import app.glaida.data.Lyrics
import app.glaida.data.TagWriter
import app.glaida.data.saveLyrics
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Before(val source: Lyrics.Source?) {
    val text = source?.text.orEmpty()
}

/** Keeps the text when the phone is turned. Android closes the app if a page saves much more than this. */
private val FieldSaver = Saver<TextFieldState?, String>({ f -> f?.text?.toString()?.takeIf { it.length < 100_000 } }, { TextFieldState(it) })

/** For pasting the lyrics of the song at [path], choosing a file with them, or changing those it has. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun EditLyricsSheet(path: String, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val song = remember(path) { File(path) }
    // Null while loading.
    val before by produceState<Before?>(null, song) { value = Before(Lyrics.source(song)) }
    var field by rememberSaveable(stateSaver = FieldSaver) { mutableStateOf<TextFieldState?>(null) }
    LaunchedEffect(before) { before?.let { if (field == null) field = TextFieldState(it.text, TextRange.Zero) } }
    val changed by remember { derivedStateOf { before?.let { b -> field?.text?.contentEquals(b.text) == false } == true } }
    val canSave by remember(song) {
        derivedStateOf {
            val b = before
            // Without any text, there has to be something to remove.
            changed && b != null && (field?.text?.isNotBlank() == true || (b.text.isNotEmpty() && (b.source?.file != null || TagWriter.canEdit(song.name))))
        }
    }
    var leaving by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true) { to ->
        (to != SheetValue.Hidden || done || !changed).also { if (!it) leaving = true }
    }

    fun close() { done = true; scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() } }
    fun save() { app.saveLyrics(song, field?.text?.toString().orEmpty(), before?.source); close() }
    fun say(text: String) = Toast.makeText(ctx, text, Toast.LENGTH_LONG).show()

    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = read(ctx, uri)
            if (text == null) say("This isn't a text file, or it's too large") else field = TextFieldState(text, TextRange.Zero)
        }
    }

    ModalBottomSheet(
        onDismiss, Modifier.statusBarsPadding(), sheetState = sheet, contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal) },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // On its side with the keyboard open, there's only room for the text.
            val short = maxHeight < 280.dp
            Column(Modifier.fillMaxSize().padding(bottom = Dimens.Inner)) {
                if (!short) Header(path)
                field?.let {
                    OutlinedTextField(
                        it, Modifier.weight(1f).fillMaxWidth().padding(horizontal = Dimens.RowInset),
                        placeholder = { Text("Paste the lyrics here, or choose a .lrc or .txt file. Lines with times, such as [01:23.45], follow the song.") },
                    )
                }
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = Dimens.RowInset).padding(top = Dimens.Inner),
                    horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Row {
                        TextButton({
                            scope.launch {
                                val text = clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
                                if (text.isNullOrEmpty()) say("There's no text to paste")
                                else field?.edit { replace(selection.min, selection.max, text.replace("\r\n", "\n")) }
                            }
                        }, enabled = field != null) { Text("Paste") }
                        // Not only text files, because Android doesn't know what a .lrc file is.
                        TextButton({ picker.launch(arrayOf("*/*")) }, enabled = field != null) { Text("Choose file") }
                    }
                    Button({ if (field?.text.isNullOrBlank() && before?.source?.file != null) deleting = true else save() }, enabled = canSave) { Text("Save") }
                }
            }
        }
        if (leaving) AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text("Discard your changes?") },
            text = { Text("They haven't been saved yet.") },
            confirmButton = { TextButton({ leaving = false; close() }) { Text("Discard") } },
            dismissButton = { TextButton({ leaving = false }) { Text("Keep editing") } },
        )
        if (deleting) AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Delete the lyrics?") },
            text = { Text("This deletes the file ${before?.source?.file?.name} next to the song.") },
            confirmButton = { TextButton({ deleting = false; save() }) { Text("Delete") } },
            dismissButton = { TextButton({ deleting = false }) { Text("Keep editing") } },
        )
    }
}

private suspend fun read(ctx: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching { ctx.contentResolver.openInputStream(uri)?.use(Lyrics::readChosen) }.getOrNull()
}
