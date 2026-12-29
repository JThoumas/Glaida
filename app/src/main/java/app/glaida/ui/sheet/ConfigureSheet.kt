package app.glaida.ui.sheet

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.data.P
import app.glaida.data.Folders
import app.glaida.data.Storage
import app.glaida.data.db.CommandTemplate
import app.glaida.data.db.Destination
import app.glaida.download.DownloadOptions
import app.glaida.download.ExistingSongs
import app.glaida.download.InfoFetcher
import app.glaida.download.MediaInfo
import app.glaida.download.PlaylistChoice
import app.glaida.download.PlaylistSync
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.ChipChoice
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.formatDuration
import app.glaida.ui.folders.FolderDialog
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Picks the folder to preselect (see [Folders.preselect]). */
fun defaultDestination(type: String, all: List<Destination>, s: app.glaida.data.Settings): Destination? =
    Folders.preselect(type, all, Folders.defaultPref(type)?.let { s[it] } ?: -1L, s[Folders.lastPref(type)])

/** The link that a screen's sheet is open for. It stays open when the phone is turned, unless its download has [started]. */
internal class SheetLink(url: String? = null) {
    var url by mutableStateOf(url)
        private set
    var started = false

    fun open(link: String) { started = false; url = link }
    fun close() { url = null }
}

@Composable
internal fun rememberSheetLink(): SheetLink =
    rememberSaveable(saver = Saver(save = { link: SheetLink -> link.url.takeUnless { link.started } }, restore = { url: String -> SheetLink(url) })) { SheetLink() }

