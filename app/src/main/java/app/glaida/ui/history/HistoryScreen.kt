package app.glaida.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.glaida.R
import app.glaida.data.MediaInfo
import app.glaida.data.Storage
import app.glaida.data.UiText
import app.glaida.data.deleteSongs
import app.glaida.data.string
import app.glaida.ui.common.ChipChoice
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.EmptyState
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.MediaRow
import app.glaida.ui.common.PageFrame
import app.glaida.ui.common.Selection
import app.glaida.ui.common.bar
import app.glaida.ui.common.dragSelect
import app.glaida.ui.common.openFile
import app.glaida.ui.common.rememberSelection
import app.glaida.ui.common.shareFiles
import app.glaida.ui.player.LocalPlayer
import app.glaida.ui.player.rememberFileInfo
import app.glaida.ui.player.rememberPlayFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

/** What was downloaded and what was played, latest first unless the filter says otherwise. */
@Composable
fun HistoryScreen() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val now by LocalPlayer.current.state.collectAsState()
    // Remembered, because each new flow reads the whole history again, also for every letter in the search. Null while loading.
    val downloads by remember { app.db.history().observeAll() }.collectAsState(null)
    val plays by remember { app.db.plays().observeAll() }.collectAsState(null)
    val folders by remember { app.db.destinations().observeAll() }.collectAsState(null)
    var query by rememberSaveable { mutableStateOf("") }
    var source by rememberSaveable { mutableStateOf<Source?>(null) }
    var chosen by rememberSaveable { mutableStateOf(HistoryFilter()) }
    // A folder that was removed can't be turned off in the sheet anymore.
    val filter = if (folders?.none { it.id == chosen.folder } == true) chosen.copy(folder = null) else chosen
    var filtering by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<List<HistoryEntry>>(emptyList()) }
    val selection = rememberSelection<String>()

    val all = remember(downloads, plays, source) { HistoryList.entries(downloads ?: return@remember null, plays ?: return@remember null, source) }
    // The list shows the title in the file. Sorting by it needs those of all files, and a search those that weren't downloaded.
    var titles by remember { mutableIntStateOf(0) }
    val byTitle = filter.sort == Sort.Title
    LaunchedEffect(all, query.isBlank(), byTitle) {
        if (query.isBlank() && !byTitle) return@LaunchedEffect
        val files = withContext(Dispatchers.IO) {
            all.orEmpty().filter { byTitle || it.downloads.isEmpty() }.mapNotNull { it.path?.let(::File) }
                .filter { MediaInfo.peek(it) == null && it.exists() }
        }
        files.forEach { MediaInfo.load(app, it) }
        if (files.isNotEmpty()) titles++
    }
    LaunchedEffect(Unit) { app.changedFiles.collect { titles++ } }
    val today = LocalDate.now()
    val entries = remember(all, folders, query, filter, today, titles) {
        fun tag(e: HistoryEntry) = e.path?.let { MediaInfo.peek(File(it))?.title }
        val list = HistoryList.filter(all ?: return@remember null, filter, folders ?: return@remember null, today, ZoneId.systemDefault())
        HistoryList.sort(HistoryList.search(list, query) { listOf(directory(it).text(ctx), tag(it)) }, filter.sort, filter.reverse) { tag(it) ?: it.title }
    }
    val keys = remember(entries) { entries?.map { it.key } }
    fun selected() = entries.orEmpty().filter { it.key in selection }

    PageFrame(
        stringResource(R.string.tab_history), onBack = null,
        selection = selection.bar(keys) {
            IconButton({ scope.launch { shareFiles(ctx, selected().mapNotNull { it.path?.let(::File) }) } }) { Icon(Icons.Rounded.Share, stringResource(R.string.share)) }
            IconButton({ deleting = selected() }) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete)) }
        },
    ) { pad ->
        val list = rememberLazyListState()
        LazyColumn(Modifier.padding(pad).fillMaxSize().dragSelect(selection, keys.orEmpty(), list), list, contentPadding = PaddingValues(top = Dimens.Inner, bottom = Dimens.Gutter)) {
            item("search") {
                Column(Modifier.padding(horizontal = Dimens.Gutter), verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                    OutlinedTextField(
                        query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = MaterialTheme.shapes.extraLarge,
                        placeholder = { Text(stringResource(R.string.history_search)) }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ChipChoice(
                            listOf(Source.Downloaded to stringResource(R.string.history_downloaded), Source.Played to stringResource(R.string.history_played), null to stringResource(R.string.history_all)), source, { source = it },
                            Modifier.weight(1f),
                        )
                        IconButton({ filtering = true }) {
                            BadgedBox({ if (filter.on) Badge() }) { Icon(Icons.Rounded.FilterList, if (filter.on) stringResource(R.string.filter_on) else stringResource(R.string.filter)) }
                        }
                    }
                }
            }
            if (entries != null && entries.isEmpty()) item("empty") {
                EmptyState(
                    when {
                        !all.isNullOrEmpty() -> stringResource(R.string.no_matches)
                        source == Source.Played -> stringResource(R.string.history_empty_played)
                        source == Source.Downloaded -> stringResource(R.string.history_empty_downloaded)
                        else -> stringResource(R.string.history_empty)
                    },
                    Modifier.padding(horizontal = Dimens.Gutter),
                )
            }
            items(entries.orEmpty(), key = { it.key }) { e -> HistoryRow(e, playing = e.path != null && now.path == e.path, selection) }
        }
    }

    if (filtering) HistoryFilterSheet(filter, folders.orEmpty(), { chosen = it }, onDismiss = { filtering = false })

    if (deleting.isNotEmpty()) DeleteDialog(
        deleting.size, deleting[0].title, onDismiss = { deleting = emptyList() },
        // Not this screen's scope, which ends when it's left and could stop the work halfway.
        onForget = {
            val gone = HistoryList.removal(deleting, source)
            app.appScope.launch { app.db.history().deleteAll(gone.downloads); app.db.plays().deleteFiles(gone.plays) }
            selection.clear()
        },
        onDelete = { app.deleteSongs(deleting.mapNotNull { it.path?.let(::File) }, deleting.flatMap { it.downloads }); selection.clear() },
    )
}

