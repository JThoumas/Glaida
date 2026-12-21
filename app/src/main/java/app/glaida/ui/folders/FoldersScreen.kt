package app.glaida.ui.folders

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.glaida.data.P
import app.glaida.data.Storage
import app.glaida.data.db.Destination
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.PageScaffold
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
fun FoldersScreen() {
    val app = LocalApp.current
    val st = LocalSettingsState.current
    val scope = rememberCoroutineScope()
    val folders by app.db.destinations().observeAll().collectAsState(emptyList())
    var editing by remember { mutableStateOf<Destination?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Destination?>(null) }
    var access by remember { mutableStateOf(Storage.hasAllFilesAccess()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access = Storage.hasAllFilesAccess() }
    val ctx = LocalContext.current

    PageScaffold("Folders", onBack = null) {
        if (!access) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), shape = MaterialTheme.shapes.extraLarge) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Warning, null)
                        Text("All files access needed", style = MaterialTheme.typography.titleMedium)
                    }
                    Text("Glaida writes straight into the folders you pick (for example the ones Poweramp scans). Android needs you to allow “All files access” once.")
                    Button({
                        ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                    }) { Text("Grant access") }
                }
            }
        }
        Text(
            "Pick where each download goes. Saved folders appear as one-tap choices before every download, so there's no digging through settings.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        folders.forEachIndexed { i, d ->
            val exists = remember(d.path, access) { File(d.path).isDirectory }
            val isAudioDefault = st[P.lastAudioDestination] == d.id
            val isVideoDefault = st[P.lastVideoDestination] == d.id
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(
                            when (d.kind) { "audio" -> Icons.Rounded.Headphones; "video" -> Icons.Rounded.Movie; else -> Icons.Rounded.Folder },
                            null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(d.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                Storage.display(d.path) + if (!exists) " · will be created" else "",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (d.kind != "video") AssistChip(
                            onClick = { st.set(P.lastAudioDestination, d.id) },
                            label = { Text(if (isAudioDefault) "Audio default" else "Set audio default") },
                            leadingIcon = { Icon(if (isAudioDefault) Icons.Rounded.Star else Icons.Rounded.StarBorder, null, Modifier.size(18.dp)) },
                        )
                        if (d.kind != "audio") AssistChip(
                            onClick = { st.set(P.lastVideoDestination, d.id) },
                            label = { Text(if (isVideoDefault) "Video default" else "Set video default") },
                            leadingIcon = { Icon(if (isVideoDefault) Icons.Rounded.Star else Icons.Rounded.StarBorder, null, Modifier.size(18.dp)) },
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        IconButton({ move(app, folders, i, -1, scope) }, enabled = i > 0) { Icon(Icons.Rounded.ArrowUpward, "Move up") }
                        IconButton({ move(app, folders, i, 1, scope) }, enabled = i < folders.lastIndex) { Icon(Icons.Rounded.ArrowDownward, "Move down") }
                        IconButton({ editing = d }) { Icon(Icons.Rounded.Edit, "Edit") }
                        IconButton({ deleting = d }) { Icon(Icons.Rounded.Delete, "Remove") }
                    }
                }
            }
        }

        if (folders.size < 3) {
            Text("Quick add", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                starterFolders.filter { s -> folders.none { it.path == Storage.resolve(s.second) } }.forEach { (n, p, k) ->
                    AssistChip(
                        onClick = {
                            scope.launch {
                                val dao = app.db.destinations()
                                dao.insert(Destination(name = n, path = Storage.resolve(p), kind = k, sortOrder = dao.nextOrder()))
                                if (access) Storage.ensureDir(Storage.resolve(p))
                            }
                        },
                        label = { Text("$n  ·  $p") },
                    )
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { creating = true },
            icon = { Icon(Icons.Rounded.Add, null) }, text = { Text("Add folder") },
        )
    }

    if (creating || editing != null) {
        FolderDialog(
            initial = editing, onDismiss = { creating = false; editing = null },
            onSave = { d ->
                scope.launch {
                    val dao = app.db.destinations()
                    if (d.id == 0L) dao.insert(d.copy(sortOrder = dao.nextOrder())) else dao.update(d)
                    if (access) Storage.ensureDir(d.path)
                }
                creating = false; editing = null
            },
        )
    }
    deleting?.let { d ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Remove “${d.name}”?") },
            text = { Text("This only removes the shortcut. Files already in ${Storage.display(d.path)} are kept.") },
            confirmButton = { TextButton({ scope.launch { app.db.destinations().delete(d) }; deleting = null }) { Text("Remove") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
        )
    }
}

private fun move(app: app.glaida.GlaidaApp, list: List<Destination>, from: Int, delta: Int, scope: kotlinx.coroutines.CoroutineScope) {
    val to = from + delta
    if (to !in list.indices) return
    val m = list.toMutableList()
    val item = m.removeAt(from); m.add(to, item)
    scope.launch { app.db.destinations().updateAll(m.mapIndexed { i, d -> d.copy(sortOrder = i) }) }
}
