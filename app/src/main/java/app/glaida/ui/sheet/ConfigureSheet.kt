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
import androidx.compose.foundation.layout.ime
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.data.P
import app.glaida.data.Folders
import app.glaida.data.Storage
import app.glaida.data.db.CommandTemplate
import app.glaida.data.db.Destination
import app.glaida.download.DownloadOptions
import app.glaida.download.LyricsResult
import app.glaida.download.hasLyrics
import app.glaida.download.ExistingSongs
import app.glaida.download.InfoFetcher
import app.glaida.download.MediaInfo
import app.glaida.download.PlaylistChoice
import app.glaida.download.PlaylistSync
import app.glaida.download.Target
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.formatDuration
import app.glaida.ui.folders.FolderDialog
import coil.compose.AsyncImage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Picks the folders to preselect (see [Folders.preselect]). */
fun defaultDestinations(type: String, all: List<Destination>, s: app.glaida.data.Settings): List<Destination> =
    Folders.preselect(type, all, Folders.defaultPref(type)?.let { s[it] } ?: -1L, Folders.last(type, s))

/** The [chosen] folders after a tap on the one with this [id]. The last one stays, and without [several] there's only ever one. */
internal fun toggled(chosen: List<Long>, id: Long, several: Boolean): List<Long> = when {
    !several -> listOf(id)
    id !in chosen -> chosen + id
    chosen.size == 1 -> chosen
    else -> chosen - id
}

/** The folders of [all] that are chosen by [ids] and take this [type]. A command saves where it wants, so it has only one. */
internal fun chosenFolders(ids: List<Long>, all: List<Destination>, type: String): List<Destination> =
    all.filter { it.id in ids && Folders.fits(it.kind, type) }.let { if (type == "command") it.take(1) else it }

/** Similar songs that the folder [name] may already have. [answer] gets the archive keys of the same ones, or null if the user cancels. */
private class Ask(val name: String, val found: ExistingSongs.Matches) {
    val answer = CompletableDeferred<List<String>?>()
}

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
 * Whether the open keyboard leaves so little of the window, as on a phone held sideways, that the download button would cover
 * the field that is being filled in. The button is back once the keyboard is closed.
 */
