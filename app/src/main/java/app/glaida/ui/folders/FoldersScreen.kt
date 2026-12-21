package app.glaida.ui.folders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Movie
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.glaida.data.FolderMove
import app.glaida.data.Folders
import app.glaida.data.MediaFiles
import app.glaida.data.MediaInfo
import app.glaida.data.Storage
import app.glaida.data.db.Destination
import app.glaida.ui.common.ContentCard
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.EmptyState
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.SectionHeader
import app.glaida.ui.common.PageScaffold
import app.glaida.ui.common.StorageAccess
import app.glaida.ui.common.rememberStorageAccess
import app.glaida.ui.player.Artwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.File

/** Starter folders offered during onboarding and when the list is empty. */
val starterFolders = listOf(
    Triple("Music", "Music", "audio"),
    Triple("Podcasts", "Music/Podcasts", "audio"),
    Triple("Audiobooks", "Audiobooks", "audio"),
    Triple("Movies", "Movies", "video"),
    Triple("Videos", "Movies/Glaida", "video"),
)

@Composable
fun FoldersScreen(onOpen: (Long) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val folders by app.db.destinations().observeAll().collectAsState(emptyList())
    var editing by remember { mutableStateOf<Destination?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Destination?>(null) }
    val storage = rememberStorageAccess()
    val access = storage.granted
    var dirsVersion by remember { mutableIntStateOf(0) }
    var pendingMove by remember { mutableStateOf<Pair<Destination, FolderMove.Plan>?>(null) }

    /** Saves [d]; false (with a toast) when another folder took the path in the meantime. */
    suspend fun save(d: Destination): Boolean {
        if (Folders.save(app.db, app.settings, d) is Folders.SaveResult.DuplicatePath) {
            android.widget.Toast.makeText(app, "That folder is already saved", android.widget.Toast.LENGTH_SHORT).show()
            return false
        }
        if (access) { withContext(Dispatchers.IO) { Storage.ensureDir(d.path) }; dirsVersion++ }
        return true
    }

    PageScaffold("Folders", onBack = null) {
        if (!access) {
            ContentCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                    Icon(Icons.Rounded.Warning, null)
                    Text("${StorageAccess.title} required", style = MaterialTheme.typography.titleMedium)
                }
                Text("Glaida needs ${StorageAccess.title.lowercase()} to save downloads to the folders you choose.")
                Button(storage.request) { Text("Grant access") }
            }
        }
        Text(
            "Folders you save here show up as choices when you download.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (folders.isEmpty()) EmptyState("No folders yet. Add one, or pick a quick start below.", icon = Icons.Rounded.Folder)

        folders.forEachIndexed { i, d ->
            val exists by produceState(true, d.path, access, dirsVersion) { value = withContext(Dispatchers.IO) { File(d.path).isDirectory } }
            // The card shows the art of the folder's first file, if it has any (D5).
            val first by produceState<File?>(null, d.path, access, dirsVersion) {
                value = withContext(Dispatchers.IO) { MediaFiles.list(File(d.path)).firstOrNull() }
            }
            val firstArt by produceState<File?>(null, first) { value = first?.let { MediaInfo.load(app, it).art } }
            ContentCard(onClick = { onOpen(d.id) }) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                        val icon = when (d.kind) { "audio" -> Icons.Rounded.Headphones; "video" -> Icons.Rounded.Movie; else -> Icons.Rounded.Folder }
                        if (firstArt != null) Artwork(first?.path, 48.dp, fallback = icon)
                        else Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(d.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                Storage.display(d.path) + if (!exists) " · will be created" else "",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        IconButton({ scope.launch { app.db.destinations().move(d.id, -1) } }, enabled = i > 0) { Icon(Icons.Rounded.ArrowUpward, "Move up") }
                        IconButton({ scope.launch { app.db.destinations().move(d.id, 1) } }, enabled = i < folders.lastIndex) { Icon(Icons.Rounded.ArrowDownward, "Move down") }
                        IconButton({ editing = d }) { Icon(Icons.Rounded.Edit, "Edit") }
                        IconButton({ deleting = d }) { Icon(Icons.Rounded.Delete, "Remove") }
                    }
                }
            }
        }

        if (folders.size < 3) {
            SectionHeader("Quick add")
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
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

        FilledTonalButton(
            onClick = { creating = true },
            modifier = Modifier.fillMaxWidth().height(Dimens.ActionHeight),
        ) {
            Icon(Icons.Rounded.Add, null)
            Spacer(Modifier.width(Dimens.Inner))
            Text("Add folder")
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
            },
        )
    }
    pendingMove?.let { (d, plan) ->
        AlertDialog(
            onDismissRequest = { pendingMove = null },
            title = { Text("Move files to the new folder?") },
            text = { Text(moveQuestion(plan)) },
            confirmButton = {
                TextButton({
                    pendingMove = null
                    scope.launch { if (save(d)) moveFiles(app, plan) }
                }) { Text("Move") }
            },
            dismissButton = {
                TextButton({ pendingMove = null; scope.launch { save(d) } }) { Text("Don't move") }
            },
        )
    }
    deleting?.let { d ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Remove “${d.name}”?") },
            text = { Text("This only removes the shortcut. Files already in ${Storage.display(d.path)} are kept.") },
            confirmButton = { TextButton({ scope.launch { Folders.remove(app.db, app.settings, d) }; deleting = null }) { Text("Remove") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
        )
    }
}

