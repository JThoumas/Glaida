package app.glaida.ui.home

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.Folders
import app.glaida.data.P
import app.glaida.data.Storage
import app.glaida.data.UiText
import app.glaida.data.db.Destination
import app.glaida.data.db.HistoryItem
import app.glaida.data.deleteSongs
import app.glaida.data.string
import app.glaida.download.DownloadOptions
import app.glaida.download.Target
import app.glaida.download.TaskState
import app.glaida.ui.common.AppUpdateCard
import app.glaida.ui.common.ContentCard
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.GroupCard
import app.glaida.ui.common.LinkKeyboard
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.RowScaffold
import app.glaida.ui.common.SectionHeader
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.TaskCard
import app.glaida.ui.folders.SyncButton
import app.glaida.ui.folders.folderSyncStatus
import app.glaida.ui.history.DeleteDialog
import app.glaida.ui.player.Artwork
import app.glaida.ui.player.coverAction
import app.glaida.ui.player.rememberFileInfo
import app.glaida.ui.player.rememberPlayFile
import app.glaida.ui.sheet.ConfigureSheet
import app.glaida.ui.sheet.defaultDestinations
import app.glaida.ui.sheet.rememberSheetLink
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar

@StringRes
private fun greeting(): Int = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> R.string.good_morning
    in 12..17 -> R.string.good_afternoon
    else -> R.string.good_evening
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(onOpenFolders: () -> Unit, onOpenFolder: (Long) -> Unit) {
    val app = LocalApp.current
    val st = LocalSettingsState.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var url by remember { mutableStateOf("") }
    val sheet = rememberSheetLink()
    val tasks by app.downloads.tasks.collectAsState()
    // Remembered, like the ones below, because each new flow reads the database again. Null while loading.
    val saved by remember { app.db.destinations().observeAll() }.collectAsState(null)
    val folders = saved.orEmpty()
    val links by remember { app.db.playlists().observeAll() }.collectAsState(emptyList())
    val ready by app.ready.collectAsState()
    val initError by app.initError.collectAsState()
    val checking by app.updater.checking.collectAsState()
    val recent by remember { app.db.history().observeLatest(5) }.collectAsState(emptyList())

    fun start(link: String) {
        val clean = link.trim()
        if (clean.isBlank()) return
        if (st[P.configureBefore]) sheet.open(clean) else quickEnqueue(app, st.snapshot, clean, folders, onNeedFolder = onOpenFolders)
    }

    /** Null when the folder is no longer saved in Glaida. */
    fun opener(folder: Long?): (() -> Unit)? = folder?.takeIf { id -> folders.any { it.id == id } }?.let { { onOpenFolder(it) } }

    PullToRefreshBox(
        isRefreshing = checking,
        onRefresh = {
            scope.launch { app.updater.check(manual = true)?.let { Toast.makeText(ctx, it.message.text(ctx), Toast.LENGTH_SHORT).show() } }
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                // In landscape the phone's buttons can be at the side.
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = Dimens.Gutter, vertical = Dimens.Inner),
            verticalArrangement = Arrangement.spacedBy(Dimens.Gap),
        ) {
            // Same height as the other tabs' title bars, so switching tabs doesn't make the content jump.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 64.dp).padding(start = 4.dp)) {
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painterResource(R.drawable.ic_glider), null, Modifier.size(44.dp),
                        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onPrimaryContainer),
                    )
                }
                Spacer(Modifier.width(Dimens.Gap))
                Column {
                    Text(stringResource(greeting()), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.home_question), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            AppUpdateCard()

            if (!ready) {
                Banner(
                    (initError?.let { UiText(R.string.engine_failed_because, it) } ?: UiText(R.string.engine_getting_ready)).string(),
                    isError = initError != null,
                )
            }

            ContentCard {
                Column(verticalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                    OutlinedTextField(
                        value = url, onValueChange = { url = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.link_field)) }, singleLine = true, keyboardOptions = LinkKeyboard,
                        shape = MaterialTheme.shapes.large,
                        trailingIcon = {
                            if (url.isBlank()) IconButton({ clipboard.getText()?.text?.let { url = it } }) { Icon(Icons.Rounded.ContentPaste, stringResource(R.string.paste)) }
                            else IconButton({ url = "" }) { Icon(Icons.Rounded.Close, stringResource(R.string.clear)) }
                        },
                    )
                    Button(
                        onClick = { start(url); },
                        enabled = url.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(Dimens.ActionHeight),
                    ) {
                        Icon(Icons.Rounded.Download, null)
                        Spacer(Modifier.width(Dimens.Inner))
                        Text(stringResource(R.string.download))
                    }
                }
            }

            if (saved?.isEmpty() == true) {
                ContentCard(containerColor = MaterialTheme.colorScheme.tertiaryContainer) {
                    Text(stringResource(R.string.add_first_folder), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.add_first_folder_text))
                    TextButton(onOpenFolders) { Text(stringResource(R.string.set_up_folders)) }
                }
            }

            val linked = folders.map { f -> f to links.filter { it.destinationId == f.id } }.filter { it.second.isNotEmpty() }
            if (st[P.homeLinkedPlaylists] && linked.isNotEmpty()) {
                SectionHeader(stringResource(R.string.linked_playlists)) {
                    if (linked.size > 1) TextButton({ links.forEach { app.downloads.sync(it) } }) { Text(stringResource(R.string.sync_all)) }
                }
                GroupCard {
                    linked.forEach { (f, playlists) ->
                        key(f.id) {
                            RowScaffold(f.name, folderSyncStatus(playlists, tasks).string(), onClick = { onOpenFolder(f.id) }) { SyncButton(playlists, tasks) }
                        }
                    }
                }
            }

            if (tasks.isNotEmpty()) {
                SectionHeader(stringResource(R.string.downloads)) {
                    if (tasks.any { !it.active }) TextButton({ app.downloads.clearFinished() }) { Text(stringResource(R.string.clear_finished)) }
                }
                tasks.reversed().forEach { t -> key(t.id) { TaskCard(t, onOpen = opener(folderOf(t, folders))) } }
            }

            if (st[P.homeRecent] && recent.isNotEmpty()) {
                SectionHeader(stringResource(R.string.recently_downloaded))
                recent.forEach { h -> key(h.id) { RecentCard(h, onOpenFolder = opener(Folders.of(h, folders)?.id)) } }
            }
            Spacer(Modifier.height(Dimens.Inner))
        }
    }

    sheet.url?.let { link ->
        ConfigureSheet(link, onDismiss = sheet::close, onQueued = { sheet.close(); url = "" }, onStarted = { sheet.started = true })
    }
}

