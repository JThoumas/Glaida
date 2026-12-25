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
import androidx.compose.material.icons.rounded.Edit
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
import app.glaida.data.db.CommandTemplate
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
import app.glaida.update.UpdateResult
import app.glaida.update.YtDlpUpdater
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Page(val id: String, val title: String, val summary: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val pages = listOf(
    Page("general", "General", "Default folders, playlists, archive, Home, navigation", Icons.Rounded.Tune),
    Page("format", "Format & quality", "Video, audio, sorting, size limits", Icons.Rounded.Code),
    Page("storage", "Naming & storage", "File names and subfolders", Icons.Rounded.Storage),
    Page("subtitles", "Subtitles", "Languages, embedding, conversion", Icons.Rounded.Subtitles),
    Page("sponsorblock", "SponsorBlock", "Skip or mark sponsor segments", Icons.Rounded.Shield),
    Page("network", "Network", "Proxy, download speed, cookies", Icons.Rounded.Wifi),
    Page("commands", "Custom commands", "Saved yt-dlp argument templates", Icons.Rounded.Cloud),
    Page("ytdlp", "yt-dlp updates", "Channel, schedule, version", Icons.Rounded.Update),
    Page("updates", "App updates", "New versions of Glaida", Icons.Rounded.SystemUpdate),
    Page("player", "Player", "Style, size, background, colors, volume slider", Icons.Rounded.MusicNote),
    Page("appearance", "Appearance", "Theme, colors, palette", Icons.Rounded.Palette),
    Page("about", "About", "Version, license and credits", Icons.Rounded.Info),
)

@Composable
fun SettingsHome(onOpen: (String) -> Unit) {
    PageScaffold("Settings", onBack = null) {
        GroupCard {
            pages.forEach { NavRow(it.title, it.summary, it.icon) { onOpen(it.id) } }
        }
    }
}

@Composable
fun SettingsPage(id: String, onBack: () -> Unit, onOpen: (String) -> Unit, onOpenCookies: () -> Unit, onOpenLicense: (String) -> Unit) {
    val title = if (id == "licenses") "Licenses" else pages.firstOrNull { it.id == id }?.title ?: "Settings"
    PageScaffold(title, onBack) {
        when (id) {
            "general" -> GeneralPage()
            "format" -> FormatPage()
            "storage" -> StoragePage()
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
    var showArchive by remember { mutableStateOf(false) }
    GroupCard("Downloading") {
        SwitchRow("Configure before downloading", P.configureBefore, "Show the folder and options sheet for every link")
        ChoiceRow("Default type", P.defaultType, listOf("audio" to "Audio", "video" to "Video"))
        SwitchRow("Download playlists", P.playlist, "When a link is a playlist, offer the whole playlist")
        SwitchRow("Skip link preview", P.disablePreview, "Don't look the link up first (faster, but no title or format info)")
        SwitchRow("Allow mobile data", P.allowCellular)
        SwitchRow("Notifications", P.notifications)
        SwitchRow("Private mode", P.privateMode, "Don't save history or use the download archive")
    }
    GroupCard("Default folders") {
        DefaultFolderRow("Default audio folder", P.defaultAudioDestination, "audio")
        DefaultFolderRow("Default video folder", P.defaultVideoDestination, "video")
    }
    GroupCard("Home & navigation") {
        SwitchRow("Linked playlists on Home", P.homeLinkedPlaylists, "Show the folders that have linked playlists, with a Sync button")
        SwitchRow("Recently downloaded on Home", P.homeRecent, "Show the last songs and videos you downloaded")
        SwitchRow("Navigation bar in folders", P.folderNavBar, "Also show Home, Folders, History and Settings inside a folder")
    }
    GroupCard("Avoid duplicates") {
        SwitchRow("Download archive", P.archive, "Remember what you've downloaded and skip it next time")
        RowScaffold("Manage archive", "See how many items are remembered, or start fresh", onClick = { showArchive = true })
    }
    GroupCard("Artwork & metadata") {
        SwitchRow("Save thumbnail as a file", P.saveThumbnail)
        SwitchRow("Embed thumbnail as cover art", P.embedThumbnail)
        SwitchRow("Crop cover art to a square", P.cropArtwork, "Audio only. Fits square album-art grids in music players.")
        SwitchRow("Embed metadata", P.embedMetadata, "Title, artist, album and date tags")
    }
    if (showArchive) {
        val file = Files.archiveFile(ctx)
        var count by remember { mutableStateOf(if (file.exists()) file.readLines().count { it.isNotBlank() } else 0) }
        AlertDialog(
            onDismissRequest = { showArchive = false },
            title = { Text("Download archive") },
            text = { Text("$count item${if (count == 1) "" else "s"} remembered. Clearing lets them be downloaded again.") },
            confirmButton = { TextButton({ file.delete(); count = 0; showArchive = false }, enabled = count > 0) { Text("Clear archive") } },
            dismissButton = { TextButton({ showArchive = false }) { Text("Close") } },
        )
    }
}

@Composable
private fun FormatPage() {
    val st = LocalSettingsState.current
    GroupCard("Video") {
        ChoiceRow(
            "Preference", P.videoPreference,
            listOf("compat" to "Compatibility (MP4 / H.264)", "quality" to "Quality (best codec available)"),
        )
        ChoiceRow(
            "Maximum resolution", P.videoQuality,
            listOf("best" to "Best available", "2160" to "2160p (4K)", "1440" to "1440p", "1080" to "1080p", "720" to "720p", "480" to "480p", "360" to "360p", "worst" to "Lowest"),
        )
        SwitchRow("AV1 hardware decoding", P.av1Hardware, "Allow AV1 when quality is preferred")
        SwitchRow("Merge into MKV", P.mergeToMkv)
        SwitchRow("Keep multiple audio tracks", P.mergeMultiAudio)
    }
    GroupCard("Audio") {
        ChoiceRow("Format", P.audioFormat, listOf("m4a" to "M4A (AAC)", "opus" to "Opus"))
        ChoiceRow("Convert to", P.audioConvert, listOf("none" to "Don't convert", "mp3" to "MP3", "m4a" to "M4A"))
        ChoiceRow("Quality", P.audioQuality, listOf("320", "256", "192", "128", "96", "64", "32").map { it to "$it kbps" })
    }
    GroupCard("Advanced") {
        SwitchRow("Choose formats per download", P.formatSelection, "Adds a stream list to the Advanced section of the sheet")
        SwitchRow("Custom format sorting", P.formatSorting)
        TextPrefRow("Sorting rule", P.formatSortingValue, hint = "res:1080,vcodec:h264", enabled = st[P.formatSorting])
        SwitchRow("Custom format expression", P.customFormat)
        TextPrefRow("Format expression", P.customFormatValue, hint = "bv*+ba/b", enabled = st[P.customFormat])
        TextPrefRow("Maximum file size", P.maxFileSize, hint = "200M", summary = st[P.maxFileSize].ifBlank { "No limit" })
    }
}

@Composable
private fun StoragePage() {
    GroupCard("File names") {
        NameTemplateRow()
        SwitchRow("Restrict file names", P.restrictFilenames, "ASCII letters, numbers and underscores only")
        SwitchRow("Number playlist items", P.playlistIndexPrefix, "Prefix files with their position, like “03 - Title”")
    }
    GroupCard("Subfolders") {
        SwitchRow("Folder per site", P.subdirExtractor, "Adds a YouTube / SoundCloud / … folder inside the destination")
        RowScaffold("Playlist subfolders", "Set per folder, in the Folders tab")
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
        current?.let { "${it.name} · ${Storage.display(it.path)}" } ?: "None: uses the folder you picked last",
        onClick = { open = true },
    ) {
        Box {
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(
                    text = { Text("None") },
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
    RowScaffold("Name template", preset?.second ?: "Custom: $value", onClick = { open = true }) {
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
            title = { Text("Custom name template") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                    OutlinedTextField(text, { text = it }, singleLine = true, placeholder = { Text("%(uploader)s - %(title).200B") })
                    Text(
                        "A yt-dlp output template, without the extension. Fields: %(title)s, %(id)s, %(uploader)s, %(upload_date)s, …",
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
        SwitchRow("Download subtitles", P.subtitles, "Follows your last choice when you download a video")
        SwitchRow("Embed in video", P.embedSubtitles)
        SwitchRow("Keep the subtitle file too", P.keepSubtitles, enabled = st[P.embedSubtitles])
        TextPrefRow("Languages", P.subLangs, hint = "en.*,.*-orig")
        SwitchRow("Auto-generated captions", P.autoSubtitles)
        SwitchRow("Auto-translated captions", P.translatedSubs)
        ChoiceRow(
            "Convert to", P.convertSubs,
            listOf("none" to "Keep original", "srt" to "SRT", "vtt" to "VTT", "ass" to "ASS", "lrc" to "LRC"),
        )
    }
}

private val sponsorCategories = listOf(
    "sponsor" to "Sponsor", "intro" to "Intro / intermission", "outro" to "Outro / credits",
    "selfpromo" to "Self-promotion", "interaction" to "Interaction reminder", "preview" to "Preview / recap",
    "filler" to "Filler tangent", "music_offtopic" to "Non-music in music videos",
)

@Composable
private fun SponsorBlockPage() {
    val st = LocalSettingsState.current
    val rules = remember(st[P.sponsorBlockRules]) {
        st[P.sponsorBlockRules].split(';').mapNotNull { r -> r.split('=').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
    }
    GroupCard { SwitchRow("Enable SponsorBlock", P.sponsorBlock, "Uses community data from sponsor.ajay.app") }
    GroupCard("Per category") {
        sponsorCategories.forEach { (key, label) ->
            Column(Modifier.padding(horizontal = Dimens.RowInset, vertical = Dimens.Inner)) {
                Text(label, style = MaterialTheme.typography.titleMedium)
                ChipChoice(
                    listOf("off" to "Off", "mark" to "Mark chapter", "remove" to "Remove"),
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
    GroupCard("Connection") {
        SwitchRow("Proxy", P.proxy, "Connect to sites through another server")
        TextPrefRow(
            "Proxy address", P.proxyUrl, hint = "socks5://127.0.0.1:1080", enabled = st[P.proxy],
            description = "The server to connect through",
        )
        SwitchRow("Force IPv4", P.forceIpv4, "Try this if a site doesn't load or refuses downloads")
        SwitchRow("Custom user agent", P.customUserAgent, "Tell sites that Glaida is another browser")
        TextPrefRow("User agent", P.userAgent, enabled = st[P.customUserAgent], description = "The browser name that sites get to see")
    }
    GroupCard("Download speed") {
        SpeedLimitRow()
        ChoiceRow(
            "Multi-threaded download", P.concurrentFragments,
            listOf("1" to "Off", "4" to "4 parts", "8" to "8 parts", "16" to "16 parts"),
            enabled = !st[P.aria2c],
            description = if (st[P.aria2c]) "Not used while aria2c is on, which does this itself" else "Downloads several parts of a file at once",
        )
        SwitchRow("Use aria2c", P.aria2c, "External downloader; can be faster for large files")
    }
    GroupCard("Accounts") {
        SwitchRow("Use cookies", P.cookies, "Needed for age-restricted or members-only videos")
        RowScaffold("Sign in & export cookies", "Log in with the built-in browser", onClick = onOpenCookies)
    }
}

@Composable
private fun CommandsPage() {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val list by app.db.commands().observeAll().collectAsState(emptyList())
    var editing by remember { mutableStateOf<CommandTemplate?>(null) }
    GroupCard {
        if (list.isEmpty()) RowScaffold("No templates yet", "Save yt-dlp arguments you reuse, then pick them from the Command tab.")
        list.forEach { t ->
            RowScaffold(t.name, t.template) {
                Row {
                    IconButton({ editing = t }) { Icon(Icons.Rounded.Edit, "Edit") }
                    IconButton({ scope.launch { app.db.commands().delete(t) } }) { Icon(Icons.Rounded.Delete, "Delete") }
                }
            }
        }
        RowScaffold("Add template", onClick = { editing = CommandTemplate(name = "", template = "") }) {
            Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
    editing?.let { t ->
        var name by remember(t) { mutableStateOf(t.name) }
        var tpl by remember(t) { mutableStateOf(t.template) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (t.id == 0L) "New template" else "Edit template") },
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
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(ready) {
        if (ready) version = withContext(Dispatchers.IO) { runCatching { YoutubeDL.getInstance().versionName(app) }.getOrNull() ?: "unknown" }
    }
    GroupCard("Installed") {
        RowScaffold("yt-dlp version", if (ready) version else "Starting engine…")
        val last = st[P.ytdlpLastUpdate]
        RowScaffold("Last updated", if (last == 0L) "Never (using the bundled version)" else java.text.DateFormat.getDateTimeInstance().format(java.util.Date(last)))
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
                    it, Modifier.padding(top = Dimens.Inner),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    GroupCard("Automatic updates") {
        SwitchRow("Update in the background", P.ytdlpAutoUpdate, "Checks for yt-dlp updates")
        ChoiceRow("Channel", P.ytdlpChannel, listOf("stable" to "Stable", "nightly" to "Nightly (fixes land first)", "master" to "Master"))
        ChoiceRow("Check", P.ytdlpInterval, listOf("daily" to "Every day", "weekly" to "Every week", "monthly" to "Every month"))
    }
}

private val accents = listOf(0xFF5B7CFA, 0xFF7C4DFF, 0xFFE91E63, 0xFFF4511E, 0xFFFFA000, 0xFF2E9E5B, 0xFF00ACC1, 0xFF8D6E63, 0xFF607D8B)

@Composable
private fun PlayerPage() {
    GroupCard("Player") {
        ChoiceRow("Style", P.playerStyle, listOf("modern" to "Modern", "classic" to "Classic"))
        ChoiceRow("Size", P.playerSize, listOf("full" to "Full screen", "sheet" to "Expanded sheet"))
        ChoiceRow(
            "Background", P.playerBackground,
            listOf("gradient" to "Gradient from the cover", "solid" to "Solid theme color", "black" to "Black"),
        )
        SwitchRow("Colors from the cover", P.playerCoverColors, "Color the seek bar and buttons to match each song's cover")
        SwitchRow("Volume slider", P.playerVolume)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearancePage() {
    val st = LocalSettingsState.current
    GroupCard("Theme") {
        ChoiceRow("Dark theme", P.darkTheme, listOf("system" to "Follow system", "on" to "On", "off" to "Off"))
        SwitchRow("Pure black", P.pureBlack, "True black backgrounds in dark mode (OLED)")
        SwitchRow("High contrast", P.highContrast)
    }
    GroupCard("Color") {
        SwitchRow("Dynamic color", P.dynamicColor, "Use your wallpaper's colors (Android 12+)")
        ChoiceRow(
            "Palette style", P.paletteStyle,
            listOf("tonal" to "Tonal spot", "vibrant" to "Vibrant", "fruit" to "Fruit salad", "neutral" to "Neutral", "mono" to "Monochrome"),
        )
        Column(Modifier.padding(horizontal = Dimens.RowInset, vertical = Dimens.Inner)) {
            Text("Accent", style = MaterialTheme.typography.titleMedium)
            Text(
                if (st[P.dynamicColor] && android.os.Build.VERSION.SDK_INT >= 31) "Turn off dynamic color to use these" else "Used to build the palette",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
    "auto" to "Download automatically",
    "wifi" to "Download on Wi-Fi only",
    "check" to "Only tell me",
    "off" to "Don't check",
)

@Composable
private fun AppUpdatesPage() {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val checking by app.updater.checking.collectAsState()
    var message by remember { mutableStateOf<String?>(null) }
    AppUpdateCard()
    GroupCard {
        RowScaffold("Installed version", BuildConfig.VERSION_NAME)
        ChoiceRow("New versions", P.appUpdateMode, appUpdateModes)
        RowScaffold(
            "Check now", message ?: "Asks GitHub for the newest version",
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
        RowScaffold("Powered by", "yt-dlp, FFmpeg, aria2, and the youtubedl-android library")
        RowScaffold("Made for", "Downloading media straight into the folders your music and video players scan")
        RowScaffold("Responsible use", "Only download content you have the right to save.")
    }
    GroupCard("License") {
        RowScaffold(
            "Copyright (C) 2026 JThoumas",
            "Glaida is free software. You may share and change it under the GNU General Public License, version 3. It comes with no warranty.",
        )
        RowScaffold("Licenses", "The full license, and the software Glaida is built with", onClick = onOpenLicenses) {
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        RowScaffold("Source code", "github.com/JThoumas/Glaida", onClick = { runCatching { uris.openUri("https://github.com/JThoumas/Glaida") } })
    }
}