/**
 * Options for downloading [url]. [folder] is preselected when the sheet was opened from that folder to link a playlist.
 * [onStarted] is called as soon as the download starts, [onQueued] once the sheet has closed after it.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ConfigureSheet(url: String, onDismiss: () -> Unit, onQueued: () -> Unit, folder: Destination? = null, onStarted: () -> Unit = {}) {
    val app = LocalApp.current
    val st = LocalSettingsState.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val folders by app.db.destinations().observeAll().collectAsState(emptyList())
    val templates by app.db.commands().observeAll().collectAsState(emptyList())

    var info by remember { mutableStateOf<MediaInfo?>(null) }
    var loading by remember { mutableStateOf(!st[P.disablePreview]) }
    var loadError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(url) {
        if (st[P.disablePreview]) return@LaunchedEffect
        try {
            app.awaitReady()
            info = withContext(Dispatchers.IO) { InfoFetcher.fetch(app, url, st.snapshot) }
        } catch (e: Throwable) {
            loadError = e.message?.lines()?.lastOrNull { it.isNotBlank() }?.substringAfter("ERROR:")?.trim()?.take(200)
        } finally { loading = false }
    }

    // The options outlive turning the phone. The sheet does too, so they would change back unnoticed.
    var type by rememberSaveable {
        val default = st[P.defaultType]
        // Commands can't be linked, and a video folder doesn't take audio.
        mutableStateOf(if (folder == null) default else listOf(default, "audio", "video").first { it != "command" && Folders.fits(folder.kind, it) })
    }
    var destId by rememberSaveable { mutableStateOf(folder?.id) }
    var userPicked by rememberSaveable { mutableStateOf(folder != null) }
    var keepLinked by rememberSaveable { mutableStateOf(true) }
    var saveThumb by rememberSaveable { mutableStateOf(st[P.saveThumbnail]) }
    var embedThumb by rememberSaveable { mutableStateOf(st[P.embedThumbnail]) }
    var sponsor by rememberSaveable { mutableStateOf(st[P.sponsorBlock]) }
    var lyrics by rememberSaveable { mutableStateOf(st[P.getLyrics]) }
    var subs by rememberSaveable { mutableStateOf(st[P.subtitles]) }
    // The songs of a playlist to download.
    val firstChoice = remember(info) { info?.takeIf { it.isPlaylist }?.let { PlaylistChoice.first(url, it, st[P.playlist]) }.orEmpty() }
    var picked by rememberSaveable(stateSaver = ChoiceSaver) { mutableStateOf(null) }
    val chosen = picked ?: firstChoice
    var choosing by rememberSaveable { mutableStateOf(false) }
    var vq by rememberSaveable { mutableStateOf(st[P.videoQuality]) }
    var af by rememberSaveable { mutableStateOf(st[P.audioFormat]) }
    var ac by rememberSaveable { mutableStateOf(st[P.audioConvert]) }
    var aq by rememberSaveable { mutableStateOf(st[P.audioQuality]) }
    var clipStart by rememberSaveable { mutableStateOf("") }
    var clipEnd by rememberSaveable { mutableStateOf("") }
    var vFormat by rememberSaveable { mutableStateOf<String?>(null) }
    var aFormat by rememberSaveable { mutableStateOf<String?>(null) }
    var command by rememberSaveable { mutableStateOf("") }
    var advanced by rememberSaveable { mutableStateOf(st[P.sheetAdvanced]) }
    var addFolder by remember { mutableStateOf(false) }
    // Before a playlist is linked, the folder is checked for songs it already has. Unclear ones are asked about.
    var checking by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<Pair<DownloadOptions, ExistingSongs.Matches>?>(null) }
    // Not this sheet's scope, which ends when it closes.
    fun rememberOptions(o: DownloadOptions) { app.appScope.launch { app.settings.remember(o) } }
    suspend fun startLinked(o: DownloadOptions, existing: List<String>) {
        onStarted()
        rememberOptions(o)
        app.downloads.linkAndSync(info!!, o, existing)
        sheetState.hide(); onQueued()
    }

    // Re-pick the preselected folder whenever the type changes, unless the user chose one explicitly.
    LaunchedEffect(type, folders) {
        if (folders.isEmpty()) return@LaunchedEffect // still loading
        val current = folders.firstOrNull { it.id == destId }
        val fits = current != null && (current.kind == "any" || type == "command" || current.kind == (if (type == "video") "video" else "audio"))
        if (!userPicked || !fits) destId = defaultDestination(type, folders, st.snapshot)?.id
    }

    val dest = folders.firstOrNull { it.id == destId }
    val visibleFolders = folders.filter { type == "command" || it.kind == "any" || it.kind == (if (type == "video") "video" else "audio") }
    val isPlaylist = info?.isPlaylist == true
    val choosable = isPlaylist && type != "command" && PlaylistChoice.canChoose(info!!)
    val allChosen = !choosable || chosen.size == info!!.entries.size
    // A link is always the whole playlist, so it isn't offered once only a part of it is asked for.
    val wantsAll = isPlaylist && type != "command" && allChosen && clipStart.isBlank() && clipEnd.isBlank()
    val linkable = wantsAll && !st[P.privateMode] && PlaylistSync.canLink(info!!)

    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = sheetState,
        // Material pads the content by how far the sheet reaches into the status bar, which changes the sheet's height and
        // so its place. After a fling, that kept a tall sheet moving forever, and a moving sheet ignores taps.
        modifier = Modifier.statusBarsPadding(), contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Dimens.RowInset).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Dimens.Gutter),
        ) {
            // --- media preview
            when {
                loading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Text("Looking up link…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                info != null -> MediaHeader(info!!)
                else -> Column {
                    Text(url, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    loadError?.let { Text("Preview unavailable: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            }

            // --- type
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("audio" to "Audio", "video" to "Video", "command" to "Command").forEachIndexed { i, (v, label) ->
                    SegmentedButton(
                        selected = type == v, onClick = { type = v },
                        shape = SegmentedButtonDefaults.itemShape(i, 3),
                    ) { Text(label) }
                }
            }

            // --- destination: the headline feature
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                Text("Save to", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.Inner), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    visibleFolders.forEach { d ->
                        FilterChip(
                            selected = d.id == destId,
                            onClick = { destId = d.id; userPicked = true },
                            label = { Text(d.name) },
                            leadingIcon = {
                                Icon(if (d.id == destId) Icons.Rounded.Check else Icons.Rounded.Folder, null, Modifier.size(18.dp))
                            },
                        )
                    }
                    AssistChip(onClick = { addFolder = true }, label = { Text("New folder") }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) })
                }
                // Without a folder, the button below says to choose one.
                if (dest != null) Hint(Storage.display(dest.path))
            }

            // --- quick options
            Column {
                if (type != "command") {
                    ToggleLine("Save cover as image file", saveThumb) { saveThumb = it }
                    ToggleLine("Add cover to file", embedThumb) { embedThumb = it }
                    ToggleLine("Cut out sponsors (SponsorBlock)", sponsor) { sponsor = it }
                    if (type == "video") ToggleLine("Download subtitles", subs) { subs = it }
                    else ToggleLine("Get lyrics (LRCLIB)", lyrics) { lyrics = it }
                }
                if (choosable) Row(
                    Modifier.fillMaxWidth().clickable(onClickLabel = "Choose") { choosing = true }.heightIn(min = 48.dp).padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val total = info!!.entries.size
                    Text(if (type == "video") "Videos" else "Songs", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        when { chosen.isEmpty() -> "None"; allChosen -> "All $total"; else -> "${chosen.size} of $total" },
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (linkable && dest != null) {
                    ToggleLine("Keep linked to ${dest.name}", keepLinked) { keepLinked = it }
                    if (keepLinked) Hint("Sync downloads songs added later")
                }
                // Opened to link a playlist, so say why this one can't be.
                if (folder != null && !linkable) info?.let { i ->
                    when {
                        !i.isPlaylist -> Hint("Not a playlist, so it can't be linked")
                        PlaylistSync.isMix(i.url) -> Hint("YouTube Mixes can't be linked")
                        st[P.privateMode] -> Hint("Can't be linked in private mode")
                        wantsAll -> Hint("This playlist can't be linked")
                        !allChosen -> Hint("Only a whole playlist can be linked")
                    }
                }
            }

            if (type == "command") {
                Column(verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                    if (templates.isNotEmpty()) {
                        Text("Saved commands", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                            templates.forEach { t -> AssistChip(onClick = { command = t.template }, label = { Text(t.name) }) }
                        }
                    }
                    OutlinedTextField(
                        command, { command = it }, label = { Text("yt-dlp arguments") },
                        placeholder = { Text("-f bestaudio -x --audio-format flac") }, modifier = Modifier.fillMaxWidth(), minLines = 2,
                    )
                }
            }

            // --- advanced
            if (type != "command") {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { advanced = !advanced; st.set(P.sheetAdvanced, advanced) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Advanced", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Icon(if (advanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                }
                AnimatedVisibility(advanced) {
                    Column(verticalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                        if (type == "audio") {
                            Labeled("Preferred format") { ChipChoice(listOf("m4a" to "M4A", "opus" to "Opus"), af, { af = it }) }
                            Labeled("Convert to") { ChipChoice(listOf("none" to "Off", "mp3" to "MP3", "m4a" to "M4A"), ac, { ac = it }) }
                            Labeled("Quality (kbps)") { ChipChoice(listOf("320" to "320", "256" to "256", "192" to "192", "128" to "128", "64" to "64"), aq, { aq = it }) }
                        } else {
                            Labeled("Maximum resolution") {
                                ChipChoice(
                                    listOf("best" to "Best", "2160" to "4K", "1440" to "1440p", "1080" to "1080p", "720" to "720p", "480" to "480p", "360" to "360p", "worst" to "Lowest"),
                                    vq, { vq = it },
                                )
                            }
                        }
                        Labeled("Download only a part") {
                            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                                OutlinedTextField(clipStart, { clipStart = it }, label = { Text("From") }, placeholder = { Text("0:30") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(clipEnd, { clipEnd = it }, label = { Text("To") }, placeholder = { Text("2:00") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                        }
                        val formats = info?.formats.orEmpty()
                        if (st[P.formatSelection] && formats.isNotEmpty() && !isPlaylist) {
                            if (type == "video") Labeled("Video stream") {
                                FormatList(formats.filter { it.hasVideo }, vFormat) { vFormat = if (vFormat == it) null else it }
                            }
                            Labeled("Audio stream") {
                                FormatList(formats.filter { it.hasAudio && !it.hasVideo }, aFormat) { aFormat = if (aFormat == it) null else it }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val d = dest ?: return@Button
                    val formatId = when {
                        type == "video" && vFormat != null -> vFormat + (aFormat?.let { "+$it" } ?: "+ba/b")
                        type == "video" && aFormat != null -> "bv*+$aFormat"
                        type == "audio" && aFormat != null -> aFormat
                        else -> null
                    }
                    // Someone who doesn't want whole playlists gets the video of the link as if it had no playlist.
                    val onlyVideo = !st[P.playlist] && !allChosen && chosen == firstChoice
                    // Without the playlist, such as right after turning the phone, what was chosen before still counts.
                    val part = if (info == null) picked.takeIf { type != "command" } else chosen.takeUnless { allChosen || onlyVideo }
                    val opts = DownloadOptions(
                        type = type, destinationId = d.id, destinationName = d.name, destinationPath = d.path,
                        playlistSubfolder = d.playlistSubfolder,
                        saveThumbnail = saveThumb, embedThumbnail = embedThumb, sponsorBlock = sponsor, subtitles = subs,
                        videoQuality = vq, audioFormat = af, audioConvert = ac, audioQuality = aq,
                        downloadPlaylist = if (info == null) st[P.playlist] || part != null else isPlaylist && !onlyVideo,
                        playlistItems = part?.let(PlaylistChoice::ranges),
                        clipStart = clipStart.ifBlank { null }, clipEnd = clipEnd.ifBlank { null },
                        formatId = formatId,
                        commandTemplate = if (type == "command") command else null, getLyrics = lyrics,
                    )
                    st.set(Folders.lastPref(type), d.id)
                    st.set(P.defaultType, type)
                    val link = linkable && keepLinked
                    if (link) scope.launch {
                        checking = true
                        val found = app.downloads.findExisting(info!!, opts)
                        checking = false
                        if (found.near.isEmpty()) startLinked(opts, found.sure) else ask = opts to found
                    } else {
                        onStarted()
                        rememberOptions(opts)
                        app.downloads.enqueue(url, info, opts)
                        scope.launch { sheetState.hide(); onQueued() }
                    }
                },
                enabled = dest != null && !checking && (type != "command" || command.isNotBlank()) && !(choosable && chosen.isEmpty()),
                modifier = Modifier.fillMaxWidth().height(Dimens.ActionHeight),
            ) {
                if (checking) CircularProgressIndicator(Modifier.size(20.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
                else Icon(Icons.Rounded.Download, null)
                Spacer(Modifier.width(Dimens.Inner))
                Text(
                    when {
                        dest == null -> "Choose a folder first"
                        choosable && chosen.isEmpty() -> if (type == "video") "Choose videos first" else "Choose songs first"
                        checking -> "Checking ${dest.name}…"
                        else -> "Download to ${dest.name}"
                    },
                )
            }
            Spacer(Modifier.height(Dimens.Gutter))
        }
    }

    ask?.let { (opts, found) ->
        ExistingSongsDialog(
            found, opts.destinationName, onDismiss = { ask = null },
            onContinue = { same -> ask = null; scope.launch { startLinked(opts, found.sure + same) } },
        )
    }

    if (choosing && choosable) ChooseSongsPage(
        info!!, chosen, if (type == "video") "videos" else "songs", onDismiss = { choosing = false }, onDone = { picked = it; choosing = false },
    )

    if (addFolder) {
        FolderDialog(
            initial = null,
            taken = folders.associate { it.path to it.name },
            defaultKind = when (type) { "audio" -> "audio"; "video" -> "video"; else -> "any" },
            onDismiss = { addFolder = false },
            onSave = { d ->
                scope.launch {
                    val id = when (val r = Folders.save(app.db, app.settings, d)) {
                        is Folders.SaveResult.Saved -> r.id
                        is Folders.SaveResult.DuplicatePath -> r.existing.id
                    }
                    withContext(Dispatchers.IO) { if (Storage.hasAllFilesAccess(app)) Storage.ensureDir(d.path) }
                    destId = id; userPicked = true
                }
                addFolder = false
            },
        )
    }
}

@Composable
private fun MediaHeader(info: MediaInfo) {
    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Gap), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 120.dp, height = 68.dp).clip(RoundedCornerShape(12.dp))) {
            AsyncImage(info.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        }
        Column(Modifier.weight(1f)) {
            Text(info.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            val meta = listOfNotNull(
                info.uploader.takeIf { it.isNotBlank() },
                formatDuration(info.durationSec).takeIf { it.isNotBlank() },
                if (info.isPlaylist) "${info.entries.size} items" else null,
            ).joinToString(" · ")
            if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ToggleLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onChange)
    }
}

@Composable
private fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Labeled(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

@Composable
private fun FormatList(formats: List<app.glaida.download.FormatInfo>, selected: String?, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().height(160.dp).verticalScroll(rememberScrollState())) {
        formats.forEach { f ->
            Row(
                Modifier.fillMaxWidth().clickable { onPick(f.id) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${f.id} · ${f.ext} · ${f.resolution.ifBlank { f.note }} · ${if (f.hasVideo) f.vcodec.substringBefore('.') else f.acodec.substringBefore('.')}" +
                        if (f.sizeBytes > 0) " · ${Storage.humanSize(f.sizeBytes)}" else "",
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                    color = if (f.id == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                if (f.id == selected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Suppress("unused") private val keepTemplate = CommandTemplate::class
@Suppress("unused") private val keepTextButton: @Composable () -> Unit = { TextButton({}) {} }
