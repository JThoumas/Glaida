package app.glaida.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import app.glaida.BuildConfig
import app.glaida.data.Folders
import app.glaida.data.P
import app.glaida.data.Pref
import app.glaida.data.Storage
import app.glaida.data.UiText
import app.glaida.data.db.CommandTemplate
import app.glaida.data.string
import app.glaida.download.Files
import app.glaida.ui.common.AppUpdateCard
import app.glaida.ui.common.ChipChoice
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.GroupCard
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.NavRow
import app.glaida.ui.common.PageScaffold
import app.glaida.ui.common.RowScaffold
import app.glaida.ui.common.SwitchRow
import app.glaida.ui.common.TextPrefRow
import app.glaida.ui.common.ChoiceRow
import app.glaida.ui.common.SettingsState
import app.glaida.ui.common.count
import app.glaida.ui.folders.ago
import app.glaida.ui.player.EqualizerPage
import app.glaida.ui.sheet.AUDIO_QUALITIES
import app.glaida.update.UpdateResult
import app.glaida.update.YtDlpUpdater
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The [summary] is what the page is set to now, or what it holds if the title doesn't say. */
private class Page(
    val id: String, val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val summary: (SettingsState) -> String? = { null },
)

private fun onOff(on: Boolean) = if (on) "On" else "Off"

private fun nameOf(options: List<Pair<String, String>>, value: String) = options.firstOrNull { it.first == value }?.second ?: value

private val pages = listOf(
    Page("general", "General", Icons.Rounded.Tune) { "Default folders · Mobile data · Home" },
    Page("format", "Format & quality", Icons.Rounded.Code),
    Page("storage", "File names & subfolders", Icons.Rounded.DriveFileRenameOutline),
    Page("space", "Storage management", Icons.Rounded.Storage) { "Space used · Caches" },
    Page("subtitles", "Subtitles", Icons.Rounded.Subtitles) { onOff(it[P.subtitles]) },
    Page("sponsorblock", "SponsorBlock", Icons.Rounded.Shield) { onOff(it[P.sponsorBlock]) },
    Page("network", "Network", Icons.Rounded.Wifi) { "Speed limit · Proxy · Sign-in" },
    Page("commands", "Custom commands", Icons.Rounded.Cloud),
    Page("ytdlp", "yt-dlp updates", Icons.Rounded.Update) { "Keeps downloads working when sites change" },
    Page("updates", "App updates", Icons.Rounded.SystemUpdate) { nameOf(appUpdateModes, it[P.appUpdateMode]) },
    Page("equalizer", "Equalizer", Icons.Rounded.Equalizer) { onOff(it[P.eqOn]) },
    Page("player", "Player", Icons.Rounded.MusicNote) { "${nameOf(playerStyles, it[P.playerStyle])} · ${nameOf(playerSizes, it[P.playerSize])}" },
    Page("appearance", "Appearance", Icons.Rounded.Palette),
    Page("about", "About", Icons.Rounded.Info) { "Version ${BuildConfig.VERSION_NAME}" },
)

@Composable
fun SettingsHome(onOpen: (String) -> Unit) {
    val st = LocalSettingsState.current
    var equalizer by rememberSaveable { mutableStateOf(false) }
    PageScaffold("Settings", onBack = null) {
        GroupCard {
            // The equalizer is the same page that opens over the player.
            pages.forEach { NavRow(it.title, it.summary(st), it.icon) { if (it.id == "equalizer") equalizer = true else onOpen(it.id) } }
        }
    }
    if (equalizer) EqualizerPage(onDismiss = { equalizer = false })
}

@Composable
fun SettingsPage(
    id: String, onBack: () -> Unit, onOpen: (String) -> Unit, onOpenCookies: () -> Unit, onOpenLicense: (String) -> Unit, onOpenFolder: (Long) -> Unit,
) {
    val title = if (id == "licenses") "Licenses" else pages.firstOrNull { it.id == id }?.title ?: "Settings"
    PageScaffold(title, onBack) {
        when (id) {
            "general" -> GeneralPage()
            "format" -> FormatPage()
            "storage" -> StoragePage()
            "space" -> StorageUsePage(onOpenFolder)
            "subtitles" -> SubtitlesPage()
            "sponsorblock" -> SponsorBlockPage()
            "network" -> NetworkPage(onOpenCookies)
            "commands" -> CommandsPage()
            "ytdlp" -> YtDlpPage()
            "updates" -> AppUpdatesPage()
            "player" -> PlayerPage()
            "appearance" -> AppearancePage()
            "about" -> AboutPage(onOpenLicenses = { onOpen("licenses") })
            "licenses" -> LicensesPage(onOpenLicense)
        }
    }
}

