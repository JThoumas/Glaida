package app.glaida.ui.folders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.FolderMove
import app.glaida.data.Folders
import app.glaida.data.P
import app.glaida.data.Storage
import app.glaida.data.UiText
import app.glaida.data.db.Destination
import app.glaida.data.fileWork
import app.glaida.data.string
import app.glaida.ui.common.ContentCard
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.EmptyState
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.PageFrame
import app.glaida.ui.common.SectionHeader
import app.glaida.ui.common.StorageAccess
import app.glaida.ui.common.bar
import app.glaida.ui.common.dragSelect
import app.glaida.ui.common.keepDrag
import app.glaida.ui.common.rememberSelection
import app.glaida.ui.common.rememberStorageAccess
import app.glaida.ui.common.selectable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import java.io.File

/** Starter folders offered during onboarding and when the list is empty. */
val starterFolders = listOf(
    Triple("Music", "Music", "audio"),
    Triple("Podcasts", "Music/Podcasts", "audio"),
    Triple("Audiobooks", "Audiobooks", "audio"),
    Triple("Movies", "Movies", "video"),
    Triple("Videos", "Movies/Glaida", "video"),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FoldersScreen(onOpen: (Long) -> Unit) {
    val app = LocalApp.current
    val st = LocalSettingsState.current
    val scope = rememberCoroutineScope()
    // Null while loading.
    val saved by app.db.destinations().observeAll().collectAsState(null)
    // The order on screen, which is ahead of the saved one while a folder is dragged.
    var folders by remember(saved) { mutableStateOf(saved.orEmpty()) }
    var editing by remember { mutableStateOf<Destination?>(null) }
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val storage = rememberStorageAccess()
    val access = storage.granted
    var dirsVersion by remember { mutableIntStateOf(0) }
    var pendingMove by remember { mutableStateOf<Pair<Destination, FolderMove.Plan>?>(null) }
    val selection = rememberSelection<Long>()
    val selected = folders.filter { it.id in selection }
    val grid = st[P.foldersGrid]
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)
    LaunchedEffect(Unit) { merge<Any>(app.deletedFiles, app.movedFiles).collect { dirsVersion++ } }

    /** Saves [d]; false (with a toast) when another folder took the path in the meantime. */
    suspend fun save(d: Destination): Boolean {
        if (Folders.save(app.db, app.settings, d) is Folders.SaveResult.DuplicatePath) {
            android.widget.Toast.makeText(app, UiText(R.string.folder_already_saved).text(app), android.widget.Toast.LENGTH_SHORT).show()
            return false
        }
        if (access) { withContext(Dispatchers.IO) { Storage.ensureDir(d.path) }; dirsVersion++ }
        return true
    }

    fun move(id: Long, delta: Int): Boolean { scope.launch { app.db.destinations().move(id, delta) }; return true }

    val gridState = rememberLazyGridState()
    val drag = rememberReorderableLazyGridState(gridState) { from, to ->
        val a = folders.indexOfFirst { it.id == from.key }
        val b = folders.indexOfFirst { it.id == to.key }
        if (a >= 0 && b >= 0) folders = folders.toMutableList().apply { add(b, removeAt(a)) }
    }
    // A drag handle keeps the function it got first, and that one would save the order from before the last drag.
    val saveOrder by rememberUpdatedState { val ids = folders.map { it.id }; scope.launch { app.db.destinations().reorder(ids) } }
    val wide: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }

    PageFrame(
        stringResource(R.string.tab_folders), onBack = null,
        actions = {
            IconButton({ st.set(P.foldersGrid, !grid) }) {
                if (grid) Icon(Icons.AutoMirrored.Rounded.ViewList, stringResource(R.string.show_as_list)) else Icon(Icons.Rounded.GridView, stringResource(R.string.show_as_grid))
            }
        },
        selection = selection.bar(remember(saved) { saved?.map { it.id } }) {
            IconButton({ if (selected.size == 1) editing = selected[0] else renaming = true }) {
                Icon(Icons.Rounded.Edit, if (selected.size == 1) stringResource(R.string.edit) else stringResource(R.string.rename))
            }
            IconButton({ removing = true }) { Icon(Icons.Rounded.Delete, stringResource(R.string.remove)) }
        },
    ) { pad ->
        LazyVerticalGrid(
            if (grid) GridCells.Adaptive(150.dp) else GridCells.Fixed(1),
            Modifier.padding(pad).fillMaxSize().dragSelect(selection, remember(folders) { folders.map { it.id } }, gridState, Dimens.Gutter), gridState,
            contentPadding = PaddingValues(Dimens.Gutter, Dimens.Inner, Dimens.Gutter, Dimens.Gutter),
            horizontalArrangement = Arrangement.spacedBy(Dimens.Gap), verticalArrangement = Arrangement.spacedBy(Dimens.Gap),
        ) {
            if (!access) item("access", wide) {
                ContentCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                        Icon(Icons.Rounded.Warning, null)
                        Text(stringResource(StorageAccess.required), style = MaterialTheme.typography.titleMedium)
                    }
                    Text(stringResource(StorageAccess.why))
                    Button(storage.request) { Text(stringResource(R.string.grant_access)) }
                }
            }
            item("intro", wide) {
                Text(
                    stringResource(R.string.folders_intro),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (saved?.isEmpty() == true) item("empty", wide) {
                EmptyState(stringResource(R.string.no_folders), icon = Icons.Rounded.Folder)
            }

            itemsIndexed(folders, key = { _, d -> d.id }) { i, d ->
                ReorderableItem(drag, key = d.id) { dragging ->
                    FolderCard(
                        d, grid, selected = d.id in selection, lifted = dragging, version = access to dirsVersion,
                        modifier = Modifier.clip(MaterialTheme.shapes.extraLarge).selectable(selection, d.id) { onOpen(d.id) }.semantics {
                            customActions = listOfNotNull(
                                if (i > 0) CustomAccessibilityAction(moveUp) { move(d.id, -1) } else null,
                                if (i < folders.lastIndex) CustomAccessibilityAction(moveDown) { move(d.id, 1) } else null,
                            )
                        },
                        handle = if (selection.active) Modifier.keepDrag().draggableHandle(
                            onDragStopped = { saveOrder() },
                        ) else null,
                    )
                }
            }

            if (saved != null && folders.size < 3) item("quick", wide) {
                Column {
                    SectionHeader(stringResource(R.string.quick_add))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                        starterFolders.filter { s -> folders.none { it.path == Storage.resolve(s.second) } }.forEach { (n, p, k) ->
                            AssistChip(
                                onClick = {
                                    scope.launch {
                                        val dao = app.db.destinations()
                                        dao.insert(Destination(name = n, path = Storage.resolve(p), kind = k, sortOrder = dao.nextOrder()))
                                        if (access) { withContext(Dispatchers.IO) { Storage.ensureDir(Storage.resolve(p)) }; dirsVersion++ }
                                    }
                                },
                                label = { Text("$n  ·  $p") },
                            )
                        }
                    }
                }
            }
            item("add", wide) {
                FilledTonalButton(
                    onClick = { creating = true },
                    modifier = Modifier.fillMaxWidth().height(Dimens.ActionHeight),
                ) {
                    Icon(Icons.Rounded.Add, null)
                    Spacer(Modifier.width(Dimens.Inner))
                    Text(stringResource(R.string.add_folder))
                }
            }
        }
    }

    if (creating || editing != null) {
        val old = editing
        FolderDialog(
            initial = old,
            taken = folders.filter { it.id != old?.id }.associate { it.path to it.name },
            onDismiss = { creating = false; editing = null },
            onSave = { d ->
                scope.launch {
                    // A new path for a folder that holds files: offer to bring them along (D7).
                    if (old != null && old.path != d.path && access) {
                        val others = folders.filter { it.id != d.id }.map { it.path }.toSet()
                        val plan = withContext(Dispatchers.IO) { FolderMove.scan(old.path, d.path, others) }
                        if (!plan.isEmpty) { pendingMove = d to plan; return@launch }
                    }
                    save(d)
                }
                creating = false; editing = null
                selection.clear()
            },
        )
    }
    pendingMove?.let { (d, plan) ->
        AlertDialog(
            onDismissRequest = { pendingMove = null },
            title = { Text(stringResource(R.string.move_files_title)) },
            text = { Text(moveQuestion(plan).string()) },
            confirmButton = {
                TextButton({
                    pendingMove = null
                    scope.launch { if (save(d)) moveFiles(app, plan) }
                }) { Text(stringResource(R.string.move)) }
            },
            dismissButton = {
                TextButton({ pendingMove = null; scope.launch { save(d) } }) { Text(stringResource(R.string.do_not_move)) }
            },
        )
    }
    if (renaming) RenameFoldersDialog(
        selected, folders.filter { it.id !in selection }.map { it.name }, onDismiss = { renaming = false },
        onRename = { names -> scope.launch { app.db.destinations().rename(names) }; renaming = false; selection.clear() },
    )
    if (removing) RemoveFoldersDialog(
        selected, onDismiss = { removing = false },
        onRemove = { files -> app.removeFolders(selected, files); removing = false; selection.clear() },
    )
}

