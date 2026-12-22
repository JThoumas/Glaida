package app.glaida.ui.home

import android.widget.Toast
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.P
import app.glaida.data.db.Destination
import app.glaida.download.DownloadOptions
import app.glaida.download.TaskState
import app.glaida.download.TaskStatus
import app.glaida.ui.common.AppUpdateCard
import app.glaida.ui.common.ContentCard
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.SectionHeader
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.sheet.ConfigureSheet
import app.glaida.ui.sheet.defaultDestination
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.util.Calendar

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    else -> "Good evening"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(sharedUrl: String?, onSharedConsumed: () -> Unit, onOpenFolders: () -> Unit) {
    val app = LocalApp.current
    val st = LocalSettingsState.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var url by remember { mutableStateOf("") }
    var sheetUrl by remember { mutableStateOf<String?>(null) }
    val tasks by app.downloads.tasks.collectAsState()
    val folders by app.db.destinations().observeAll().collectAsState(emptyList())
    val ready by app.ready.collectAsState()
    val initError by app.initError.collectAsState()
    val checking by app.updater.checking.collectAsState()
    val recent by app.db.history().observeAll().collectAsState(emptyList())

    LaunchedEffect(sharedUrl) {
        if (!sharedUrl.isNullOrBlank()) { url = sharedUrl; sheetUrl = sharedUrl; onSharedConsumed() }
    }

    fun start(link: String) {
        val clean = link.trim()
        if (clean.isBlank()) return
        if (st[P.configureBefore]) sheetUrl = clean else quickEnqueue(app, st.snapshot, clean, folders, onNeedFolder = onOpenFolders)
    }

    PullToRefreshBox(
        isRefreshing = checking,
        onRefresh = {
            scope.launch { app.updater.check(manual = true)?.let { Toast.makeText(ctx, it.message, Toast.LENGTH_SHORT).show() } }
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = Dimens.Gutter, vertical = Dimens.Inner),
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
                    Text(greeting(), style = MaterialTheme.typography.headlineSmall)
                    Text("What are we grabbing?", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            AppUpdateCard()

            if (!ready) {
                Banner(
                    if (initError != null) "Couldn't start the download engine: $initError" else "Getting the download engine ready…",
                    isError = initError != null,
                )
            }

            ContentCard {
                Column(verticalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                    OutlinedTextField(
                        value = url, onValueChange = { url = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("Video or playlist link") }, singleLine = true,
                        shape = MaterialTheme.shapes.large,
                        trailingIcon = {
                            if (url.isBlank()) IconButton({ clipboard.getText()?.text?.let { url = it } }) { Icon(Icons.Rounded.ContentPaste, "Paste") }
                            else IconButton({ url = "" }) { Icon(Icons.Rounded.Close, "Clear") }
                        },
                    )
                    Button(
                        onClick = { start(url); },
                        enabled = url.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(Dimens.ActionHeight),
                    ) {
                        Icon(Icons.Rounded.Download, null)
                        Spacer(Modifier.width(Dimens.Inner))
                        Text("Download")
                    }
                }
            }

            if (folders.isEmpty()) {
                ContentCard(containerColor = MaterialTheme.colorScheme.tertiaryContainer) {
                    Text("Add your first folder", style = MaterialTheme.typography.titleMedium)
                    Text("Folders you save show up as choices when you download.")
                    TextButton(onOpenFolders) { Text("Set up folders") }
                }
            }

            if (tasks.isNotEmpty()) {
                SectionHeader("Downloads") {
                    if (tasks.any { !it.active }) TextButton({ app.downloads.clearFinished() }) { Text("Clear finished") }
                }
                tasks.reversed().forEach { TaskCard(it) }
            }

            if (recent.isNotEmpty()) {
                SectionHeader("Recently saved")
                recent.take(5).forEach { h ->
                    ContentCard {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                            AsyncImage(
                                h.thumbnail, null, Modifier.size(48.dp).clip(MaterialTheme.shapes.medium)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                contentScale = ContentScale.Crop,
                            )
                            Column(Modifier.weight(1f)) {
                                Text(h.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                Text("Saved to ${h.destinationName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(Dimens.Inner))
        }
    }

    sheetUrl?.let { link ->
        ConfigureSheet(link, onDismiss = { sheetUrl = null }, onQueued = { sheetUrl = null; url = "" })
    }
}

/** Download without the sheet, using remembered folders and the saved defaults. */
private fun quickEnqueue(
    app: app.glaida.GlaidaApp, s: app.glaida.data.Settings, url: String, folders: List<Destination>, onNeedFolder: () -> Unit,
) {
    val type = s[P.defaultType].let { if (it == "command") "audio" else it }
    val d = defaultDestination(type, folders, s)
    if (d == null) { onNeedFolder(); return }
    val o = DownloadOptions(
        type = type, destinationId = d.id, destinationName = d.name, destinationPath = d.path,
        playlistSubfolder = d.playlistSubfolder, saveThumbnail = s[P.saveThumbnail], embedThumbnail = s[P.embedThumbnail],
        sponsorBlock = s[P.sponsorBlock], subtitles = s[P.subtitles], videoQuality = s[P.videoQuality],
        audioFormat = s[P.audioFormat], audioConvert = s[P.audioConvert], audioQuality = s[P.audioQuality],
        downloadPlaylist = s[P.playlist],
    )
    app.downloads.enqueue(url, null, o)
}

@Composable
private fun Banner(text: String, isError: Boolean) {
    ContentCard(
        containerColor = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
    ) { Text(text, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
fun TaskCard(t: TaskState) {
    val app = LocalApp.current
    ContentCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
            AsyncImage(
                t.thumbnail, null,
                Modifier.size(width = 80.dp, height = 48.dp).clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentScale = ContentScale.Crop,
            )
            Column(Modifier.weight(1f)) {
                Text(t.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${if (t.options.isAudio) "Audio" else if (t.options.type == "video") "Video" else "Command"} → ${t.options.destinationName}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when (t.status) {
                TaskStatus.Queued, TaskStatus.Running ->
                    IconButton({ app.downloads.cancel(t.id) }) { Icon(Icons.Rounded.Cancel, "Cancel") }
                TaskStatus.Failed, TaskStatus.Canceled -> {
                    IconButton({ app.downloads.retry(t.id) }) { Icon(Icons.Rounded.Refresh, "Retry") }
                    IconButton({ app.downloads.dismiss(t.id) }) { Icon(Icons.Rounded.Close, "Dismiss") }
                }
                TaskStatus.Done -> Icon(Icons.Rounded.CheckCircle, "Done", tint = MaterialTheme.colorScheme.primary)
                TaskStatus.Skipped -> Icon(Icons.Rounded.SkipNext, "Skipped", tint = MaterialTheme.colorScheme.tertiary)
            }
        }
        when (t.status) {
            TaskStatus.Running, TaskStatus.Queued -> {
                if (t.progress > 0f) LinearProgressIndicator(progress = { t.progress / 100f }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
                val eta = if (t.etaSec > 0) " · ${t.etaSec}s left" else ""
                Text(
                    if (t.status == TaskStatus.Queued) "Waiting…" else "${t.progress.toInt()}%$eta  ${t.line.take(60)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
            }
            TaskStatus.Failed -> Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                Text(t.error.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            TaskStatus.Done -> Text(
                if (t.playlistId != null) t.line else "Saved ${t.files.size} file${if (t.files.size == 1) "" else "s"} · ${t.line}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> Text(t.line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