/** Something downloaded lately. A tap plays it, and the rest of its folder after it, as in the folder itself. One on the cover opens the big player too. */
@Composable
private fun RecentCard(h: HistoryItem, onOpenFolder: (() -> Unit)?) {
    val app = LocalApp.current
    val play = rememberPlayFile()
    var menu by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val title = rememberFileInfo(h.filePath)?.title ?: h.title
    ContentCard(Modifier.coverAction { play(h.filePath, true) }, onClick = { play(h.filePath, false) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
            Artwork(
                h.filePath, 48.dp, Modifier.clip(MaterialTheme.shapes.small).clearAndSetSemantics {}.clickable { play(h.filePath, true) },
                fallback = if (h.isAudio) Icons.Rounded.MusicNote else Icons.Rounded.Movie, fallbackUrl = h.thumbnail,
            )
            Column(Modifier.weight(1f)) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(
                    h.filePath?.let { File(it).parent }?.let { Storage.display(it).string() } ?: h.destinationName, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton({ menu = true }) {
                Icon(Icons.Rounded.MoreVert, stringResource(R.string.options))
                DropdownMenu(menu, { menu = false }) {
                    if (onOpenFolder != null) DropdownMenuItem({ Text(stringResource(R.string.open_folder)) }, { menu = false; onOpenFolder() })
                    DropdownMenuItem({ Text(stringResource(R.string.delete)) }, { menu = false; deleting = true })
                }
            }
        }
    }
    if (deleting) DeleteDialog(
        1, title, onDismiss = { deleting = false },
        // Not this card's scope, which ends when it goes away and could stop the work halfway.
        onForget = { app.appScope.launch { app.db.history().deleteAll(listOf(h.id)) } },
        onDelete = { app.deleteSongs(listOfNotNull(h.filePath?.let(::File)), listOf(h)) },
    )
}

/** The folder to open for a download: the first one that still has a file of it. */
private fun folderOf(t: TaskState, all: List<Destination>): Long {
    val targets = all.map(::Target)
    return t.options.folders.firstOrNull { t.isIn(it.id, targets) }?.id ?: t.options.destinationId
}

/** Download without the sheet, using remembered folders and the saved defaults. */
private fun quickEnqueue(
    app: app.glaida.GlaidaApp, s: app.glaida.data.Settings, url: String, folders: List<Destination>, onNeedFolder: () -> Unit,
) {
    val type = s[P.defaultType].let { if (it == "command") "audio" else it }
    val to = defaultDestinations(type, folders, s)
    val d = to.firstOrNull()
    if (d == null) { onNeedFolder(); return }
    val o = DownloadOptions(
        type = type, destinationId = d.id, destinationName = d.name, destinationPath = d.path,
        playlistSubfolder = d.playlistSubfolder, saveThumbnail = s[P.saveThumbnail], embedThumbnail = s[P.embedThumbnail],
        sponsorBlock = s[P.sponsorBlock], subtitles = s[P.subtitles], videoQuality = s[P.videoQuality],
        audioFormat = s[P.audioFormat], audioConvert = s[P.audioConvert], audioQuality = s[P.audioQuality],
        downloadPlaylist = s[P.playlist], getLyrics = s[P.getLyrics],
    ).savedTo(to.map(::Target))
    app.downloads.enqueue(url, null, o)
}

@Composable
private fun Banner(text: String, isError: Boolean) {
    ContentCard(
        containerColor = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
    ) { Text(text, style = MaterialTheme.typography.bodyMedium) }
}