@Composable
private fun GeneralPage() {
    val ctx = LocalContext.current
    val st = LocalSettingsState.current
    val scope = rememberCoroutineScope()
    val archive = remember { Files.archiveFile(ctx) }
    var showArchive by remember { mutableStateOf(false) }
    // Null while counting. Downloads can add to it while this page is open, so it's counted again for the dialog.
    var remembered by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(showArchive) {
        if (showArchive || remembered == null) remembered = withContext(Dispatchers.IO) { rememberedDownloads(archive) }
    }
    GroupCard("Downloading") {
        SwitchRow("Show options before downloading", P.configureBefore)
        ChoiceRow(
            "Default download type", P.defaultType, listOf("audio" to "Audio", "video" to "Video"),
            // The sheet remembers a command too. Without the sheet, audio is downloaded instead.
            summary = if (st[P.defaultType] != "command") null else if (st[P.configureBefore]) "Command" else "Audio",
        )
        SwitchRow("Download whole playlists", P.playlist)
        SwitchRow("Skip link preview", P.disablePreview, "Faster, but hides the title and playlist options")
        SwitchRow("Download over mobile data", P.allowCellular)
        SwitchRow("Download notifications", P.notifications)
        SwitchRow("Private mode", P.privateMode, "Turns off history and the duplicate check")
    }
    GroupCard("Default folders") {
        DefaultFolderRow("Default audio folder", P.defaultAudioDestination, "audio")
        DefaultFolderRow("Default video folder", P.defaultVideoDestination, "video")
    }
    GroupCard("Home & navigation") {
        SwitchRow("Linked playlists on Home", P.homeLinkedPlaylists)
        SwitchRow("Recently downloaded on Home", P.homeRecent)
        SwitchRow("Show navigation bar in folders", P.folderNavBar)
    }
    GroupCard("Avoid duplicates") {
        SwitchRow("Skip what's already downloaded", P.archive, "Also skips files you've deleted")
        RowScaffold(
            "Remembered downloads", when (remembered) { null -> "…"; 0 -> "None"; else -> "$remembered" },
            onClick = if ((remembered ?: 0) > 0) ({ showArchive = true }) else null,
        )
    }
    GroupCard("Covers & tags") {
        SwitchRow("Save cover as image file", P.saveThumbnail)
        SwitchRow("Add cover to file", P.embedThumbnail)
        SwitchRow("Square covers for audio", P.cropArtwork)
        SwitchRow("Add title, artist and album to file", P.embedMetadata)
        SwitchRow("Get lyrics for audio", P.getLyrics, "Looks up each song on lrclib.net")
    }
    if (showArchive) {
        val n = remembered ?: 0
        AlertDialog(
            onDismissRequest = { showArchive = false },
            title = { Text("Remembered downloads") },
            text = { Text("Clear ${count(n, "item")}? ${if (n == 1) "It" else "They"} can then be downloaded again.") },
            confirmButton = {
                TextButton({ showArchive = false; scope.launch { remembered = withContext(Dispatchers.IO) { archive.delete(); rememberedDownloads(archive) } } }) { Text("Clear") }
            },
            dismissButton = { TextButton({ showArchive = false }) { Text("Cancel") } },
        )
    }
}

/** How many items yt-dlp noted in [archive], one per line. */
internal fun rememberedDownloads(archive: File): Int = if (archive.exists()) archive.useLines { l -> l.count { it.isNotBlank() } } else 0