@Composable
private fun keyboardFillsWindow(): Boolean {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize.height
    val keyboard = WindowInsets.ime
    // The keyboard slides in, but only the answer matters here.
    val fills by remember(density, window, keyboard) {
        derivedStateOf { with(density) { keyboard.getBottom(this).let { it > 0 && (window - it).toDp() < 300.dp } } }
    }
    return fills
}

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
    // The link's field on the screen behind would get the focus back when this closes, and open the keyboard again.
    val behind = LocalFocusManager.current
    LaunchedEffect(Unit) { behind.clearFocus() }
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
    // Those that don't take the type stay in here, so they're chosen again if the type changes back.
    var destIds by rememberSaveable { mutableStateOf(listOfNotNull(folder?.id)) }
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
    // Before a playlist is linked, its folders are checked for songs they already have. Unclear ones are asked about.
    var checking by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    // Only while lyrics are asked for. A part of a song has another length, so it gets none.
    val aboutLyrics = info?.song.takeIf { type == "audio" && lyrics && clipStart.isBlank() && clipEnd.isBlank() }
    var foundLyrics by remember(info) { mutableStateOf<LyricsResult?>(null) }
    LaunchedEffect(aboutLyrics) {
        if (aboutLyrics == null || foundLyrics == LyricsResult.Saved || foundLyrics == LyricsResult.None) return@LaunchedEffect
        foundLyrics = null
        foundLyrics = hasLyrics(aboutLyrics)
    }
    // The same for a playlist, but only once the user asks for it, because it can take a while.
    val lyricsCheck = rememberSaveable(saver = LyricsCheck.Saver) { LyricsCheck() }
    val playlist = info?.takeIf { it.isPlaylist && PlaylistChoice.canChoose(it) }
    val canCheckLyrics = playlist != null && type == "audio" && lyrics && clipStart.isBlank() && clipEnd.isBlank()
    LaunchedEffect(playlist, canCheckLyrics, lyricsCheck.asked) {
        // While the link is looked up again after turning the phone, the check waits.
        if (playlist == null || lyricsCheck.asked.isEmpty()) return@LaunchedEffect
        if (canCheckLyrics) lyricsCheck.run(playlist.entries) else lyricsCheck.stop()
    }
    // Not this sheet's scope, which ends when it closes.
    fun rememberOptions(o: DownloadOptions) { app.appScope.launch { app.settings.remember(o) } }
    suspend fun startLinked(o: DownloadOptions) {
        val playlist = info ?: return
        checking = true
        val found = o.perFolder().map { it to app.downloads.findExisting(playlist, it) }
        checking = false
        // All questions come first, so canceling one leaves nothing half linked.
        val links = found.map { (one, matches) ->
            if (matches.near.isEmpty()) return@map one to matches.sure
            val question = Ask(one.destinationName, matches)
            ask = question
            one to matches.sure + (question.answer.await() ?: return)
        }
        onStarted()
        rememberOptions(o)
        app.downloads.linkAndSync(playlist, links)
        sheetState.hide(); onQueued()
    }

    // Re-pick the preselected folders whenever the type changes, unless the user chose some that fit.
    LaunchedEffect(type, folders) {
        if (folders.isEmpty()) return@LaunchedEffect // still loading
        if (!userPicked || chosenFolders(destIds, folders, type).isEmpty()) destIds = defaultDestinations(type, folders, st.snapshot).map { it.id }
    }

    val several = type != "command"
    val dests = chosenFolders(destIds, folders, type)
    val where = dests.singleOrNull()?.name ?: "${dests.size} folders"
    val visibleFolders = folders.filter { Folders.fits(it.kind, type) }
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
        // The button stays in view below the options.
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = Dimens.RowInset),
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
                            selected = d in dests,
                            onClick = { destIds = toggled(dests.map { it.id }, d.id, several); userPicked = true },
                            label = { Text(d.name) },
                            leadingIcon = {
                                Icon(if (d in dests) Icons.Rounded.Check else Icons.Rounded.Folder, null, Modifier.size(18.dp))
                            },
                        )
                    }
                    AssistChip(onClick = { addFolder = true }, label = { Text("New folder") }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) })
                }
                // Without a folder, the button below says to choose one.
                if (dests.isNotEmpty()) Hint(dests.joinToString("\n") { Storage.display(it.path) })
            }

            // --- quick options
            Column {
                if (type != "command") {
                    FileToggles(saveThumb, { saveThumb = it }, embedThumb, { embedThumb = it }, sponsor, { sponsor = it })
                    if (type == "video") SubtitlesToggle(subs) { subs = it } else LyricsToggle(lyrics) { lyrics = it }
                    if (aboutLyrics != null) Hint(
                        when (foundLyrics) {
                            null -> "Looking for lyrics…"
                            LyricsResult.Saved -> "LRCLIB has lyrics for this song"
                            LyricsResult.None -> "No lyrics found for this song"
                            LyricsResult.Failed -> "Couldn't check for lyrics"
                        },
                    )
                    if (canCheckLyrics) LyricsCheckLines(lyricsCheck, remember(playlist, chosen) { playlist!!.entries.filter { it.index in chosen } }) { choosing = true }
                }
                if (choosable) Row(
                    Modifier.fillMaxWidth().clickable(onClickLabel = "Choose") { choosing = true }.heightIn(min = 48.dp).padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val total = info!!.entries.size
                    Text(if (type == "video") "Selected videos" else "Selected songs", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        when { chosen.isEmpty() -> "None"; allChosen -> "All $total"; else -> "${chosen.size} of $total" },
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (linkable && dests.isNotEmpty()) {
                    ToggleLine("Keep linked to $where", keepLinked) { keepLinked = it }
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
                        if (type == "audio") AudioChoices(af, { af = it }, ac, { ac = it }, aq, { aq = it }) else VideoChoices(vq) { vq = it }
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
        }
        if (!keyboardFillsWindow()) Button(
            onClick = {
                val d = dests.firstOrNull() ?: return@Button
                // The download looks for lyrics too, and only one of them can at a time.
                lyricsCheck.stop()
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
                ).savedTo(dests.map(::Target))
                val (kind, ids) = type to dests.map { it.id }
                app.appScope.launch { app.settings.rememberFolders(kind, ids) }
                st.set(P.defaultType, type)
                val link = linkable && keepLinked
                if (link) scope.launch { startLinked(opts) } else {
                    onStarted()
                    rememberOptions(opts)
                    app.downloads.enqueue(url, info, opts)
                    scope.launch { sheetState.hide(); onQueued() }
                }
            },
            enabled = dests.isNotEmpty() && !checking && (type != "command" || command.isNotBlank()) && !(choosable && chosen.isEmpty()),
            modifier = Modifier.padding(horizontal = Dimens.RowInset, vertical = Dimens.Gutter).fillMaxWidth().height(Dimens.ActionHeight),
        ) {
            if (checking) CircularProgressIndicator(Modifier.size(20.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
            else Icon(Icons.Rounded.Download, null)
            Spacer(Modifier.width(Dimens.Inner))
            Text(
                when {
                    dests.isEmpty() -> "Choose a folder first"
                    choosable && chosen.isEmpty() -> if (type == "video") "Choose videos first" else "Choose songs first"
                    checking -> "Checking $where…"
                    else -> "Download to $where"
                },
            )
        }
    }

    ask?.let { question ->
        key(question) {
            ExistingSongsDialog(
                question.found, question.name, onDismiss = { ask = null; question.answer.complete(null) },
                onContinue = { same -> ask = null; question.answer.complete(same) },
            )
        }
    }

    if (choosing && choosable) ChooseSongsPage(
        info!!, chosen, if (type == "video") "videos" else "songs", lyricsCheck.takeIf { canCheckLyrics },
        onDismiss = { choosing = false }, onDone = { picked = it; choosing = false },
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
                    destIds = if (several) (dests.map { it.id } + id).distinct() else listOf(id); userPicked = true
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
