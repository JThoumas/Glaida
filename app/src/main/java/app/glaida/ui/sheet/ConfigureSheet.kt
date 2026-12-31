package app.glaida.ui.sheet

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.P
import app.glaida.data.Folders
import app.glaida.data.Storage
import app.glaida.data.UiException
import app.glaida.data.UiText
import app.glaida.data.db.CommandTemplate
import app.glaida.data.db.Destination
import app.glaida.data.string
import app.glaida.download.DownloadOptions
import app.glaida.download.LyricsResult
import app.glaida.download.hasLyrics
import app.glaida.download.ExistingSongs
import app.glaida.download.InfoFetcher
import app.glaida.download.MediaInfo
import app.glaida.download.PlaylistChoice
import app.glaida.download.PlaylistSync
import app.glaida.download.ShortRoute
import app.glaida.download.Streams
import app.glaida.download.Target
import app.glaida.download.isSingleVideo
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.formatDuration
import app.glaida.ui.folders.FolderDialog
import coil.compose.AsyncImage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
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
    var loadError by remember { mutableStateOf<UiText?>(null) }
    // The link's field on the screen behind would get the focus back when this closes, and open the keyboard again.
    val behind = LocalFocusManager.current
    LaunchedEffect(Unit) { behind.clearFocus() }
    LaunchedEffect(url) {
        if (st[P.disablePreview]) return@LaunchedEffect
        try {
            app.awaitReady()
            info = withContext(Dispatchers.IO) { InfoFetcher.fetch(app, url, st.snapshot) }
        } catch (e: Throwable) {
            loadError = if (e is UiException) e.text
            else e.message?.lines()?.lastOrNull { it.isNotBlank() }?.substringAfter("ERROR:")?.trim()?.take(200)?.let(UiText::Plain)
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
    // What was chosen when the list opened, for going back to it.
    var before by rememberSaveable(stateSaver = ChoiceSaver) { mutableStateOf(null) }
    var vq by rememberSaveable { mutableStateOf(st[P.videoQuality]) }
    var af by rememberSaveable { mutableStateOf(st[P.audioFormat]) }
    var ac by rememberSaveable { mutableStateOf(st[P.audioConvert]) }
    var aq by rememberSaveable { mutableStateOf(st[P.audioQuality]) }
    var clipStart by rememberSaveable { mutableStateOf("") }
    var clipEnd by rememberSaveable { mutableStateOf("") }
    var vFormat by rememberSaveable { mutableStateOf<String?>(null) }
    var vSound by rememberSaveable { mutableStateOf<String?>(null) }
    var aFormat by rememberSaveable { mutableStateOf<String?>(null) }
    var choosingQuality by rememberSaveable { mutableStateOf(false) }
    var command by rememberSaveable { mutableStateOf("") }
    var advanced by rememberSaveable { mutableStateOf(st[P.sheetAdvanced]) }
    var addFolder by remember { mutableStateOf(false) }
    // Before a playlist is linked, its folders are checked for songs they already have. Unclear ones are asked about.
    var checking by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    // The button was tapped. Checks for lyrics stop then, because the download looks for them too, and only one of them can at a time.
    var starting by remember { mutableStateOf(false) }
    // Only while lyrics are asked for. A part of a song has another length, so it gets none.
    val aboutLyrics = info?.song.takeIf { type == "audio" && lyrics && clipStart.isBlank() && clipEnd.isBlank() }
    var foundLyrics by remember(info) { mutableStateOf<LyricsResult?>(null) }
    LaunchedEffect(aboutLyrics, starting) {
        if (aboutLyrics == null || starting || foundLyrics == LyricsResult.Saved || foundLyrics == LyricsResult.None) return@LaunchedEffect
        foundLyrics = null
        foundLyrics = hasLyrics(aboutLyrics)
    }
    // The same for each song of a playlist.
    val lyricsCheck = rememberSaveable(saver = LyricsCheck.Saver) { LyricsCheck() }
    val playlist = info?.takeIf { it.isPlaylist && PlaylistChoice.canChoose(it) }
    val canCheckLyrics = playlist != null && type == "audio" && lyrics && clipStart.isBlank() && clipEnd.isBlank()
    val chosenSongs = remember(playlist, chosen) { playlist?.entries.orEmpty().filter { it.index in chosen } }
    val checkingLyrics = canCheckLyrics && lyricsCheck.next(chosenSongs) != null
    // Another choice doesn't start it again, so it doesn't end the request that is running.
    val latestChoice by rememberUpdatedState(chosenSongs)
    LaunchedEffect(playlist, checkingLyrics, starting) { if (checkingLyrics && !starting) lyricsCheck.run({ latestChoice }) }
    val growth = remember { Growth() }
    val qualityGrowth = remember { Growth(middle = true) }
    /** Closes the sheet, and the list of songs or streams with it if that's open. */
    suspend fun leave() {
        coroutineScope {
            launch { growth.leave() }
            launch { qualityGrowth.leave() }
            sheetState.hide()
        }
        onQueued()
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
            one to matches.sure + (question.answer.await() ?: return run { starting = false })
        }
        onStarted()
        rememberOptions(o)
        app.downloads.linkAndSync(playlist, links)
        leave()
    }

    // Re-pick the preselected folders whenever the type changes, unless the user chose some that fit.
    LaunchedEffect(type, folders) {
        if (folders.isEmpty()) return@LaunchedEffect // still loading
        if (!userPicked || chosenFolders(destIds, folders, type).isEmpty()) destIds = defaultDestinations(type, folders, st.snapshot).map { it.id }
    }

    val several = type != "command"
    val dests = chosenFolders(destIds, folders, type)
    /** The text [one] with the name of the chosen folder, or [more] with how many there are. */
    @Composable
    fun where(@StringRes one: Int, @StringRes more: Int) = dests.singleOrNull()?.let { stringResource(one, it.name) } ?: stringResource(more, dests.size)
    val visibleFolders = folders.filter { Folders.fits(it.kind, type) }
    val isPlaylist = info?.isPlaylist == true
    val choosable = isPlaylist && type != "command" && PlaylistChoice.canChoose(info!!)
    val allChosen = !choosable || chosen.size == info!!.entries.size
    // A link is always the whole playlist, so it isn't offered once only a part of it is asked for.
    val wantsAll = isPlaylist && type != "command" && allChosen && clipStart.isBlank() && clipEnd.isBlank()
    val linkable = wantsAll && !st[P.privateMode] && PlaylistSync.canLink(info!!)
    // It would have been linked, if only a part of it hadn't been chosen.
    val unlinked = choosable && !allChosen && chosen.isNotEmpty() && keepLinked && firstChoice.size == info!!.entries.size &&
        clipStart.isBlank() && clipEnd.isBlank() && !st[P.privateMode] && PlaylistSync.canLink(info!!)

    // The streams of a single song or video, and what is saved of them.
    val formats = info?.takeIf { type != "command" && !it.isPlaylist }?.formats.orEmpty()
    val wish = Streams.Wish(url, type == "audio", vq, af, ac, st.snapshot)
    val video = vFormat.takeIf { type == "video" }
    val sound = if (type == "video") vSound else aFormat
    val part = clipStart.isNotBlank() || clipEnd.isNotBlank()
    fun about(pick: Streams.Pick?) = when {
        pick != null -> saved(pick, wish, aq, part)
        wish.custom -> UiText(R.string.quality_custom)
        else -> UiText(R.string.quality_suggested)
    }
    val quality = remember(formats, wish, video, sound, aq, part) { about(Streams.choose(formats, wish, video, sound)) }.string()
    // It has its place already while a link that can't be a playlist is looked up.
    val showQuality = formats.isNotEmpty() || (loading && type != "command" && isSingleVideo(url))

    fun start() {
        if (starting) return
        val d = dests.firstOrNull() ?: return
        starting = true
        // Someone who doesn't want whole playlists gets the video of the link as if it had no playlist.
        val onlyVideo = !st[P.playlist] && !allChosen && chosen == firstChoice
        // Without the playlist, such as right after turning the phone, what was chosen before still counts.
        val items = if (info == null) picked.takeIf { type != "command" } else chosen.takeUnless { allChosen || onlyVideo }
        val opts = DownloadOptions(
            type = type, destinationId = d.id, destinationName = d.name, destinationPath = d.path,
            playlistSubfolder = d.playlistSubfolder,
            saveThumbnail = saveThumb, embedThumbnail = embedThumb, sponsorBlock = sponsor, subtitles = subs,
            videoQuality = vq, audioFormat = af, audioConvert = ac, audioQuality = aq,
            downloadPlaylist = if (info == null) st[P.playlist] || items != null else isPlaylist && !onlyVideo,
            playlistItems = items?.let(PlaylistChoice::ranges),
            clipStart = clipStart.ifBlank { null }, clipEnd = clipEnd.ifBlank { null },
            formatId = if (type == "command") null else Streams.request(formats, wish, video, sound),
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
            scope.launch { leave() }
        }
    }

    val download = DownloadAction(
        when {
            dests.isEmpty() -> stringResource(R.string.choose_folder_first)
            choosable && chosen.isEmpty() -> if (type == "video") stringResource(R.string.choose_videos_first) else stringResource(R.string.choose_songs_first)
            checking -> where(R.string.checking_folder, R.string.checking_folders)
            else -> where(R.string.download_to, R.string.download_to_folders)
        },
        enabled = dests.isNotEmpty() && (type != "command" || command.isNotBlank()) && !(choosable && chosen.isEmpty()),
        busy = checking, ready = !loading && !checkingLyrics && (aboutLyrics == null || foundLyrics != null), onClick = ::start,
    )
    val videos = type == "video"
    val songStatus = UiText.joined(
        UiText(R.string.place_of, chosen.size, info?.entries?.size ?: 0), if (canCheckLyrics) lyricsStatus(chosenSongs, lyricsCheck) else null,
    )!!.string()
    // What's above the button, unless that's the row that opens the songs of a playlist.
    val line = when {
        loading -> stringResource(R.string.looking_up_link)
        choosable -> null
        aboutLyrics != null -> when (foundLyrics) {
            null -> stringResource(R.string.looking_for_lyrics)
            LyricsResult.Saved -> stringResource(R.string.lrclib_has_lyrics)
            LyricsResult.None -> stringResource(R.string.no_lyrics_for_song)
            LyricsResult.Failed -> stringResource(R.string.could_not_check_for_lyrics)
        }
        else -> null
    }

    val songsRow: @Composable (Modifier) -> Unit = { modifier ->
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        FooterRow(
            stringResource(if (videos) R.string.videos else R.string.songs), songStatus, modifier,
            start = { Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, null, tint = quiet) }, end = { Icon(Icons.Rounded.ExpandLess, null, tint = quiet) },
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = sheetState,
        // Material pads the content by how far the sheet reaches into the status bar, which changes the sheet's height and
        // so its place. After a fling, that kept a tall sheet moving forever, and a moving sheet ignores taps.
        modifier = Modifier.statusBarsPadding(),
        // The shade of the footer goes down to the edge of the screen, so what's in the sheet keeps out of the insets itself.
        contentWindowInsets = { WindowInsets(0) },
    ) {
        // The button stays in view below the options.
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = Dimens.RowInset).padding(bottom = Dimens.Gutter),
            verticalArrangement = Arrangement.spacedBy(Dimens.Gutter),
        ) {
            // --- media preview
            when {
                // As high as what comes there. The line above the button says what it's doing.
                loading -> Box(Modifier.fillMaxWidth().height(68.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp) }
                info != null -> MediaHeader(info!!)
                else -> Column {
                    Text(url, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    loadError?.let { Text(UiText(R.string.preview_unavailable, it).string(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            }

            // --- type
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("audio" to stringResource(R.string.audio), "video" to stringResource(R.string.video), "command" to stringResource(R.string.command)).forEachIndexed { i, (v, label) ->
                    SegmentedButton(
                        selected = type == v, onClick = { type = v },
                        shape = SegmentedButtonDefaults.itemShape(i, 3),
                    ) { Text(label) }
                }
            }

            // --- destination: the headline feature
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                Text(stringResource(R.string.save_to), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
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
                    AssistChip(onClick = { addFolder = true }, label = { Text(stringResource(R.string.new_folder)) }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) })
                }
                // Without a folder, the button below says to choose one.
                if (dests.isNotEmpty()) Hint(dests.map { Storage.display(it.path).string() }.joinToString("\n"))
            }

            // --- quick options
            Column {
                if (type != "command") {
                    FileToggles(saveThumb, { saveThumb = it }, embedThumb, { embedThumb = it }, sponsor, { sponsor = it })
                    if (type == "video") SubtitlesToggle(subs) { subs = it } else LyricsToggle(lyrics) { on ->
                        lyrics = on
                        if (on) lyricsCheck.retry()
                    }
                }
                if (linkable && dests.isNotEmpty()) {
                    ToggleLine(where(R.string.keep_linked_to, R.string.keep_linked_to_folders), keepLinked) { keepLinked = it }
                    if (keepLinked) Hint(stringResource(R.string.keep_linked_text))
                }
                if (unlinked) Hint(stringResource(R.string.link_whole_playlist))
                // Opened to link a playlist, so say why this one can't be.
                else if (folder != null && !linkable) info?.let { i ->
                    when {
                        !i.isPlaylist -> Hint(stringResource(R.string.link_no_playlist))
                        PlaylistSync.isMix(i.url) -> Hint(stringResource(R.string.link_mix))
                        st[P.privateMode] -> Hint(stringResource(R.string.link_private_mode))
                        wantsAll -> Hint(stringResource(R.string.link_impossible))
                        !allChosen && chosen.isNotEmpty() -> Hint(stringResource(R.string.link_whole_playlist))
                    }
                }
            }

            if (type == "command") {
                Column(verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                    if (templates.isNotEmpty()) {
                        Text(stringResource(R.string.saved_commands), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                            templates.forEach { t -> AssistChip(onClick = { command = t.template }, label = { Text(t.name) }) }
                        }
                    }
                    OutlinedTextField(
                        command, { command = it }, label = { Text(stringResource(R.string.command_arguments)) },
                        placeholder = { Text("-f bestaudio -x --audio-format flac") }, modifier = Modifier.fillMaxWidth(), minLines = 2,
                    )
                }
            }

            if (showQuality) QualityRow(
                if (formats.isEmpty()) stringResource(R.string.looking_up) else quality,
                Modifier.onGloballyPositioned(qualityGrowth::lineIsAt)
                    .clickable(enabled = formats.isNotEmpty(), onClickLabel = stringResource(R.string.choose)) { behind.clearFocus(); choosingQuality = true },
            )

            // --- advanced
            if (type != "command") {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { advanced = !advanced; st.set(P.sheetAdvanced, advanced) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.group_advanced), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Icon(if (advanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                }
                AnimatedVisibility(advanced) {
                    Column(verticalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                        // The list of streams takes the place of the preferred format.
                        if (type == "audio") AudioChoices(af.takeUnless { showQuality }, { af = it }, ac, { ac = it }, aq, { aq = it })
                        else VideoChoices(vq) { vq = it; vFormat = null }
                        Labeled(stringResource(R.string.download_part)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                                OutlinedTextField(clipStart, { clipStart = it }, label = { Text(stringResource(R.string.part_from)) }, placeholder = { Text("0:30") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(clipEnd, { clipEnd = it }, label = { Text(stringResource(R.string.part_to)) }, placeholder = { Text("2:00") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        val bottom = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
        if (keyboardFillsWindow()) Spacer(Modifier.windowInsetsBottomHeight(bottom))
        else SheetFooter(bottom) {
            if (choosable) songsRow(Modifier.onGloballyPositioned(growth::lineIsAt).clickable(onClickLabel = stringResource(R.string.choose)) { before = chosen; choosing = true })
            else line?.let { FooterText(it) }
            DownloadButton(download, if (choosable || line != null) Modifier else Modifier.padding(top = Dimens.Gutter))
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

    if (choosing && choosable) {
        GrowingPage(growth, BottomSheetDefaults.ContainerColor, onClosed = { choosing = false }, line = { songsRow(Modifier.background(FooterColor)) }) { close ->
            ChooseSongsPage(
                info!!, chosen, before ?: chosen, videos, songStatus, if (canCheckLyrics) lyricsCheck.results else null, download,
                onChoose = { picked = it }, onClose = close,
            )
        }
    }

    if (choosingQuality && formats.isNotEmpty()) {
        val color = BottomSheetDefaults.ContainerColor
        GrowingPage(qualityGrowth, color, onClosed = { choosingQuality = false }, line = { QualityRow(quality, Modifier.background(color)) }) { close ->
            QualityPage(
                formats, type == "audio", video, sound, remember(formats, wish, aq, part) { about(Streams.suggest(formats, wish)) }.string(), quality,
                moreSurround = ShortRoute.isYouTube(url), download,
                onChoose = { v, s -> if (type == "video") { vFormat = v; vSound = s } else aFormat = s }, onClose = close,
            )
        }
    }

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
                if (info.isPlaylist) pluralStringResource(R.plurals.items, info.entries.size, info.entries.size) else null,
            ).joinToString(" · ")
            if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Suppress("unused") private val keepTemplate = CommandTemplate::class
@Suppress("unused") private val keepTextButton: @Composable () -> Unit = { TextButton({}) {} }
