package app.glaida.ui.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.glaida.download.LyricsResult
import app.glaida.download.MediaInfo
import app.glaida.download.PlaylistChoice
import app.glaida.download.PlaylistEntry
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.EmptyState
import app.glaida.ui.common.LyricsIcon
import app.glaida.ui.common.formatDuration
import coil.compose.AsyncImage

/** Keeps chosen songs when the phone is turned. Null is no choice yet. */
internal val ChoiceSaver = Saver<Set<Int>?, IntArray>(save = { it?.toIntArray() }, restore = { it.toSet() })

/**
 * Lets the user choose which songs of a playlist to download, starting with [chosen]. [noun] is what they're called, such as
 * "songs". A dialog as large as the screen, because it opens over the sheet. With [lyrics], songs can be checked for them, and
 * the list shows what came of it. [onDone] never gets an empty choice.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChooseSongsPage(
    info: MediaInfo, chosen: Set<Int>, noun: String, lyrics: LyricsCheck?, onDismiss: () -> Unit, onDone: (Set<Int>) -> Unit,
) {
    var picked by rememberSaveable(stateSaver = ChoiceSaver) { mutableStateOf(chosen) }
    val now = picked ?: chosen
    var query by rememberSaveable { mutableStateOf("") }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val shown = remember(info, query) { PlaylistChoice.search(info.entries, query) }
    fun close() { if (now == chosen) onDismiss() else leaving = true }

    Dialog(::close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val keyboard = LocalSoftwareKeyboardController.current
        Scaffold(
            Modifier.fillMaxSize().imePadding(),
            topBar = {
                TopAppBar(
                    { Text("Choose $noun") },
                    navigationIcon = { IconButton(::close) { Icon(Icons.Rounded.Close, "Close") } },
                    actions = { TextButton({ onDone(now) }, enabled = now.isNotEmpty()) { Text("Done") } },
                )
            },
            bottomBar = {
                Column(Modifier.background(MaterialTheme.colorScheme.surface)) {
                    HorizontalDivider()
                    if (lyrics != null) LyricsCheckLines(
                        lyrics, remember(info, now) { info.entries.filter { it.index in now } },
                        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(horizontal = Dimens.Gutter),
                    )
                    SelectAll(shown, now, info.entries.size) { picked = it }
                }
            },
        ) { pad ->
            LazyColumn(Modifier.fillMaxSize().padding(pad)) {
                item("search") {
                    OutlinedTextField(
                        query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = Dimens.Gutter).padding(bottom = Dimens.Inner), singleLine = true,
                        shape = MaterialTheme.shapes.extraLarge, placeholder = { Text("Search ${info.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        trailingIcon = if (query.isEmpty()) null else ({ IconButton({ query = "" }) { Icon(Icons.Rounded.Clear, "Clear") } }),
                        // Autocorrect would change names.
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search), keyboardActions = KeyboardActions { keyboard?.hide() },
                    )
                }
                if (shown.isEmpty()) item("empty") { EmptyState("No matches.", Modifier.padding(horizontal = Dimens.Gutter)) }
                items(shown, key = { it.index }) { e -> SongRow(e, e.index in now, lyrics?.results?.get(e.index)) { picked = if (it) now + e.index else now - e.index } }
            }
        }
        if (leaving) AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text("Discard your changes?") },
            text = { Text("The $noun you had chosen before stay chosen.") },
            confirmButton = { TextButton({ leaving = false; onDismiss() }) { Text("Discard") } },
            dismissButton = { TextButton({ leaving = false }) { Text("Keep choosing") } },
        )
    }
}

/** For all the songs that are [shown], so a search can be added or removed at once. */
@Composable
private fun SelectAll(shown: List<PlaylistEntry>, chosen: Set<Int>, total: Int, onChange: (Set<Int>) -> Unit) {
    val here = remember(shown) { shown.mapTo(hashSetOf()) { it.index } }
    val state = when (here.count { it in chosen }) { 0 -> ToggleableState.Off; here.size -> ToggleableState.On; else -> ToggleableState.Indeterminate }
    Row(
        Modifier.fillMaxWidth()
            .triStateToggleable(state, enabled = here.isNotEmpty(), role = Role.Checkbox) { onChange(if (state == ToggleableState.On) chosen - here else chosen + here) }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .heightIn(min = 56.dp).padding(horizontal = Dimens.Gutter),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
    ) {
        TriStateCheckbox(state, null, enabled = here.isNotEmpty())
        val label = when (here.size) { 0, total -> "Select all"; 1 -> "Select this one"; else -> "Select these ${here.size}" }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text("${chosen.size} of $total", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SongRow(e: PlaylistEntry, checked: Boolean, lyrics: LyricsResult?, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange).padding(horizontal = Dimens.Gutter, vertical = Dimens.Inner),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
) {
    Checkbox(checked, null)
    AsyncImage(
        e.thumbnail, null, contentScale = ContentScale.Crop,
        modifier = Modifier.size(width = 120.dp, height = 68.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
    Column(Modifier.weight(1f)) {
        Text(e.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        val about = listOf(e.uploader.orEmpty(), formatDuration(e.durationSec)).filter { it.isNotBlank() }.joinToString(" · ")
        if (about.isNotEmpty()) Text(
            about, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    // One that couldn't be checked is still open.
    if (lyrics == LyricsResult.Saved || lyrics == LyricsResult.None) LyricsIcon(lyrics, if (lyrics == LyricsResult.Saved) "Has lyrics" else "No lyrics found")
}
