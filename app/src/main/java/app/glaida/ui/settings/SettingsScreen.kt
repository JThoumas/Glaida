package app.glaida.ui.settings

import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.glaida.BuildConfig
import app.glaida.R
import app.glaida.data.AppLanguage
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
import app.glaida.ui.common.named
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
    val id: String, @StringRes val title: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val summary: @Composable (SettingsState) -> String? = { null },
)

@Composable
private fun onOff(on: Boolean) = if (on) stringResource(R.string.on) else stringResource(R.string.off)

@Composable
private fun nameOf(options: List<Pair<String, Int>>, value: String) = options.firstOrNull { it.first == value }?.let { stringResource(it.second) } ?: value

private val pages = listOf(
    Page("general", R.string.page_general, Icons.Rounded.Tune) { stringResource(R.string.page_general_text) },
    Page("format", R.string.page_format, Icons.Rounded.Code),
    Page("storage", R.string.page_names, Icons.Rounded.DriveFileRenameOutline),
    Page("space", R.string.page_storage, Icons.Rounded.Storage) { stringResource(R.string.page_storage_text) },
    Page("subtitles", R.string.page_subtitles, Icons.Rounded.Subtitles) { onOff(it[P.subtitles]) },
    Page("sponsorblock", R.string.page_sponsorblock, Icons.Rounded.Shield) { onOff(it[P.sponsorBlock]) },
    Page("network", R.string.page_network, Icons.Rounded.Wifi) { stringResource(R.string.page_network_text) },
    Page("commands", R.string.page_commands, Icons.Rounded.Cloud),
    Page("ytdlp", R.string.page_ytdlp, Icons.Rounded.Update) { stringResource(R.string.page_ytdlp_text) },
    Page("updates", R.string.page_app_updates, Icons.Rounded.SystemUpdate) { nameOf(appUpdateModes, it[P.appUpdateMode]) },
    Page("equalizer", R.string.page_equalizer, Icons.Rounded.Equalizer) { onOff(it[P.eqOn]) },
    Page("player", R.string.page_player, Icons.Rounded.MusicNote) { "${nameOf(playerStyles, it[P.playerStyle])} · ${nameOf(playerSizes, it[P.playerSize])}" },
    Page("appearance", R.string.page_appearance, Icons.Rounded.Palette) { stringResource(R.string.page_appearance_text) },
    Page("about", R.string.page_about, Icons.Rounded.Info) { stringResource(R.string.version_number, BuildConfig.VERSION_NAME) },
)

@Composable
fun SettingsHome(onOpen: (String) -> Unit) {
    val st = LocalSettingsState.current
    var equalizer by rememberSaveable { mutableStateOf(false) }
    PageScaffold(stringResource(R.string.tab_settings), onBack = null) {
        GroupCard {
            // The equalizer is the same page that opens over the player.
            pages.forEach { NavRow(stringResource(it.title), it.summary(st), it.icon) { if (it.id == "equalizer") equalizer = true else onOpen(it.id) } }
        }
    }
    if (equalizer) EqualizerPage(onDismiss = { equalizer = false })
}