@Composable
private fun FormatPage() {
    val st = LocalSettingsState.current
    GroupCard("Video") {
        ChoiceRow(
            "Video priority", P.videoPreference,
            listOf("compat" to "Compatibility (MP4, H.264)", "quality" to "Best quality"),
            description = "Usually limited to 1080p".takeIf { st[P.videoPreference] == "compat" },
        )
        ChoiceRow(
            "Maximum resolution", P.videoQuality,
            listOf("best" to "Best available", "2160" to "2160p (4K)", "1440" to "1440p", "1080" to "1080p", "720" to "720p", "480" to "480p", "360" to "360p", "worst" to "Lowest"),
        )
        SwitchRow("Allow AV1 video", P.av1Hardware, "Older phones may not play it smoothly")
        SwitchRow("Save videos as MKV", P.mergeToMkv)
        SwitchRow("Keep all audio tracks", P.mergeMultiAudio, "Makes files larger")
    }
    GroupCard("Audio") {
        ChoiceRow("Preferred format", P.audioFormat, listOf("m4a" to "M4A (AAC)", "opus" to "Opus", "best" to "Best available"))
        ChoiceRow("Convert to", P.audioConvert, listOf("none" to "Off", "mp3" to "MP3", "m4a" to "M4A"))
        if (st[P.audioConvert] != "none") ChoiceRow("Quality", P.audioQuality, AUDIO_QUALITIES.map { (value, label) -> value to if (value.isBlank()) label else "$label kbps" })
    }
    GroupCard("Advanced") {
        SwitchRow("Custom format sorting", P.formatSorting, "Replaces the video priority")
        TextPrefRow("Sorting rule", P.formatSortingValue, hint = "res:1080,vcodec:h264", enabled = st[P.formatSorting])
        SwitchRow("Custom format expression", P.customFormat, "Replaces the format and resolution")
        TextPrefRow("Format expression", P.customFormatValue, hint = "bv*+ba/b", enabled = st[P.customFormat])
        TextPrefRow("Skip files larger than", P.maxFileSize, hint = "200M", summary = st[P.maxFileSize].ifBlank { "No limit" })
    }
}

@Composable
private fun StoragePage() {
    GroupCard("File names") {
        NameTemplateRow()
        SwitchRow("Replace spaces and special characters", P.restrictFilenames)
        SwitchRow("Number playlist files", P.playlistIndexPrefix)
    }
    GroupCard("Subfolders") {
        SwitchRow("Subfolder for each site", P.subdirExtractor)
        RowScaffold("Subfolder for each playlist", "Set for each folder in the Folders tab")
    }
}