internal fun moveQuestion(plan: FolderMove.Plan): UiText {
    val files = UiText.count(R.plurals.files, plan.files)
    val folders = UiText.count(R.plurals.folders, plan.folders)
    val what = if (plan.folders == 0) files else if (plan.files == 0) folders else UiText(R.string.files_and_folders, files, folders)
    return UiText.Joined(
        listOfNotNull(
            UiText(R.string.move_files_text, what, Storage.display(plan.from), Storage.display(plan.to)),
            if (plan.kept.isEmpty()) null else UiText(if (plan.kept.size == 1) R.string.folder_stays else R.string.folders_stay, UiText.Names(plan.kept)),
        ),
        "\n\n",
    )
}

/**
 * Moves the files in the app scope, so leaving the screen doesn't stop it halfway, then fixes history paths
 * and tells the media store about the old and new places.
 */
private fun moveFiles(app: app.glaida.GlaidaApp, plan: FolderMove.Plan) {
    android.widget.Toast.makeText(app, UiText(R.string.moving_files).text(app), android.widget.Toast.LENGTH_SHORT).show()
    app.appScope.launch {
        val result = fileWork.withLock {
            withContext(Dispatchers.IO) { FolderMove.run(plan) }.also { result ->
                Folders.relinkHistory(app.db, result.moved)
                withContext(Dispatchers.IO) {
                    val moved = result.moved.flatMap { m ->
                        if (!m.isDir) listOf(m.from to m.to)
                        else File(m.to).walk().filter { it.isFile }.map { f -> m.from + f.path.removePrefix(m.to) to f.path }.toList()
                    }
                    app.downloads.moved(moved.toMap())
                    val paths = moved.flatMap { it.toList() }
                    if (paths.isNotEmpty()) android.media.MediaScannerConnection.scanFile(app, paths.toTypedArray(), null, null)
                }
            }
        }
        val from = Storage.display(plan.from)
        val msg = if (result.failed.isEmpty()) UiText.count(R.plurals.moved_items, result.moved.size, Storage.display(plan.to))
        else UiText(R.string.moved_some_items, result.moved.size, result.total, from)
        val left = if (result.leftover.isEmpty()) null else UiText(R.string.copies_left, from)
        val text = UiText.joined(msg, left, separator = if (result.failed.isEmpty()) ". " else " ")!!.text(app)
        withContext(Dispatchers.Main) { android.widget.Toast.makeText(app, text, android.widget.Toast.LENGTH_LONG).show() }
    }
}