@Composable
fun SettingsPage(
    id: String, onBack: () -> Unit, onOpen: (String) -> Unit, onOpenCookies: () -> Unit, onOpenLicense: (String) -> Unit, onOpenFolder: (Long) -> Unit,
) {
    val title = stringResource(if (id == "licenses") R.string.page_licenses else pages.firstOrNull { it.id == id }?.title ?: R.string.tab_settings)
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
    GroupCard(stringResource(R.string.group_downloading)) {
        SwitchRow(stringResource(R.string.options_before_downloading), P.configureBefore)
        ChoiceRow(
            stringResource(R.string.default_download_type), P.defaultType, listOf("audio" to stringResource(R.string.audio), "video" to stringResource(R.string.video)),
            // The sheet remembers a command too. Without the sheet, audio is downloaded instead.
            summary = if (st[P.defaultType] != "command") null else if (st[P.configureBefore]) stringResource(R.string.command) else stringResource(R.string.audio),
        )
        SwitchRow(stringResource(R.string.whole_playlists), P.playlist)
        SwitchRow(stringResource(R.string.skip_preview), P.disablePreview, stringResource(R.string.skip_preview_text))
        SwitchRow(stringResource(R.string.over_mobile_data), P.allowCellular)
        SwitchRow(stringResource(R.string.download_notifications), P.notifications)
        SwitchRow(stringResource(R.string.private_mode), P.privateMode, stringResource(R.string.private_mode_text))
    }
    GroupCard(stringResource(R.string.default_folders)) {
        DefaultFolderRow(stringResource(R.string.default_audio_folder), P.defaultAudioDestination, "audio")
        DefaultFolderRow(stringResource(R.string.default_video_folder), P.defaultVideoDestination, "video")
    }
    GroupCard(stringResource(R.string.home_and_navigation)) {
        SwitchRow(stringResource(R.string.linked_playlists_on_home), P.homeLinkedPlaylists)
        SwitchRow(stringResource(R.string.recent_on_home), P.homeRecent)
        SwitchRow(stringResource(R.string.navigation_bar_in_folders), P.folderNavBar)
    }
    GroupCard(stringResource(R.string.avoid_duplicates)) {
        SwitchRow(stringResource(R.string.skip_downloaded), P.archive, stringResource(R.string.skip_downloaded_text))
        RowScaffold(
            stringResource(R.string.remembered_downloads), when (remembered) { null -> "…"; 0 -> stringResource(R.string.remembered_none); else -> "$remembered" },
            onClick = if ((remembered ?: 0) > 0) ({ showArchive = true }) else null,
        )
    }
    GroupCard(stringResource(R.string.covers_and_tags)) {
        SwitchRow(stringResource(R.string.save_cover_file), P.saveThumbnail)
        SwitchRow(stringResource(R.string.add_cover), P.embedThumbnail)
        SwitchRow(stringResource(R.string.square_covers), P.cropArtwork)
        SwitchRow(stringResource(R.string.add_tags), P.embedMetadata)
        SwitchRow(stringResource(R.string.get_lyrics), P.getLyrics, stringResource(R.string.get_lyrics_text))
        SwitchRow(stringResource(R.string.sync_missing_lyrics), P.syncMissingLyrics, stringResource(R.string.sync_missing_lyrics_text))
    }
    if (showArchive) {
        val n = remembered ?: 0
        AlertDialog(
            onDismissRequest = { showArchive = false },
            title = { Text(stringResource(R.string.remembered_downloads)) },
            text = { Text(pluralStringResource(R.plurals.clear_remembered, n, n)) },
            confirmButton = {
                TextButton({ showArchive = false; scope.launch { remembered = withContext(Dispatchers.IO) { archive.delete(); rememberedDownloads(archive) } } }) { Text(stringResource(R.string.clear)) }
            },
            dismissButton = { TextButton({ showArchive = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** How many items yt-dlp noted in [archive], one per line. */
internal fun rememberedDownloads(archive: File): Int = if (archive.exists()) archive.useLines { l -> l.count { it.isNotBlank() } } else 0

@Composable
private fun FormatPage() {
    val st = LocalSettingsState.current
    GroupCard(stringResource(R.string.video)) {
        ChoiceRow(
            stringResource(R.string.video_priority), P.videoPreference,
            listOf("compat" to stringResource(R.string.priority_compatibility), "quality" to stringResource(R.string.priority_quality)),
            description = stringResource(R.string.priority_compatibility_text).takeIf { st[P.videoPreference] == "compat" },
        )
        ChoiceRow(
            stringResource(R.string.maximum_resolution), P.videoQuality,
            listOf(
                "best" to stringResource(R.string.resolution_best), "2160" to "2160p (4K)", "1440" to "1440p", "1080" to "1080p", "720" to "720p", "480" to "480p", "360" to "360p",
                "worst" to stringResource(R.string.resolution_lowest),
            ),
        )
        SwitchRow(stringResource(R.string.allow_av1), P.av1Hardware, stringResource(R.string.allow_av1_text))
        SwitchRow(stringResource(R.string.save_as_mkv), P.mergeToMkv)
        SwitchRow(stringResource(R.string.keep_audio_tracks), P.mergeMultiAudio, stringResource(R.string.keep_audio_tracks_text))
    }
    GroupCard(stringResource(R.string.audio)) {
        ChoiceRow(stringResource(R.string.preferred_format), P.audioFormat, listOf("m4a" to "M4A (AAC)", "opus" to "Opus", "best" to stringResource(R.string.format_best)))
        ChoiceRow(stringResource(R.string.convert_to), P.audioConvert, listOf("none" to stringResource(R.string.off), "mp3" to "MP3", "m4a" to "M4A"))
        if (st[P.audioConvert] != "none") ChoiceRow(
            stringResource(R.string.quality), P.audioQuality,
            AUDIO_QUALITIES.map { value -> value to if (value.isBlank()) stringResource(R.string.quality_original) else "$value kbps" },
        )
    }
    GroupCard(stringResource(R.string.group_advanced)) {
        SwitchRow(stringResource(R.string.format_sorting), P.formatSorting, stringResource(R.string.format_sorting_text))
        TextPrefRow(stringResource(R.string.sorting_rule), P.formatSortingValue, hint = "res:1080,vcodec:h264", enabled = st[P.formatSorting])
        SwitchRow(stringResource(R.string.custom_format), P.customFormat, stringResource(R.string.custom_format_text))
        TextPrefRow(stringResource(R.string.format_expression), P.customFormatValue, hint = "bv*+ba/b", enabled = st[P.customFormat])
        TextPrefRow(stringResource(R.string.skip_larger_files), P.maxFileSize, hint = "200M", summary = st[P.maxFileSize].ifBlank { stringResource(R.string.no_limit) })
    }
}

@Composable
private fun StoragePage() {
    GroupCard(stringResource(R.string.group_file_names)) {
        NameTemplateRow()
        SwitchRow(stringResource(R.string.restrict_file_names), P.restrictFilenames)
        SwitchRow(stringResource(R.string.number_playlist_files), P.playlistIndexPrefix)
    }
    GroupCard(stringResource(R.string.group_subfolders)) {
        SwitchRow(stringResource(R.string.subfolder_per_site), P.subdirExtractor)
        RowScaffold(stringResource(R.string.subfolder_per_playlist), stringResource(R.string.subfolder_per_playlist_text))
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
        current?.let { "${it.name} · ${Storage.display(it.path).string()}" } ?: stringResource(R.string.last_used_folder),
        onClick = { open = true },
    ) {
        Box {
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.last_used_folder)) },
                    trailingIcon = { if (current == null) Icon(Icons.Rounded.Check, null) },
                    onClick = { st.set(pref, -1L); open = false },
                )
                fitting.forEach { d ->
                    DropdownMenuItem(
                        text = { Column { Text(d.name); Text(Storage.display(d.path).string(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
                        trailingIcon = { if (current?.id == d.id) Icon(Icons.Rounded.Check, null) },
                        onClick = { st.set(pref, d.id); open = false },
                    )
                }
                if (fitting.isEmpty()) DropdownMenuItem(
                    text = { Text(stringResource(if (type == "audio") R.string.no_audio_folders else R.string.no_video_folders)) },
                    onClick = { open = false }, enabled = false,
                )
            }
        }
    }
}

/** yt-dlp output templates offered by name (D9); anything else is shown as Custom. */
private val namePresets = listOf("%(title).200B" to R.string.file_name_title, "%(title).200B [%(id)s]" to R.string.file_name_title_id)

@Composable
private fun NameTemplateRow() {
    val st = LocalSettingsState.current
    val value = st[P.outputTemplate]
    val preset = namePresets.firstOrNull { it.first == value }
    var open by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    RowScaffold(stringResource(R.string.file_name), preset?.let { stringResource(it.second) } ?: value, onClick = { open = true }) {
        Box {
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                namePresets.forEach { (tpl, label) ->
                    DropdownMenuItem(
                        text = { Text(stringResource(label)) },
                        trailingIcon = { if (preset?.first == tpl) Icon(Icons.Rounded.Check, null) },
                        onClick = { st.set(P.outputTemplate, tpl); open = false },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.file_name_custom)) },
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
            title = { Text(stringResource(R.string.custom_file_name)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                    OutlinedTextField(text, { text = it }, singleLine = true, placeholder = { Text("%(uploader)s - %(title).200B") })
                    Text(
                        stringResource(R.string.custom_file_name_text, "%(title)s, %(id)s, %(uploader)s"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = { TextButton({ st.set(P.outputTemplate, text.trim()); editing = false }, enabled = text.isNotBlank()) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton({ editing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SubtitlesPage() {
    val st = LocalSettingsState.current
    GroupCard {
        // The rest stays usable while this is off, because subtitles can still be turned on for a single download.
        SwitchRow(stringResource(R.string.download_subtitles), P.subtitles)
        SwitchRow(stringResource(R.string.add_subtitles), P.embedSubtitles)
        SwitchRow(stringResource(R.string.keep_subtitle_file), P.keepSubtitles, enabled = st[P.embedSubtitles])
        TextPrefRow(stringResource(R.string.subtitle_languages), P.subLangs, hint = "en.*,.*-orig", summary = subtitleLanguages(st[P.subLangs]).string())
        SwitchRow(stringResource(R.string.auto_generated_subtitles), P.autoSubtitles)
        SwitchRow(stringResource(R.string.auto_translated_subtitles), P.translatedSubs)
        ChoiceRow(
            stringResource(R.string.convert_to), P.convertSubs,
            listOf("none" to stringResource(R.string.off), "srt" to "SRT", "vtt" to "VTT", "ass" to "ASS", "lrc" to "LRC"),
        )
    }
}

/** In words for the default and for an empty text, which downloads the English ones. */
internal fun subtitleLanguages(langs: String): UiText = when (langs.trim()) {
    "" -> UiText(R.string.subtitles_english)
    P.subLangs.default -> UiText(R.string.subtitles_english_original)
    else -> UiText.Plain(langs)
}

private val sponsorCategories = listOf(
    "sponsor" to R.string.segment_sponsor, "intro" to R.string.segment_intro, "outro" to R.string.segment_credits,
    "selfpromo" to R.string.segment_self_promotion, "interaction" to R.string.segment_reminders, "preview" to R.string.segment_preview,
    "filler" to R.string.segment_filler, "music_offtopic" to R.string.segment_non_music,
)

@Composable
private fun SponsorBlockPage() {
    val st = LocalSettingsState.current
    val rules = remember(st[P.sponsorBlockRules]) {
        st[P.sponsorBlockRules].split(';').mapNotNull { r -> r.split('=').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
    }
    GroupCard { SwitchRow(stringResource(R.string.use_sponsorblock), P.sponsorBlock, stringResource(R.string.use_sponsorblock_text)) }
    GroupCard(stringResource(R.string.segments)) {
        sponsorCategories.forEach { (key, label) ->
            Column(Modifier.padding(horizontal = Dimens.RowInset, vertical = Dimens.Inner)) {
                Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
                ChipChoice(
                    listOf("off" to stringResource(R.string.segment_keep), "mark" to stringResource(R.string.segment_mark), "remove" to stringResource(R.string.segment_cut)),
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
    GroupCard(stringResource(R.string.group_connection)) {
        SwitchRow(stringResource(R.string.proxy), P.proxy)
        TextPrefRow(stringResource(R.string.proxy_address), P.proxyUrl, hint = "socks5://127.0.0.1:1080", enabled = st[P.proxy])
        SwitchRow(stringResource(R.string.ipv4_only), P.forceIpv4, stringResource(R.string.ipv4_only_text))
        SwitchRow(stringResource(R.string.other_browser), P.customUserAgent)
        TextPrefRow(stringResource(R.string.user_agent), P.userAgent, enabled = st[P.customUserAgent])
    }
    GroupCard(stringResource(R.string.group_download_speed)) {
        SpeedLimitRow()
        ChoiceRow(
            stringResource(R.string.connections), P.concurrentFragments,
            listOf("1", "4", "8", "16").map { it to it },
            enabled = !st[P.aria2c],
            summary = stringResource(R.string.connections_unused).takeIf { st[P.aria2c] },
        )
        SwitchRow(stringResource(R.string.use_aria2c), P.aria2c, stringResource(R.string.use_aria2c_text))
    }
    GroupCard(stringResource(R.string.group_account)) {
        SwitchRow(stringResource(R.string.use_account), P.cookies, stringResource(R.string.use_account_text))
        RowScaffold(stringResource(R.string.sign_in), if (signedIn) stringResource(R.string.cookies_saved) else stringResource(R.string.not_signed_in), onClick = onOpenCookies)
    }
}

@Composable
private fun CommandsPage() {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val list by app.db.commands().observeAll().collectAsState(emptyList())
    var editing by remember { mutableStateOf<CommandTemplate?>(null) }
    GroupCard {
        if (list.isEmpty()) RowScaffold(stringResource(R.string.no_commands), stringResource(R.string.no_commands_text))
        list.forEach { t ->
            RowScaffold(t.name, t.template) {
                Row {
                    IconButton({ editing = t }) { Icon(Icons.Rounded.Edit, stringResource(R.string.edit)) }
                    IconButton({ scope.launch { app.db.commands().delete(t) } }) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete)) }
                }
            }
        }
        RowScaffold(stringResource(R.string.add_command), onClick = { editing = CommandTemplate(name = "", template = "") }) {
            Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
    editing?.let { t ->
        var name by remember(t) { mutableStateOf(t.name) }
        var tpl by remember(t) { mutableStateOf(t.template) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (t.id == 0L) stringResource(R.string.new_command) else stringResource(R.string.edit_command)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.command_name)) }, singleLine = true)
                    OutlinedTextField(tpl, { tpl = it }, label = { Text(stringResource(R.string.command_arguments)) }, minLines = 3, placeholder = { Text("-x --audio-format flac") })
                }
            },
            confirmButton = {
                TextButton(
                    { scope.launch { app.db.commands().upsert(t.copy(name = name.trim(), template = tpl.trim())) }; editing = null },
                    enabled = name.isNotBlank() && tpl.isNotBlank(),
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton({ editing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun YtDlpPage() {
    val app = LocalApp.current
    val st = LocalSettingsState.current
    val scope = rememberCoroutineScope()
    val ready by app.ready.collectAsState()
    var version by remember { mutableStateOf<UiText?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<UiText?>(null) }
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        val found = withContext(Dispatchers.IO) { runCatching { YoutubeDL.getInstance().versionName(app) }.getOrNull() }
        // An update that finished in the meantime already set the newer version.
        if (version == null) version = found?.let { UiText.Plain(it) } ?: UiText(R.string.version_unknown)
    }
    GroupCard(stringResource(R.string.group_installed)) {
        RowScaffold(stringResource(R.string.version), if (ready) version?.string() ?: "…" else stringResource(R.string.progress_starting))
        val last = st[P.ytdlpLastUpdate]
        RowScaffold(stringResource(R.string.last_updated), if (last == 0L) stringResource(R.string.never_updated) else java.text.DateFormat.getDateTimeInstance().format(java.util.Date(last)))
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
                                    is UpdateResult.Updated -> version = UiText.Plain(result.version)
                                    is UpdateResult.UpToDate -> version = UiText.Plain(result.version)
                                    else -> Unit
                                }
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text(stringResource(R.string.update_now)) }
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
    GroupCard(stringResource(R.string.group_automatic_updates)) {
        SwitchRow(stringResource(R.string.update_automatically), P.ytdlpAutoUpdate, stringResource(R.string.update_automatically_text))
        ChoiceRow(
            stringResource(R.string.update_channel), P.ytdlpChannel,
            listOf("stable" to stringResource(R.string.channel_stable), "nightly" to stringResource(R.string.channel_nightly), "master" to stringResource(R.string.channel_master)),
        )
        ChoiceRow(
            stringResource(R.string.how_often_to_check), P.ytdlpInterval,
            listOf("daily" to stringResource(R.string.check_daily), "weekly" to stringResource(R.string.check_weekly), "monthly" to stringResource(R.string.check_monthly)),
        )
    }
}

private val accents = listOf(0xFF5B7CFA, 0xFF7C4DFF, 0xFFE91E63, 0xFFF4511E, 0xFFFFA000, 0xFF2E9E5B, 0xFF00ACC1, 0xFF8D6E63, 0xFF607D8B)

private val playerStyles = listOf("modern" to R.string.player_modern, "classic" to R.string.player_classic)
private val playerSizes = listOf("full" to R.string.player_full_screen, "sheet" to R.string.player_sheet)

@Composable
private fun PlayerPage() {
    GroupCard(stringResource(R.string.page_player)) {
        ChoiceRow(stringResource(R.string.player_style), P.playerStyle, playerStyles.named())
        ChoiceRow(stringResource(R.string.player_size), P.playerSize, playerSizes.named())
        ChoiceRow(
            stringResource(R.string.player_background), P.playerBackground,
            listOf("gradient" to stringResource(R.string.background_gradient), "solid" to stringResource(R.string.background_solid), "black" to stringResource(R.string.background_black)),
        )
        SwitchRow(stringResource(R.string.cover_colors), P.playerCoverColors)
        SwitchRow(stringResource(R.string.volume_slider), P.playerVolume)
        SwitchRow(stringResource(R.string.tag_lyrics), P.playerLyrics, stringResource(R.string.player_lyrics_text))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearancePage() {
    val st = LocalSettingsState.current
    val canUseWallpaper = Build.VERSION.SDK_INT >= 31
    // With the wallpaper's colors, Android makes the whole color scheme and these have no effect.
    val unused = stringResource(R.string.unused_with_wallpaper).takeIf { st[P.dynamicColor] && canUseWallpaper }
    GroupCard(stringResource(R.string.theme)) {
        ChoiceRow(stringResource(R.string.dark_mode), P.darkTheme, listOf("system" to stringResource(R.string.same_as_system), "on" to stringResource(R.string.on), "off" to stringResource(R.string.off)))
        SwitchRow(stringResource(R.string.black_background), P.pureBlack)
        SwitchRow(stringResource(R.string.high_contrast), P.highContrast, unused)
    }
    GroupCard(stringResource(R.string.color)) {
        SwitchRow(stringResource(R.string.wallpaper_colors), P.dynamicColor, if (canUseWallpaper) null else stringResource(R.string.needs_android_12))
        ChoiceRow(
            stringResource(R.string.color_style), P.paletteStyle,
            listOf(
                "tonal" to stringResource(R.string.color_soft), "vibrant" to stringResource(R.string.color_vibrant),
                "fruit" to stringResource(R.string.color_colorful), "neutral" to stringResource(R.string.color_neutral), "mono" to stringResource(R.string.color_monochrome),
            ),
            description = unused,
        )
        Column(Modifier.padding(horizontal = Dimens.RowInset, vertical = Dimens.Inner)) {
            Text(stringResource(R.string.accent_color), style = MaterialTheme.typography.titleMedium)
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
    GroupCard(stringResource(R.string.language)) { LanguageRow() }
}

@Composable
private fun LanguageRow() {
    val app = LocalApp.current
    val activity = LocalActivity.current
    var language by remember { mutableStateOf(AppLanguage.current(app)) }
    ChoiceRow(
        stringResource(R.string.app_language), language,
        onChoose = {
            if (it != language) {
                language = it
                AppLanguage.choose(app, it)
                // Android 13 and later do both themselves.
                if (Build.VERSION.SDK_INT < 33) { app.languageChanged(); activity?.recreate() }
            }
        },
        // The languages have their own names, so anyone finds theirs.
        options = listOf(AppLanguage.SYSTEM to stringResource(R.string.same_as_system)) + AppLanguage.all,
    )
}

private val appUpdateModes = listOf(
    "auto" to R.string.app_update_auto,
    "wifi" to R.string.app_update_wifi,
    "check" to R.string.app_update_tell,
    "off" to R.string.app_update_off,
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
        RowScaffold(stringResource(R.string.installed_version), BuildConfig.VERSION_NAME)
        ChoiceRow(stringResource(R.string.new_versions), P.appUpdateMode, appUpdateModes.named())
        RowScaffold(
            stringResource(R.string.check_for_updates), message?.string() ?: if (lastCheck == 0L) stringResource(R.string.never_checked) else stringResource(R.string.last_checked_ago, UiText.Ago(lastCheck, System.currentTimeMillis()).string()),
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
        RowScaffold(stringResource(R.string.app_name), stringResource(R.string.version_number, BuildConfig.VERSION_NAME))
        RowScaffold(stringResource(R.string.about_uses), "yt-dlp, FFmpeg, aria2, youtubedl-android")
        RowScaffold(stringResource(R.string.responsible_use), stringResource(R.string.responsible_use_text))
    }
    GroupCard(stringResource(R.string.license)) {
        RowScaffold(
            "Copyright (C) 2026 JThoumas",
            stringResource(R.string.license_text),
        )
        RowScaffold(stringResource(R.string.open_source_licenses), onClick = onOpenLicenses) {
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        RowScaffold(stringResource(R.string.source_code), "github.com/JThoumas/Glaida", onClick = { runCatching { uris.openUri("https://github.com/JThoumas/Glaida") } })
    }
}
