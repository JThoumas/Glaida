package app.glaida.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.P
import app.glaida.data.db.Destination
import app.glaida.download.DownloadOptions
import app.glaida.download.TaskState
import app.glaida.download.TaskStatus
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.sheet.ConfigureSheet
import app.glaida.ui.sheet.defaultDestination
import app.glaida.ui.sheet.lastDestinationPref
import coil.compose.AsyncImage
import java.util.Calendar

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    else -> "Good evening"
}

@Composable
fun HomeScreen(sharedUrl: String?, onSharedConsumed: () -> Unit, onOpenFolders: () -> Unit) {
    val app = LocalApp.current
    val st = LocalSettingsState.current
    val clipboard = LocalClipboardManager.current
    var url by remember { mutableStateOf("") }
    var sheetUrl by remember { mutableStateOf<String?>(null) }
    val tasks by app.downloads.tasks.collectAsState()
    val folders by app.db.destinations().observeAll().collectAsState(emptyList())
    val ready by app.ready.collectAsState()
    val initError by app.initError.collectAsState()
    val recent by app.db.history().observeAll().collectAsState(emptyList())

    LaunchedEffect(sharedUrl) {
        if (!sharedUrl.isNullOrBlank()) { url = sharedUrl; sheetUrl = sharedUrl; onSharedConsumed() }
    }

    fun start(link: String) {
        val clean = link.trim()
        if (clean.isBlank()) return
        if (st[P.configureBefore]) sheetUrl = clean else quickEnqueue(app, st.snapshot, clean, folders, onNeedFolder = onOpenFolders)
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
            Box(
                Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painterResource(R.drawable.ic_glider), null, Modifier.size(44.dp),
                    colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onPrimaryContainer),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(greeting(), style = MaterialTheme.typography.headlineSmall)
                Text("What are we grabbing?", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (!ready) {
            Banner(
                if (initError != null) "Couldn't start the download engine: $initError" else "Getting the download engine ready…",
                isError = initError != null,
            )
        }

        Card(
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    Icon(Icons.Rounded.Download, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Download")
                }
            }
        }

        if (folders.isEmpty()) {
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Add your first folder", style = MaterialTheme.typography.titleMedium)
                    Text("Folders you save here show up as one-tap choices for every download, ready for Poweramp to scan.")
                    TextButton(onOpenFolders) { Text("Set up folders") }
                }
            }
        }

        if (tasks.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Downloads", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (tasks.any { !it.active }) TextButton({ app.downloads.clearFinished() }) { Text("Clear finished") }
            }
            tasks.reversed().forEach { TaskCard(it) }
        }

        if (recent.isNotEmpty()) {
            Text("Recently saved", style = MaterialTheme.typography.titleMedium)
            recent.take(5).forEach { h ->
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AsyncImage(
                        h.thumbnail, null, Modifier.size(48.dp).clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentScale = ContentScale.Crop,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(h.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        Text("Saved to ${h.destinationName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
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
    val d = defaultDestination(type, folders, s[lastDestinationPref(type)])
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
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) { Text(text, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium) }
}

@Composable
fun TaskCard(t: TaskState) {
    val app = LocalApp.current
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    "Saved ${t.files.size} file${if (t.files.size == 1) "" else "s"} · ${t.line}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> Text(t.line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