/** Picks which saved folder downloads of [type] go to first (D6). Only folders that take [type] are offered. */
@Composable
private fun DefaultFolderRow(title: String, pref: Pref<Long>, type: String) {
    val app = LocalApp.current
    val st = LocalSettingsState.current
    val all by app.db.destinations().observeAll().collectAsState(emptyList())
    val fitting = all.filter { Folders.fits(it.kind, type) }
    val current = fitting.firstOrNull { it.id == st[pref] }
    var open by remember { mutableStateOf(false) }
    RowScaffold(
        title,
        current?.let { "${it.name} · ${Storage.display(it.path)}" } ?: "Last used folder",
        onClick = { open = true },
    ) {
        Box {
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(
                    text = { Text("Last used folder") },
                    trailingIcon = { if (current == null) Icon(Icons.Rounded.Check, null) },
                    onClick = { st.set(pref, -1L); open = false },
                )
                fitting.forEach { d ->
                    DropdownMenuItem(
                        text = { Column { Text(d.name); Text(Storage.display(d.path), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
                        trailingIcon = { if (current?.id == d.id) Icon(Icons.Rounded.Check, null) },
                        onClick = { st.set(pref, d.id); open = false },
                    )
                }
                if (fitting.isEmpty()) DropdownMenuItem(text = { Text("No ${type} folders yet. Add one in the Folders tab.") }, onClick = { open = false }, enabled = false)
            }
        }
    }
}

/** yt-dlp output templates offered by name (D9); anything else is shown as Custom. */
private val namePresets = listOf("%(title).200B" to "Title", "%(title).200B [%(id)s]" to "Title [ID]")

@Composable
private fun NameTemplateRow() {
    val st = LocalSettingsState.current
    val value = st[P.outputTemplate]
    val preset = namePresets.firstOrNull { it.first == value }
    var open by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    RowScaffold("File name", preset?.second ?: value, onClick = { open = true }) {
        Box {
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                namePresets.forEach { (tpl, label) ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        trailingIcon = { if (preset?.first == tpl) Icon(Icons.Rounded.Check, null) },
                        onClick = { st.set(P.outputTemplate, tpl); open = false },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Custom…") },
                    trailingIcon = { if (preset == null) Icon(Icons.Rounded.Check, null) },
                    onClick = { open = false; editing = true },
                )
            }
        }
    }
    if (editing) {
        var text by remember { mutableStateOf(value) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Custom file name") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                    OutlinedTextField(text, { text = it }, singleLine = true, placeholder = { Text("%(uploader)s - %(title).200B") })
                    Text(
                        "yt-dlp fields such as %(title)s, %(id)s, %(uploader)s. No extension.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = { TextButton({ st.set(P.outputTemplate, text.trim()); editing = false }, enabled = text.isNotBlank()) { Text("Save") } },
            dismissButton = { TextButton({ editing = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SubtitlesPage() {
    val st = LocalSettingsState.current
    GroupCard {
        // The rest stays usable while this is off, because subtitles can still be turned on for a single download.
        SwitchRow("Download subtitles", P.subtitles)
        SwitchRow("Add to video file", P.embedSubtitles)
        SwitchRow("Also keep subtitle file", P.keepSubtitles, enabled = st[P.embedSubtitles])
        TextPrefRow("Languages", P.subLangs, hint = "en.*,.*-orig", summary = subtitleLanguages(st[P.subLangs]))
        SwitchRow("Auto-generated subtitles", P.autoSubtitles)
        SwitchRow("Auto-translated subtitles", P.translatedSubs)
        ChoiceRow(
            "Convert to", P.convertSubs,
            listOf("none" to "Off", "srt" to "SRT", "vtt" to "VTT", "ass" to "ASS", "lrc" to "LRC"),
        )
    }
}

/** In words for the default and for an empty text, which downloads the English ones. */
internal fun subtitleLanguages(langs: String): String = when (langs.trim()) {
    "" -> "English"
    P.subLangs.default -> "English and original"
    else -> langs
}

private val sponsorCategories = listOf(
    "sponsor" to "Sponsor", "intro" to "Intro", "outro" to "Credits",
    "selfpromo" to "Self-promotion", "interaction" to "“Like and subscribe” reminders", "preview" to "Preview or recap",
    "filler" to "Off-topic parts and jokes", "music_offtopic" to "Non-music parts of music videos",
)

@Composable
private fun SponsorBlockPage() {
    val st = LocalSettingsState.current
    val rules = remember(st[P.sponsorBlockRules]) {
        st[P.sponsorBlockRules].split(';').mapNotNull { r -> r.split('=').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
    }
    GroupCard { SwitchRow("Use SponsorBlock", P.sponsorBlock, "Looks up each video on sponsor.ajay.app") }
    GroupCard("Segments") {
        sponsorCategories.forEach { (key, label) ->
            Column(Modifier.padding(horizontal = Dimens.RowInset, vertical = Dimens.Inner)) {
                Text(label, style = MaterialTheme.typography.titleMedium)
                ChipChoice(
                    listOf("off" to "Keep", "mark" to "Mark as chapter", "remove" to "Cut out"),
                    rules[key] ?: "off",
                    { v ->
                        val updated = rules.toMutableMap().apply { if (v == "off") remove(key) else put(key, v) }
                        st.set(P.sponsorBlockRules, updated.entries.joinToString(";") { "${it.key}=${it.value}" })
                    },
                )
            }
        }
    }
}

@Composable
private fun NetworkPage(onOpenCookies: () -> Unit) {
    val st = LocalSettingsState.current
    val ctx = LocalContext.current
    // Looked up again when signing in turns the cookies on.
    val signedIn = remember(st[P.cookies]) { Files.cookieFile(ctx).length() > 0 }
    GroupCard("Connection") {
        SwitchRow("Proxy", P.proxy)
        TextPrefRow("Proxy address", P.proxyUrl, hint = "socks5://127.0.0.1:1080", enabled = st[P.proxy])
        SwitchRow("Use IPv4 only", P.forceIpv4, "Try this if a site doesn't load")
        SwitchRow("Identify as another browser", P.customUserAgent)
        TextPrefRow("User agent", P.userAgent, enabled = st[P.customUserAgent])
    }
    GroupCard("Download speed") {
        SpeedLimitRow()
        ChoiceRow(
            "Connections per download", P.concurrentFragments,
            listOf("1", "4", "8", "16").map { it to it },
            enabled = !st[P.aria2c],
            summary = "Not used with aria2c".takeIf { st[P.aria2c] },
        )
        SwitchRow("Download with aria2c", P.aria2c, "Can be faster for large files")
    }
    GroupCard("Account") {
        SwitchRow("Download with your account", P.cookies, "For age-restricted and members-only videos")
        RowScaffold("Sign in", if (signedIn) "Cookies saved" else "Not signed in", onClick = onOpenCookies)
    }
}

@Composable
private fun CommandsPage() {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val list by app.db.commands().observeAll().collectAsState(emptyList())
    var editing by remember { mutableStateOf<CommandTemplate?>(null) }
    GroupCard {
        if (list.isEmpty()) RowScaffold("No commands yet", "Saved commands appear under Command when you download")
        list.forEach { t ->
            RowScaffold(t.name, t.template) {
                Row {
                    IconButton({ editing = t }) { Icon(Icons.Rounded.Edit, "Edit") }
                    IconButton({ scope.launch { app.db.commands().delete(t) } }) { Icon(Icons.Rounded.Delete, "Delete") }
                }
            }
        }
        RowScaffold("Add command", onClick = { editing = CommandTemplate(name = "", template = "") }) {
            Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
    editing?.let { t ->
        var name by remember(t) { mutableStateOf(t.name) }
        var tpl by remember(t) { mutableStateOf(t.template) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (t.id == 0L) "New command" else "Edit command") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(tpl, { tpl = it }, label = { Text("yt-dlp arguments") }, minLines = 3, placeholder = { Text("-x --audio-format flac") })
                }
            },
            confirmButton = {
                TextButton({ scope.launch { app.db.commands().upsert(t.copy(name = name.trim(), template = tpl.trim())) }; editing = null }, enabled = name.isNotBlank() && tpl.isNotBlank()) { Text("Save") }
            },
            dismissButton = { TextButton({ editing = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun YtDlpPage() {
    val app = LocalApp.current
    val st = LocalSettingsState.current
    val scope = rememberCoroutineScope()
    val ready by app.ready.collectAsState()
    var version by remember { mutableStateOf("…") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<UiText?>(null) }
    LaunchedEffect(ready) {
        if (ready) version = withContext(Dispatchers.IO) { runCatching { YoutubeDL.getInstance().versionName(app) }.getOrNull() ?: "unknown" }
    }
    GroupCard("Installed") {
        RowScaffold("Version", if (ready) version else "Starting…")
        val last = st[P.ytdlpLastUpdate]
        RowScaffold("Last updated", if (last == 0L) "Never" else java.text.DateFormat.getDateTimeInstance().format(java.util.Date(last)))
        Column(Modifier.fillMaxWidth().padding(horizontal = Dimens.RowInset, vertical = Dimens.Inner)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    enabled = ready && !busy,
                    onClick = {
                        busy = true; message = null
                        scope.launch {
                            try {
                                val result = YtDlpUpdater.updateNow(app, st[P.ytdlpChannel])
                                message = result.message
                                when (result) {
                                    is UpdateResult.Updated -> version = result.version
                                    is UpdateResult.UpToDate -> version = result.version
                                    else -> Unit
                                }
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text("Update now") }
                if (busy) CircularProgressIndicator(Modifier.padding(start = Dimens.Gutter).size(24.dp), strokeWidth = 3.dp)
            }
            message?.let {
                Text(
                    it.string(), Modifier.padding(top = Dimens.Inner),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    GroupCard("Automatic updates") {
        SwitchRow("Update automatically", P.ytdlpAutoUpdate, "Also uses mobile data")
        ChoiceRow("Update channel", P.ytdlpChannel, listOf("stable" to "Stable", "nightly" to "Nightly (newest fixes)", "master" to "Master (least tested)"))
        ChoiceRow("How often to check", P.ytdlpInterval, listOf("daily" to "Daily", "weekly" to "Weekly", "monthly" to "Monthly"))
    }
}

private val accents = listOf(0xFF5B7CFA, 0xFF7C4DFF, 0xFFE91E63, 0xFFF4511E, 0xFFFFA000, 0xFF2E9E5B, 0xFF00ACC1, 0xFF8D6E63, 0xFF607D8B)

private val playerStyles = listOf("modern" to "Modern", "classic" to "Classic")
private val playerSizes = listOf("full" to "Full screen", "sheet" to "Sheet")

@Composable
private fun PlayerPage() {
    GroupCard("Player") {
        ChoiceRow("Style", P.playerStyle, playerStyles)
        ChoiceRow("Size", P.playerSize, playerSizes)
        ChoiceRow(
            "Background", P.playerBackground,
            listOf("gradient" to "Cover gradient", "solid" to "Theme color", "black" to "Black"),
        )
        SwitchRow("Match colors to the cover", P.playerCoverColors)
        SwitchRow("Show volume slider", P.playerVolume)
        SwitchRow("Lyrics", P.playerLyrics, "Swipe up in the player to see them")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearancePage() {
    val st = LocalSettingsState.current
    val canUseWallpaper = android.os.Build.VERSION.SDK_INT >= 31
    // With the wallpaper's colors, Android makes the whole color scheme and these have no effect.
    val unused = "Not used with wallpaper colors".takeIf { st[P.dynamicColor] && canUseWallpaper }
    GroupCard("Theme") {
        ChoiceRow("Dark mode", P.darkTheme, listOf("system" to "Same as system", "on" to "On", "off" to "Off"))
        SwitchRow("Black background in dark mode", P.pureBlack)
        SwitchRow("High contrast", P.highContrast, unused)
    }
    GroupCard("Color") {
        SwitchRow("Use wallpaper colors", P.dynamicColor, if (canUseWallpaper) null else "Needs Android 12")
        ChoiceRow(
            "Color style", P.paletteStyle,
            listOf("tonal" to "Soft", "vibrant" to "Vibrant", "fruit" to "Colorful", "neutral" to "Neutral", "mono" to "Monochrome"),
            description = unused,
        )
        Column(Modifier.padding(horizontal = Dimens.RowInset, vertical = Dimens.Inner)) {
            Text("Accent color", style = MaterialTheme.typography.titleMedium)
            if (unused != null) Text(unused, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(Modifier.padding(top = Dimens.Gap), horizontalArrangement = Arrangement.spacedBy(Dimens.Gap), verticalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                accents.forEach { c ->
                    val argb = c.toInt()
                    val selected = st[P.accent] == argb
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(Color(argb))
                            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                            .clickable { st.set(P.accent, argb) },
                    )
                }
            }
        }
    }
}

private val appUpdateModes = listOf(
    "auto" to "Download on Wi-Fi or mobile data",
    "wifi" to "Download on Wi-Fi only",
    "check" to "Only tell me",
    "off" to "Don't check",
)

@Composable
private fun AppUpdatesPage() {
    val app = LocalApp.current
    val lastCheck = LocalSettingsState.current[P.appUpdateLastCheck]
    val scope = rememberCoroutineScope()
    val checking by app.updater.checking.collectAsState()
    var message by remember { mutableStateOf<UiText?>(null) }
    AppUpdateCard()
    GroupCard {
        RowScaffold("Installed version", BuildConfig.VERSION_NAME)
        ChoiceRow("New versions", P.appUpdateMode, appUpdateModes)
        RowScaffold(
            "Check for updates", message?.string() ?: if (lastCheck == 0L) "Never checked" else "Last checked ${ago(lastCheck)}",
            onClick = if (checking) null else ({
                message = null
                scope.launch { message = app.updater.check(manual = true)?.message }
            }),
        ) { if (checking) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp) }
    }
}

@Composable
private fun AboutPage(onOpenLicenses: () -> Unit) {
    val uris = LocalUriHandler.current
    GroupCard {
        RowScaffold("Glaida", "Version ${BuildConfig.VERSION_NAME}")
        RowScaffold("Uses", "yt-dlp, FFmpeg, aria2, youtubedl-android")
        RowScaffold("Responsible use", "Only download content you have the right to save.")
    }
    GroupCard("License") {
        RowScaffold(
            "Copyright (C) 2026 JThoumas",
            "Free software under the GNU General Public License, version 3 only. You may share and change it under that license. No warranty.",
        )
        RowScaffold("Open-source licenses", onClick = onOpenLicenses) {
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        RowScaffold("Source code", "github.com/JThoumas/Glaida", onClick = { runCatching { uris.openUri("https://github.com/JThoumas/Glaida") } })
    }
}
