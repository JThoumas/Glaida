package app.glaida.ui.folders

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.MediaFiles
import app.glaida.data.MediaInfo
import app.glaida.data.P
import app.glaida.data.SongOrder
import app.glaida.data.SongSort
import app.glaida.data.SongView
import app.glaida.data.Storage
import app.glaida.data.db.FolderOrder
import app.glaida.data.string
import app.glaida.download.Target
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.EmptyState
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.MediaRow
import app.glaida.ui.common.MediaTile
import app.glaida.ui.common.PageFrame
import app.glaida.ui.common.Selection
import app.glaida.ui.common.TaskCard
import app.glaida.ui.common.bar
import app.glaida.ui.common.dragSelect
import app.glaida.ui.common.formatDuration
import app.glaida.ui.common.keepDrag
import app.glaida.ui.common.openFile
import app.glaida.ui.common.rememberSelection
import app.glaida.ui.player.LocalPlayer
import app.glaida.ui.player.LocalPlayerOpener
import app.glaida.ui.sheet.ConfigureSheet
import app.glaida.ui.sheet.rememberSheetLink
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState

/** The media files in one saved folder (D5). Tapping a file queues the whole folder from there. [onSelecting] says whether any are selected. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderScreen(id: Long, onBack: () -> Unit, onSponsorBlock: () -> Unit, onSelecting: (Boolean) -> Unit) {
    val app = LocalApp.current
    val player = LocalPlayer.current
    val opener = LocalPlayerOpener.current
    val folders by remember { app.db.destinations().observeAll() }.collectAsState(null)
    val folder = folders?.firstOrNull { it.id == id }
    val now by player.state.collectAsState()
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)

    var version by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    // Goes up when a download into this folder ends, so the list picks up its files.
    val finished by remember(id) {
        app.downloads.tasks.map { all -> all.count { t -> !t.active && t.options.folders.any { it.id == id } } }.distinctUntilChanged()
    }.collectAsState(0)
    // Newest first, until they're dismissed, as on Home.
    val tasks by remember(id, folders) {
        val targets = folders.orEmpty().map(::Target)
        app.downloads.tasks.map { all -> all.filter { it.isIn(id, targets) }.reversed() }.distinctUntilChanged()
    }.collectAsState(emptyList())
    // Null while loading.
    val linked by remember(id) { app.db.playlists().observeFor(id) }.collectAsState(null)
    val links = linked.orEmpty()
    var showLinks by rememberSaveable { mutableStateOf(false) }
    var askLink by remember { mutableStateOf(false) }
    val linkSheet = rememberSheetLink()
    val st = LocalSettingsState.current
    // The order made by hand in this folder, if there is one. The list is null while loading.
    val own by remember(id) { app.db.orders().observeAll().map { all -> all.filter { it.destinationId == id } }.distinctUntilChanged() }.collectAsState(null)
    val order = remember(st.snapshot, own, linked) { SongOrder.of(st.snapshot, own?.firstOrNull(), links) }
    val custom = order.sort == SongSort.Custom
    val view = SongView.of(st[P.songView])
    var showView by remember { mutableStateOf(false) }
    val rows = rememberLazyGridState()
    // The order that's on the screen.
    var shown by remember { mutableStateOf<SongOrder?>(null) }
    val loaded by produceState<List<File>?>(null, folder?.path, version, finished, order, own == null || linked == null) {
        val dir = File(folder?.path ?: return@produceState)
        if (own == null || linked == null) return@produceState
        // Reading the tags of a big folder takes a while the first time. Until then the songs are there by name.
        val sorted = (if (value == null) withTimeoutOrNull(300) { order.list(app, dir) } else null) ?: run {
            if (value == null) value = withContext(Dispatchers.IO) { MediaFiles.list(dir) }
            order.list(app, dir)
        }
        // The list would follow the song at the top to its new place. After a drag, it stays where it is.
        val before = shown
        if (before != null && (before.sort != order.sort || before.reverse != order.reverse) && sorted != value) rows.requestScrollToItem(0)
        shown = order
        value = sorted
        refreshing = false
    }
    // As on the screen, which is ahead of the saved order while a song is dragged.
    var files by remember(loaded) { mutableStateOf(loaded) }
    // Not this screen's scope, which ends when it's left.
    fun saveOrder() { files?.let { all -> app.appScope.launch { app.db.orders().update(FolderOrder(id, true, all.map { it.name })) } } }
    // A drag handle keeps the function it got first, and that one would save the order from before the last drag.
    val saveDragged by rememberUpdatedState { saveOrder() }
    fun swap(from: Int, to: Int) { files = files?.toMutableList()?.apply { add(to, removeAt(from)) } }
    val drag = rememberReorderableLazyGridState(rows) { from, to ->
        val a = files.orEmpty().indexOfFirst { it.path == from.key }
        val b = files.orEmpty().indexOfFirst { it.path == to.key }
        if (a >= 0 && b >= 0) swap(a, b)
    }
    // Fill the metadata cache in order, so queued items get titles and art without waiting for each row.
    LaunchedEffect(loaded) { loaded?.forEach { MediaInfo.load(app, it) } }
    // The folder was removed while open.
    LaunchedEffect(folders, folder) { if (folders != null && folder == null) onBack() }

    LaunchedEffect(Unit) { merge<Any>(app.deletedFiles, app.movedFiles, app.changedFiles).collect { version++ } }
    val selection = rememberSelection<String>()
    val paths = remember(loaded) { loaded?.map { it.path } }
    val selecting = selection.active
    DisposableEffect(selecting) { onSelecting(selecting); onDispose { onSelecting(false) } }
    // The buttons that come up at the bottom would cover a file that was held there.
    // Looked up right away, because it isn't in the list's layout anymore once they're there.
    val heldRow = remember(selecting) {
        if (!selecting) null else Snapshot.withoutReadObservation { rows.layoutInfo.visibleItemsInfo.firstOrNull { it.key in selection.keys } }
    }
    LaunchedEffect(selecting) {
        val row = heldRow ?: return@LaunchedEffect
        repeat(3) { withFrameNanos {} }
        val hidden = row.offset.y + row.size.height - rows.layoutInfo.viewportEndOffset
        if (hidden > 0) rows.animateScrollBy(hidden.toFloat())
    }

    PageFrame(
        folder?.name.orEmpty(), onBack,
        actions = {
            if (links.isNotEmpty()) SyncButton(links, tasks)
            // With nothing to list yet, it goes straight to linking one.
            IconButton({ if (links.isEmpty()) askLink = true else showLinks = true }, enabled = linked != null) {
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, if (links.isEmpty()) stringResource(R.string.link_playlist) else stringResource(R.string.linked_playlists))
            }
            IconButton({ showView = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.view_options)) }
        },
        selection = selection.bar(
            paths, panel = { SelectionPanel(files.orEmpty().filter { it.path in selection }, now.path, onDone = selection::clear) },
        ),
        compact = st[P.compactHeader],
    ) { pad ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { refreshing = true; version++ },
            modifier = Modifier.padding(pad).fillMaxSize(),
        ) {
            val list = files
            val wide: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
            // Rows go from edge to edge. Tiles have some space of their own around the cover.
            val side = if (view.grid) Dimens.Gap else 0.dp
            val space = if (view.grid) 4.dp else 0.dp
            val gutter = Dimens.Gutter - side
            LazyVerticalGrid(
                when (view) {
                    SongView.Grid -> GridCells.Adaptive(150.dp)
                    SongView.SmallGrid -> GridCells.Adaptive(100.dp)
                    else -> GridCells.Fixed(1)
                },
                Modifier.fillMaxSize().dragSelect(selection, remember(list) { list.orEmpty().map { it.path } }, rows, side), rows, contentPadding = PaddingValues(start = side, end = side, bottom = Dimens.Gutter),
                horizontalArrangement = Arrangement.spacedBy(space), verticalArrangement = Arrangement.spacedBy(space),
            ) {
                item(span = wide) {
                    Text(
                        folder?.let { Storage.display(it.path).string() + (list?.let { l -> "  ·  " + pluralStringResource(R.plurals.files, l.size, l.size) } ?: "") }.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = gutter, vertical = Dimens.Inner),
                    )
                }
                items(tasks, key = { "task-${it.id}" }, span = { wide() }) {
                    Box(Modifier.padding(horizontal = gutter, vertical = 4.dp)) { TaskCard(it) }
                }
                if (list != null && list.isEmpty()) item(span = wide) {
                    Column(Modifier.padding(horizontal = gutter)) {
                        EmptyState(stringResource(R.string.folder_empty), icon = Icons.Rounded.Folder)
                    }
                }
                itemsIndexed(list.orEmpty(), key = { _, f -> f.path }) { i, f ->
                    ReorderableItem(drag, key = f.path, animateItemModifier = if (custom) Modifier.animateItem() else Modifier) { dragging ->
                        Song(
                            f, view, st[P.titlesOnly], playing = now.path == f.path, selection,
                            onClick = { player.playFolder(list.orEmpty(), i) },
                            onCover = { opener.open(f.path) { player.playFolder(list.orEmpty(), i) } },
                            lifted = dragging,
                            handle = if (custom && selecting) Modifier.keepDrag().draggableHandle(onDragStopped = { saveDragged() }) else null,
                            actions = if (!custom) emptyList() else listOfNotNull(
                                if (i > 0) CustomAccessibilityAction(moveUp) { swap(i, i - 1); saveOrder(); true } else null,
                                if (i < list.orEmpty().lastIndex) CustomAccessibilityAction(moveDown) { swap(i, i + 1); saveOrder(); true } else null,
                            ),
                        )
                    }
                }
            }
        }
    }

    if (showView) FolderViewSheet(
        order,
        onSort = { sort ->
            if (sort != SongSort.Custom) st.set(P.songSort, sort.id)
            files?.let { all ->
                app.appScope.launch { app.db.orders().run { if (sort == SongSort.Custom) activate(id, all.map { it.name }) else setActive(id, false) } }
            }
        },
        onDismiss = { showView = false },
    )
    // Closes once the last one is unlinked, and stays closed when another is linked.
    LaunchedEffect(linked?.isEmpty()) { if (linked?.isEmpty() == true) showLinks = false }
    if (showLinks && links.isNotEmpty()) LinkedPlaylistsSheet(
        links, tasks, onLink = { showLinks = false; askLink = true }, onSponsorBlock, onDismiss = { showLinks = false },
    )
    if (askLink) LinkDialog(onDismiss = { askLink = false }, onLink = { askLink = false; linkSheet.open(it) })
    // Once the folder has loaded, because the sheet only looks at it when it opens.
    if (folder != null) linkSheet.url?.let { url ->
        ConfigureSheet(url, onDismiss = linkSheet::close, onQueued = linkSheet::close, folder = folder, onStarted = { linkSheet.started = true })
    }
}

/** One file, as [view] shows it. With [titleOnly] nothing is below the title. With a [handle] it can be dragged by that. */
@Composable
private fun Song(
    f: File, view: SongView, titleOnly: Boolean, playing: Boolean, selection: Selection<String>, onClick: () -> Unit, onCover: () -> Unit,
    lifted: Boolean, handle: Modifier?, actions: List<CustomAccessibilityAction>,
) {
    val ctx = LocalContext.current
    val info by produceState(MediaInfo.peek(f), f, MediaInfo.version(f.path)) { value = MediaInfo.load(ctx, f) }
    val video = MediaFiles.isVideo(f.name)
    val title = info?.title ?: MediaFiles.baseName(f.name)
    val parts = listOfNotNull(info?.artist, info?.durationMs?.takeIf { it > 0 }?.let { formatDuration(it / 1000) }, stringResource(R.string.video).takeIf { video })
    val line = if (titleOnly) null else parts.joinToString("  ·  ").ifEmpty { null }
    val open = @Composable { Icon(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.open_in_video_player)) }
    // A button, because it keeps the press to itself. TalkBack has the song's "Move up" and "Move down" instead.
    val grip = handle?.clearAndSetSemantics {}
    val gripIcon = @Composable { Icon(Icons.Rounded.DragHandle, null) }
    if (view.grid) MediaTile(
        f.path, title, line, video, playing, selection, f.path, onClick, onCover, small = view == SongView.SmallGrid, lifted, actions,
        button = when {
            grip != null -> { { FilledTonalIconButton({}, grip) { gripIcon() } } }
            video && !selection.active -> { { FilledTonalIconButton({ openFile(ctx, f) }) { open() } } }
            else -> null
        },
    ) else MediaRow(
        f.path, title, line, video, playing, selection, f.path, onClick, onCover, view = view, lifted = lifted, actions = actions,
        trailing = when {
            grip != null -> { { IconButton({}, grip) { gripIcon() } } }
            video -> { { IconButton({ openFile(ctx, f) }, enabled = !selection.active) { open() } } }
            else -> null
        },
    )
}
