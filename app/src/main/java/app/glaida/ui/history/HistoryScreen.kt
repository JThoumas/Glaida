package app.glaida.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.glaida.data.MediaInfo
import app.glaida.data.Storage
import app.glaida.data.deleteSongs
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.EmptyState
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.MediaRow
import app.glaida.ui.common.PageFrame
import app.glaida.ui.common.Selection
import app.glaida.ui.common.bar
import app.glaida.ui.common.openFile
import app.glaida.ui.common.rememberSelection
import app.glaida.ui.common.shareFiles
import app.glaida.ui.player.LocalPlayer
import app.glaida.ui.player.rememberPlayFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/** What was downloaded and what was played, latest first. */
@Composable
fun HistoryScreen() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val now by LocalPlayer.current.state.collectAsState()
    // Null while loading.
    val downloads by app.db.history().observeAll().collectAsState(null)
    val plays by app.db.plays().observeAll().collectAsState(null)
    var query by rememberSaveable { mutableStateOf("") }
    var source by rememberSaveable { mutableStateOf<Source?>(null) }
    var video by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var deleting by remember { mutableStateOf<List<HistoryEntry>>(emptyList()) }
    val selection = rememberSelection<String>()

    val all = remember(downloads, plays, source) { HistoryList.entries(downloads ?: return@remember null, plays ?: return@remember null, source) }
    // Songs that weren't downloaded are shown with the title in the file, so a search needs all of those.
    var titles by remember { mutableIntStateOf(0) }
    LaunchedEffect(all, query.isBlank()) {
        if (query.isBlank()) return@LaunchedEffect
        val files = all.orEmpty().filter { it.downloads.isEmpty() }.mapNotNull { it.path?.let(::File) }.filter { MediaInfo.peek(it) == null }
        files.forEach { MediaInfo.load(app, it) }
        if (files.isNotEmpty()) titles++
    }
    val entries = remember(all, query, video, titles) {
        all?.filter { video == null || it.video == video }?.let { list ->
            HistoryList.search(list, query) { e -> listOf(directory(e), e.path?.let { MediaInfo.peek(File(it))?.title }) }
        }
    }
    val keys = remember(entries) { entries?.map { it.key } }
    fun selected() = entries.orEmpty().filter { it.key in selection }

    PageFrame(
        "History", onBack = null,
        selection = selection.bar(keys) {
            IconButton({ scope.launch { shareFiles(ctx, selected().mapNotNull { it.path?.let(::File) }) } }) { Icon(Icons.Rounded.Share, "Share") }
            IconButton({ deleting = selected() }) { Icon(Icons.Rounded.Delete, "Delete") }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(top = Dimens.Inner, bottom = Dimens.Gutter)) {
            item("search") {
                Column(Modifier.padding(horizontal = Dimens.Gutter), verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                    OutlinedTextField(
                        query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = MaterialTheme.shapes.extraLarge,
                        placeholder = { Text("Search history") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    )
                    Filters(source, { source = it }, video, { video = it })
                }
            }
            if (entries != null && entries.isEmpty()) item("empty") {
                EmptyState(
                    when {
                        !all.isNullOrEmpty() -> "No matches."
                        source == Source.Played -> "Nothing here yet. Songs you play show up in this list."
                        source == Source.Downloaded -> "Nothing here yet. Finished downloads show up in this list."
                        else -> "Nothing here yet. What you download or play shows up in this list."
                    },
                    Modifier.padding(horizontal = Dimens.Gutter),
                )
            }
            items(entries.orEmpty(), key = { it.key }) { e -> HistoryRow(e, playing = e.path != null && now.path == e.path, selection) }
        }
    }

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

/** Two pairs of which one each can be on. A tap on the one that's on turns it off. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Filters(source: Source?, onSource: (Source?) -> Unit, video: Boolean?, onVideo: (Boolean?) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.Inner), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(Source.Downloaded to "Downloaded", Source.Played to "Played").forEach { (v, label) ->
            FilterChip(selected = v == source, onClick = { onSource(v.takeIf { it != source }) }, label = { Text(label) })
        }
        listOf(false to "Audio", true to "Video").forEach { (v, label) ->
            FilterChip(selected = v == video, onClick = { onVideo(v.takeIf { it != video }) }, label = { Text(label) })
        }
    }
}

/** A tap plays a song and opens a video, and a long press selects it. */
@Composable
private fun HistoryRow(e: HistoryEntry, playing: Boolean, selection: Selection<String>) {
    val ctx = LocalContext.current
    val play = rememberPlayFile()
    val file = remember(e.path) { e.path?.let(::File) }
    val exists by produceState(true, file) { value = withContext(Dispatchers.IO) { file?.exists() == true } }
    // The title in the file, as the folder shows it. A download also has one when its file is gone.
    val info by produceState(file?.let(MediaInfo::peek), file, exists) { if (file != null && exists) value = MediaInfo.load(ctx, file) }
    MediaRow(
        e.path, info?.title ?: e.title,
        "${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(e.at))}  ·  ${directory(e)}", e.video, playing, selection, e.key,
        onClick = { if (e.video && file != null && exists) openFile(ctx, file) else play(e.path) },
        coverUrl = e.downloads.firstOrNull()?.thumbnail, problem = if (exists) null else "File moved or deleted",
    )
}

private fun directory(e: HistoryEntry): String =
    e.path?.let { File(it).parent }?.let(Storage::display) ?: e.downloads.firstOrNull()?.destinationName.orEmpty()

/** Asks whether to forget [count] entries or delete their files too. [title] is that of the first one. */
@Composable
fun DeleteDialog(count: Int, title: String, onDismiss: () -> Unit, onForget: () -> Unit, onDelete: () -> Unit) {
    val one = count == 1
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (one) "Delete “$title”?" else "Delete $count files?") },
        text = {
            Text(
                if (one) "Remove it from history only, or delete the file from your device too?"
                else "Remove them from history only, or delete the files from your device too?",
            )
        },
        confirmButton = { TextButton({ onDelete(); onDismiss() }) { Text(if (one) "Delete file" else "Delete files") } },
        dismissButton = {
            Row {
                TextButton({ onForget(); onDismiss() }) { Text("History only") }
                TextButton(onDismiss) { Text("Cancel") }
            }
        },
    )
}
