package app.glaida.ui.folders

import android.content.ActivityNotFoundException
import android.content.Intent
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.glaida.data.MediaFiles
import app.glaida.data.MediaInfo
import app.glaida.data.Storage
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.EmptyState
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.TaskCard
import app.glaida.ui.common.formatDuration
import app.glaida.ui.player.Artwork
import app.glaida.ui.player.LocalPlayer
import app.glaida.ui.sheet.ConfigureSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File

/** The media files in one saved folder (D5). Tapping a file queues the whole folder from there. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderScreen(id: Long, onBack: () -> Unit) {
    val app = LocalApp.current
    val player = LocalPlayer.current
    val folders by app.db.destinations().observeAll().collectAsState(null)
    val folder = folders?.firstOrNull { it.id == id }
    val now by player.state.collectAsState()

    var version by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    // Goes up when a download into this folder ends, so the list picks up its files.
    val finished by remember(id) {
        app.downloads.tasks.map { all -> all.count { it.options.destinationId == id && !it.active } }.distinctUntilChanged()
    }.collectAsState(0)
    // Newest first, until they're dismissed, as on Home.
    val tasks by remember(id) {
        app.downloads.tasks.map { all -> all.filter { it.options.destinationId == id }.reversed() }.distinctUntilChanged()
    }.collectAsState(emptyList())
    val links by remember(id) { app.db.playlists().observeFor(id) }.collectAsState(emptyList())
    var showLinks by remember { mutableStateOf(false) }
    var askLink by remember { mutableStateOf(false) }
    var linkUrl by remember { mutableStateOf<String?>(null) }
    val files by produceState<List<File>?>(null, folder?.path, version, finished) {
        val path = folder?.path ?: return@produceState
        value = withContext(Dispatchers.IO) { MediaFiles.list(File(path)) }
        refreshing = false
    }
    // Fill the metadata cache in order, so queued items get titles and art without waiting for each row.
    LaunchedEffect(files) { files?.forEach { MediaInfo.load(app, it) } }
    // The folder was removed while open.
    LaunchedEffect(folders, folder) { if (folders != null && folder == null) onBack() }

    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            MediumTopAppBar(
                title = { Text(folder?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                actions = {
                    if (links.isNotEmpty()) {
                        SyncButton(links, tasks)
                        IconButton({ showLinks = true }) { Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Linked playlists") }
                    }
                    IconButton({ askLink = true }) { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, "Link playlist") }
                },
                scrollBehavior = scroll,
            )
        },
    ) { pad ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { refreshing = true; version++ },
            modifier = Modifier.padding(pad).fillMaxSize(),
        ) {
            val list = files
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Dimens.Gutter)) {
                item {
                    Text(
                        folder?.let { Storage.display(it.path) + (list?.let { l -> "  ·  " + count(l.size) } ?: "") }.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Dimens.Gutter, vertical = Dimens.Inner),
                    )
                }
                items(tasks, key = { "task-${it.id}" }) {
                    Box(Modifier.padding(horizontal = Dimens.Gutter, vertical = 4.dp)) { TaskCard(it) }
                }
                if (list != null && list.isEmpty()) item {
                    Column(Modifier.padding(horizontal = Dimens.Gutter)) {
                        EmptyState("No audio or video files here yet.", icon = Icons.Rounded.Folder)
                    }
                }
                itemsIndexed(list.orEmpty(), key = { _, f -> f.path }) { i, f ->
                    FileRow(f, playing = now.path == f.path, onClick = { player.playFolder(list.orEmpty(), i) })
                }
            }
        }
    }

    // Closes once the last one is unlinked, and stays closed when another is linked.
    LaunchedEffect(links.isEmpty()) { if (links.isEmpty()) showLinks = false }
    if (showLinks && links.isNotEmpty()) LinkedPlaylistsSheet(links, tasks, onDismiss = { showLinks = false })
    if (askLink) LinkDialog(onDismiss = { askLink = false }, onLink = { askLink = false; linkUrl = it })
    linkUrl?.let { url -> ConfigureSheet(url, onDismiss = { linkUrl = null }, onQueued = { linkUrl = null }, folder = folder) }
}

private fun count(n: Int) = "$n file${if (n == 1) "" else "s"}"

@Composable
private fun FileRow(f: File, playing: Boolean, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val info by produceState(MediaInfo.peek(f), f) { value = MediaInfo.load(ctx, f) }
    val video = MediaFiles.isVideo(f.name)
    val accent = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    ListItem(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        leadingContent = { Artwork(f.path, 48.dp, fallback = if (video) Icons.Rounded.Movie else Icons.Rounded.MusicNote) },
        headlineContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (playing) Icon(Icons.Rounded.GraphicEq, "Now playing", tint = accent)
                Text(info?.title ?: MediaFiles.baseName(f.name), color = accent, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        },
        supportingContent = {
            val parts = listOfNotNull(info?.artist, info?.durationMs?.takeIf { it > 0 }?.let { formatDuration(it / 1000) }, "Video".takeIf { video })
            if (parts.isNotEmpty()) Text(parts.joinToString("  ·  "), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = if (video) {
            { IconButton({ openExternally(ctx, f) }) { Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Open in video player") } }
        } else null,
    )
}

private fun openExternally(ctx: android.content.Context, f: File) {
    val uri = runCatching { FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f) }.getOrNull() ?: return
    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "video/*"
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(ctx, "No app can play this video", Toast.LENGTH_SHORT).show()
    }
}
