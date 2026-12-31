package app.glaida.ui.player

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.annotation.StringRes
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.LrcLib
import app.glaida.data.LrcLib.Answer
import app.glaida.data.Lyrics
import app.glaida.data.TagWriter
import app.glaida.data.UiText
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

/** Keeps the text when the phone is turned. */
private val FieldSaver = Saver<TextFieldState?, String>({ f -> f?.text?.toString()?.takeIf { it.length < LrcLib.MAX_TEXT } }, { TextFieldState(it) })

/** What the sheet does about LRCLIB: nothing, look for a clear match, or show all that it has. */
private enum class Finding { No, First, List }

/** For looking up the lyrics of the song at [path], at once with [find], pasting them, choosing a file, or changing those it has. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun EditLyricsSheet(path: String, find: Boolean, onDismiss: () -> Unit) {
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
    var finding by rememberSaveable { mutableStateOf(if (find) Finding.First else Finding.No) }
    // Why looking for a clear match failed, so that the list doesn't try the same again at once.
    var failed by remember { mutableStateOf<Answer.Failed?>(null) }
    // About the lyrics in the field, if they were found.
    var found by rememberSaveable { mutableStateOf<String?>(null) }
    var more by rememberSaveable { mutableStateOf(false) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true) { to ->
        (to != SheetValue.Hidden || done || !changed).also { if (!it) leaving = true }
    }

    fun close() { done = true; scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() } }
    fun save() { app.saveLyrics(song, field?.text?.toString().orEmpty(), before?.source); close() }
    fun fill(f: LrcLib.Found, others: Boolean) {
        field = TextFieldState(f.text, TextRange.Zero)
        found = f.about().text(ctx)
        more = others
        failed = null
        finding = Finding.No
    }
    fun say(@StringRes text: Int) = Toast.makeText(ctx, UiText(text).text(ctx), Toast.LENGTH_LONG).show()

    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = read(ctx, uri)
            if (text == null) say(R.string.not_a_text_file) else { field = TextFieldState(text, TextRange.Zero); found = null }
        }
    }
    LaunchedEffect(finding, before) {
        if (finding != Finding.First || before == null) return@LaunchedEffect
        val about = LrcLib.song(ctx, song)
        val answer = LrcLib.search(LrcLib.query(about))
        failed = answer as? Answer.Failed
        val (list, clear) = (answer as? Answer.Results)?.let { LrcLib.rank(about, it.list) } ?: (emptyList<LrcLib.Found>() to 0)
        // What the user has written is only replaced by what they choose.
        if (clear > 0 && !changed) fill(list[0], others = list.size > 1) else finding = Finding.List
    }

    ModalBottomSheet(
        onDismiss, Modifier.statusBarsPadding(), sheetState = sheet, contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal) },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // On its side with the keyboard open, there's only room for the text.
            val short = maxHeight < 280.dp
            Column(Modifier.fillMaxSize().padding(bottom = Dimens.Inner)) {
                if (!short) Header(path)
                if (finding == Finding.List) {
                    BackHandler { finding = Finding.No }
                    FindLyrics(song, short, failed, onBack = { finding = Finding.No }, onPick = { fill(it, others = true) })
                    return@Column
                }
                if (finding == Finding.First) Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = Dimens.RowInset).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
                ) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.lrclib_searching), style = MaterialTheme.typography.bodyMedium)
                } else found?.let {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = Dimens.RowInset), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.lrclib_found) + "  ·  " + it, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (more) TextButton({ finding = Finding.List }) { Text(stringResource(R.string.other_results)) }
                    }
                }
                field?.let {
                    OutlinedTextField(
                        it, Modifier.weight(1f).fillMaxWidth().padding(horizontal = Dimens.RowInset),
                        placeholder = { Text(stringResource(R.string.lyrics_hint)) },
                    )
                }
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = Dimens.RowInset).padding(top = Dimens.Inner),
                    horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Row {
                        TextButton({ finding = Finding.First }, enabled = field != null && finding == Finding.No) { Text(stringResource(R.string.find)) }
                        TextButton({
                            scope.launch {
                                val text = clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
                                if (text.isNullOrEmpty()) say(R.string.nothing_to_paste)
                                else field?.edit { replace(selection.min, selection.max, text.replace("\r\n", "\n")) }
                            }
                        }, enabled = field != null) { Text(stringResource(R.string.paste)) }
                        // Not only text files, because Android doesn't know what a .lrc file is.
                        TextButton({ picker.launch(arrayOf("*/*")) }, enabled = field != null) { Text(stringResource(R.string.choose_file)) }
                    }
                    Button({ if (field?.text.isNullOrBlank() && before?.source?.file != null) deleting = true else save() }, enabled = canSave) { Text(stringResource(R.string.save)) }
                }
            }
        }
        if (leaving) AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text(stringResource(R.string.discard_changes)) },
            text = { Text(stringResource(R.string.changes_not_saved)) },
            confirmButton = { TextButton({ leaving = false; close() }) { Text(stringResource(R.string.discard)) } },
            dismissButton = { TextButton({ leaving = false }) { Text(stringResource(R.string.keep_editing)) } },
        )
        if (deleting) AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.delete_lyrics)) },
            text = { Text(stringResource(R.string.delete_lyrics_text, before?.source?.file?.name.orEmpty())) },
            confirmButton = { TextButton({ deleting = false; save() }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton({ deleting = false }) { Text(stringResource(R.string.keep_editing)) } },
        )
    }
}

private suspend fun read(ctx: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching { ctx.contentResolver.openInputStream(uri)?.use(Lyrics::readChosen) }.getOrNull()
}