private fun count(n: Int, one: String) = "$n $one${if (n == 1) "" else "s"}"

private fun moveQuestion(plan: FolderMove.Plan): String {
    val what = listOfNotNull(
        count(plan.files, "file").takeIf { plan.files > 0 },
        count(plan.folders, "folder").takeIf { plan.folders > 0 },
    ).joinToString(" and ")
    val kept = if (plan.kept.isEmpty()) "" else
        "\n\n${plan.kept.joinToString(", ")} stay${if (plan.kept.size == 1) "s" else ""} where ${if (plan.kept.size == 1) "it is" else "they are"}, because ${if (plan.kept.size == 1) "it holds" else "they hold"} a saved folder."
    return "Move $what from ${Storage.display(plan.from)} to ${Storage.display(plan.to)}? " +
        "If you don't, the folder just points at the new place and the files stay where they are.$kept"
}

/**
 * Moves the files in the app scope, so leaving the screen doesn't stop it halfway, then fixes history paths
 * and tells the media store about the old and new places.
 */
private fun moveFiles(app: app.glaida.GlaidaApp, plan: FolderMove.Plan) {
    android.widget.Toast.makeText(app, "Moving files…", android.widget.Toast.LENGTH_SHORT).show()
    app.appScope.launch {
        val result = withContext(Dispatchers.IO) { FolderMove.run(plan) }
        Folders.relinkHistory(app.db, result.moved)
        withContext(Dispatchers.IO) {
            val paths = result.moved.flatMap { m ->
                if (!m.isDir) listOf(m.from, m.to)
                else File(m.to).walk().filter { it.isFile }.flatMap { f -> sequenceOf(m.from + f.path.removePrefix(m.to), f.path) }.toList()
            }
            if (paths.isNotEmpty()) android.media.MediaScannerConnection.scanFile(app, paths.toTypedArray(), null, null)
        }
        val msg = if (result.failed.isEmpty()) "Moved ${count(result.moved.size, "item")} to ${Storage.display(plan.to)}"
        else "Moved ${result.moved.size} of ${result.total}. The rest are still in ${Storage.display(plan.from)}."
        val left = if (result.leftover.isEmpty()) "" else
            " Some originals couldn't be deleted, so copies are left in ${Storage.display(plan.from)}."
        val text = msg + left
        withContext(Dispatchers.Main) { android.widget.Toast.makeText(app, text, android.widget.Toast.LENGTH_LONG).show() }
    }
}
