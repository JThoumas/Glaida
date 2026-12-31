package app.glaida.ui.sheet

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.string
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
 * Lets the user choose which songs of a playlist to download. What's [chosen] changes right away. They're [videos] or
 * songs, and [status] says how many are chosen and what's known about their lyrics. [lyrics] is what came of each song,
 * or null if it isn't about lyrics. [before] is the choice to go back to if the user discards the changes, and [download] is the
 * button of the options.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChooseSongsPage(
    info: MediaInfo, chosen: Set<Int>, before: Set<Int>, videos: Boolean, status: String, lyrics: Map<Int, LyricsResult>?, download: DownloadAction,
    onChoose: (Set<Int>) -> Unit, onClose: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var leaving by rememberSaveable { mutableStateOf(false) }
    fun cancel() { if (chosen == before) onClose() else leaving = true }
    BackHandler(onBack = ::cancel)
    val ctx = LocalContext.current
    val shown = remember(info, query, ctx) { PlaylistChoice.search(info.entries, query) { if (it.isUntitled) it.shownTitle.text(ctx) else it.title } }
    val keyboard = LocalSoftwareKeyboardController.current
    // The color of the sheet, because it's the same page to the user.
    val color = BottomSheetDefaults.ContainerColor
    Scaffold(
        Modifier.fillMaxSize().imePadding(), containerColor = color,
        topBar = {
            TopAppBar(
                { Text(stringResource(if (videos) R.string.choose_videos else R.string.choose_songs)) }, navigationIcon = { IconButton(::cancel) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = color, scrolledContainerColor = color),
            )
        },
        // While searching, the songs need the space above the keyboard.
        bottomBar = {
            if (!keyboardIsOpen()) SheetFooter(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)) {
                // As wide as in the sheet.
                val width = Modifier.widthIn(max = BottomSheetDefaults.SheetMaxWidth)
                SelectAll(shown, chosen, info.entries.size, status, width, onChoose, onClose)
                DownloadButton(download, width)
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item("search") {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = Dimens.RowInset).padding(bottom = Dimens.Inner), singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge, placeholder = { Text(stringResource(R.string.search_in, info.title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = if (query.isEmpty()) null else ({ IconButton({ query = "" }) { Icon(Icons.Rounded.Clear, stringResource(R.string.clear)) } }),
                    // Autocorrect would change names.
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search), keyboardActions = KeyboardActions { keyboard?.hide() },
                )
            }
            if (shown.isEmpty()) item("empty") { EmptyState(stringResource(R.string.no_matches), Modifier.padding(horizontal = Dimens.RowInset)) }
            items(shown, key = { it.index }) { e -> SongRow(e, e.index in chosen, lyrics?.get(e.index)) { onChoose(if (it) chosen + e.index else chosen - e.index) } }
        }
    }
    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text(stringResource(R.string.discard_changes)) },
        text = { Text(stringResource(if (videos) R.string.videos_stay_chosen else R.string.songs_stay_chosen)) },
        confirmButton = { TextButton({ leaving = false; onChoose(before); onClose() }) { Text(stringResource(R.string.discard)) } },
        dismissButton = { TextButton({ leaving = false }) { Text(stringResource(R.string.keep_choosing)) } },
    )
}

@Composable
private fun keyboardIsOpen(): Boolean {
    val density = LocalDensity.current
    val keyboard = WindowInsets.ime
    // It slides in, but only the answer matters here.
    val open by remember(density, keyboard) { derivedStateOf { keyboard.getBottom(density) > 0 } }
    return open
}

/** For all the songs that are [shown], so a search can be added or removed at once. The arrow closes the list and keeps the choice. */
@Composable
private fun SelectAll(
    shown: List<PlaylistEntry>, chosen: Set<Int>, total: Int, status: String, modifier: Modifier, onChange: (Set<Int>) -> Unit, onClose: () -> Unit,
) {
    val here = remember(shown) { shown.mapTo(hashSetOf()) { it.index } }
    val state = when (here.count { it in chosen }) { 0 -> ToggleableState.Off; here.size -> ToggleableState.On; else -> ToggleableState.Indeterminate }
    FooterRow(
        when (here.size) { 0, total -> stringResource(R.string.select_all); 1 -> stringResource(R.string.select_this); else -> stringResource(R.string.select_these, here.size) }, status,
        modifier.triStateToggleable(state, enabled = here.isNotEmpty(), role = Role.Checkbox) { onChange(if (state == ToggleableState.On) chosen - here else chosen + here) },
        start = { TriStateCheckbox(state, null, enabled = here.isNotEmpty()) },
        end = { IconButton(onClose) { Icon(Icons.Rounded.ExpandMore, stringResource(R.string.close_list), tint = MaterialTheme.colorScheme.onSurfaceVariant) } },
    )
}

@Composable
private fun SongRow(e: PlaylistEntry, checked: Boolean, lyrics: LyricsResult?, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange).padding(horizontal = Dimens.RowInset, vertical = Dimens.Inner),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
) {
    Checkbox(checked, null)
    AsyncImage(
        e.thumbnail, null, contentScale = ContentScale.Crop,
        modifier = Modifier.size(width = 120.dp, height = 68.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
    Column(Modifier.weight(1f)) {
        Text(e.shownTitle.string(), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        val about = listOf(e.uploader.orEmpty(), formatDuration(e.durationSec)).filter { it.isNotBlank() }.joinToString(" · ")
        if (about.isNotEmpty()) Text(
            about, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    // One that couldn't be checked is still open.
    if (lyrics == LyricsResult.Saved || lyrics == LyricsResult.None) LyricsIcon(lyrics, if (lyrics == LyricsResult.Saved) stringResource(R.string.has_lyrics) else stringResource(R.string.no_lyrics_found))
}