/** A tap plays a song and opens a video, one on the cover plays either in the big player, and a long press selects it. */
@Composable
private fun HistoryRow(e: HistoryEntry, playing: Boolean, selection: Selection<String>) {
    val ctx = LocalContext.current
    val play = rememberPlayFile()
    val file = remember(e.path) { e.path?.let(::File) }
    val exists by produceState(true, file) { value = withContext(Dispatchers.IO) { file?.exists() == true } }
    // The title in the file, as the folder shows it. A download also has one when its file is gone.
    val info = rememberFileInfo(e.path)
    MediaRow(
        e.path, info?.title ?: e.title,
        "${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(e.at))}  ·  ${directory(e).string()}", e.video, playing, selection, e.key,
        onClick = { if (e.video && file != null && exists) openFile(ctx, file) else play(e.path, false) },
        onCover = { play(e.path, true) },
        coverUrl = e.downloads.firstOrNull()?.thumbnail, problem = if (exists) null else stringResource(R.string.file_gone),
    )
}

private fun directory(e: HistoryEntry): UiText =
    e.path?.let { File(it).parent }?.let(Storage::display) ?: UiText.Plain(e.downloads.firstOrNull()?.destinationName.orEmpty())

/** Asks whether to forget [count] entries or delete their files too. [title] is that of the first one. */
@Composable
fun DeleteDialog(count: Int, title: String, onDismiss: () -> Unit, onForget: () -> Unit, onDelete: () -> Unit) {
    val one = count == 1
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (one) stringResource(R.string.delete_file, title) else pluralStringResource(R.plurals.delete_files, count, count)) },
        text = {
            Text(
                if (one) stringResource(R.string.history_delete_file_text)
                else stringResource(R.string.history_delete_files_text),
            )
        },
        confirmButton = { TextButton({ onDelete(); onDismiss() }) { Text(if (one) stringResource(R.string.delete_file_button) else stringResource(R.string.delete_files_button)) } },
        dismissButton = {
            Row {
                TextButton({ onForget(); onDismiss() }) { Text(stringResource(R.string.history_only)) }
                TextButton(onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}
