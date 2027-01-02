package app.glaida.data

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.glaida.download.DownloadOptions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("glaida_settings", produceMigrations = { listOf(Upgrade) })

/** Runs before the first read or write, so nothing sees or changes prefs that aren't upgraded yet. */
private object Upgrade : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences) = (currentData[P.prefsVersion.key] ?: 1) < PREFS_VERSION
    override suspend fun migrate(currentData: Preferences): Preferences = currentData.toMutablePreferences().apply { migrate() }
    override suspend fun cleanUp() {}
}

private const val PREFS_VERSION = 3

/** A typed preference with its default value. */
class Pref<T>(val key: Preferences.Key<T>, val default: T)

private fun bool(name: String, def: Boolean) = Pref(booleanPreferencesKey(name), def)
private fun str(name: String, def: String) = Pref(stringPreferencesKey(name), def)
private fun int(name: String, def: Int) = Pref(intPreferencesKey(name), def) // used by accent colour
private fun long(name: String, def: Long) = Pref(longPreferencesKey(name), def)

/** Every user-facing option. Grouped the same way as the Settings screens. */
object P {
    // App / onboarding
    val onboarded = bool("onboarded", false)

    // General
    val configureBefore = bool("configure_before", true)
    val defaultType = str("default_type", "audio")           // audio | video | command
    val playlist = bool("playlist", true)
    val notifications = bool("notifications", true)
    val privateMode = bool("private_mode", false)
    val allowCellular = bool("allow_cellular", true)
    val disablePreview = bool("disable_preview", false)
    val archive = bool("download_archive", false)

    // Home & navigation
    val homeLinkedPlaylists = bool("home_linked_playlists", true)
    val homeRecent = bool("home_recent", true)
    val folderNavBar = bool("folder_nav_bar", false)

    // Thumbnail / metadata
    val saveThumbnail = bool("save_thumbnail", false)
    val embedThumbnail = bool("embed_thumbnail", true)
    val cropArtwork = bool("crop_artwork", true)
    val embedMetadata = bool("embed_metadata", true)
    val getLyrics = bool("get_lyrics", false)                // only for audio
    val syncMissingLyrics = bool("sync_missing_lyrics", false)

    // Format
    val videoPreference = str("video_preference", "compat")  // compat | quality
    val videoQuality = str("video_quality", "best")          // best | 2160 | 1440 | 1080 | 720 | 480 | 360 | worst
    val av1Hardware = bool("av1_hardware", false)
    val mergeToMkv = bool("merge_to_mkv", false)
    val mergeMultiAudio = bool("merge_multi_audio", false)
    val audioFormat = str("audio_format", "m4a")             // m4a | opus | best
    val audioQuality = str("audio_quality", "")              // kbps when converting, blank is the best
    val audioConvert = str("audio_convert", "none")          // none | mp3 | m4a
    val formatSorting = bool("format_sorting", false)
    val formatSortingValue = str("format_sorting_value", "")
    val customFormat = bool("custom_format", false)
    val customFormatValue = str("custom_format_value", "")
    val maxFileSize = str("max_file_size", "")               // e.g. 200M

    // Storage & naming
    val outputTemplate = str("output_template", "%(title).200B")
    val restrictFilenames = bool("restrict_filenames", false)
    val subdirExtractor = bool("subdir_extractor", false)
    val playlistIndexPrefix = bool("playlist_index_prefix", false)
    val commandDirectory = str("command_directory", "")

    // Subtitles
    val subtitles = bool("subtitles", false)
    val embedSubtitles = bool("embed_subtitles", false)
    val keepSubtitles = bool("keep_subtitles", false)
    val subLangs = str("sub_langs", "en.*,.*-orig")
    val autoSubtitles = bool("auto_subtitles", false)
    val translatedSubs = bool("translated_subs", false)
    val convertSubs = str("convert_subs", "none")            // none | ass | lrc | srt | vtt

    // SponsorBlock: "cat=remove;cat=mark"
    val sponsorBlock = bool("sponsorblock", false)
    val sponsorBlockRules = str("sponsorblock_rules",
        "sponsor=remove;intro=remove;outro=remove;selfpromo=remove;interaction=remove;music_offtopic=remove")

    // Network
    val proxy = bool("proxy", false)
    val proxyUrl = str("proxy_url", "")
    val rateLimit = bool("rate_limit", false)
    val maxRate = str("max_rate", "1000")                    // KiB/s
    val concurrentFragments = str("concurrent_fragments", "1")
    val aria2c = bool("aria2c", false)
    val forceIpv4 = bool("force_ipv4", false)
    val customUserAgent = bool("custom_user_agent", false)
    val userAgent = str("user_agent", "")
    val cookies = bool("cookies", false)

    // yt-dlp updates
    val ytdlpAutoUpdate = bool("ytdlp_auto_update", true)
    val ytdlpChannel = str("ytdlp_channel", "nightly")       // stable | nightly | master
    val ytdlpInterval = str("ytdlp_interval", "weekly")      // daily | weekly | monthly
    val ytdlpLastUpdate = long("ytdlp_last_update", 0L)

    // Updates of Glaida itself
    val appUpdateMode = str("app_update_mode", "wifi")       // auto | wifi | check | off
    val appUpdateLastCheck = long("app_update_last_check", 0L)
    val appUpdateFound = str("app_update_found", "")         // the last release GitHub returned, as JSON

    // Appearance
    val darkTheme = str("dark_theme", "system")              // system | on | off
    val pureBlack = bool("pure_black", false)
    val dynamicColor = bool("dynamic_color", true)
    val accent = int("accent", 0xFF5B7CFA.toInt())
    val paletteStyle = str("palette_style", "tonal")         // tonal | vibrant | fruit | neutral | mono
    val highContrast = bool("high_contrast", false)

    // Player
    val playerStyle = str("player_style", "modern")          // modern | classic
    val playerSize = str("player_size", "full")              // full | sheet
    val playerInfo = str("player_info", "quality")          // the ids in PlayerInfo
    val playerBackground = str("player_background", "gradient") // gradient | solid | black
    val playerCoverColors = bool("player_cover_colors", true)
    val playerVolume = bool("player_volume", true)
    val playerLyrics = bool("player_lyrics", true)
    val playMode = str("play_mode", "folder_once")           // the ids in PlayMode
    val shuffle = bool("shuffle", false)
    val shufflePicked = str("shuffle_picked", "all")         // the ids in ShuffleMode: what shuffle does when it's on
    val eqOn = bool("eq_on", false)
    val eqSetup = str("eq_setup", "")                        // an EqSetup as JSON

    // Default folders (Settings > General). -1 = the last used one.
    val defaultAudioDestination = long("default_audio_destination", -1L)
    val defaultVideoDestination = long("default_video_destination", -1L)
    val prefsVersion = int("prefs_version", 1)

    // Folders: the same for all of them
    val songSort = str("song_sort", "original")              // the ids in SongSort
    val songSortReverse = bool("song_sort_reverse", false)
    val songView = str("song_view", "list")                  // the ids in SongView
    val compactHeader = bool("compact_header", false)
    val titlesOnly = bool("titles_only", false)

    // Remembered choices
    val foldersGrid = bool("folders_grid", false)
    val sheetAdvanced = bool("sheet_advanced", false)        // "Advanced" is open in the download sheet
    val lastAudioDestination = long("last_audio_destination", -1L)
    val lastVideoDestination = long("last_video_destination", -1L)
    val lastCommandDestination = long("last_command_destination", -1L)
    // All of them, if a download was saved to several, as "3,1". The first is also in the ones above.
    val lastAudioDestinations = str("last_audio_destinations", "")
    val lastVideoDestinations = str("last_video_destinations", "")
}

/** Immutable snapshot of all preferences. */
class Settings(val raw: Preferences) {
    operator fun <T> get(p: Pref<T>): T = raw[p.key] ?: p.default
}

class SettingsRepository(private val context: Context) {
    val flow: Flow<Settings> = context.dataStore.data.map { Settings(it) }

    suspend fun snapshot(): Settings = flow.first()

    suspend fun <T> set(pref: Pref<T>, value: T) {
        context.dataStore.edit { it[pref.key] = value }
    }

    /** Turns shuffle [on] or off, and keeps what was [picked] for it, if anything. In one step, so nothing sees only half of it. */
    suspend fun setShuffle(on: Boolean, picked: String? = null) {
        context.dataStore.edit { it[P.shuffle.key] = on; if (picked != null) it[P.shufflePicked.key] = picked }
    }

    /** Makes the choices for a download the defaults, for the next one and in Settings. */
    suspend fun remember(options: DownloadOptions) { context.dataStore.edit { it.remember(options) } }

    /** Preselects the folders with these [ids] for the next download of this [type]. */
    suspend fun rememberFolders(type: String, ids: List<Long>) { context.dataStore.edit { it.rememberFolders(type, ids) } }

    /** The folder [id] is no longer a default or a last used one for these [types]. */
    suspend fun forgetFolder(id: Long, vararg types: String) { context.dataStore.edit { e -> types.forEach { e.forgetFolder(id, it) } } }
}

internal fun MutablePreferences.rememberFolders(type: String, ids: List<Long>) {
    this[Folders.lastPref(type).key] = ids.first()
    Folders.lastListPref(type)?.let { this[it.key] = ids.joinToString(",") }
}

internal fun MutablePreferences.forgetFolder(id: Long, type: String) {
    listOfNotNull(Folders.defaultPref(type), Folders.lastPref(type)).forEach { if (this[it.key] == id) remove(it.key) }
    val list = Folders.lastListPref(type)?.key ?: return
    val left = Folders.ids(this[list].orEmpty()) - id
    if (left.isEmpty()) remove(list) else this[list] = left.joinToString(",")
}

/** Only what the sheet offers for this type, and nothing that's about this one link, such as a clip or a part of a playlist. */
internal fun MutablePreferences.remember(o: DownloadOptions) {
    if (o.type == "command") return
    this[P.saveThumbnail.key] = o.saveThumbnail
    this[P.embedThumbnail.key] = o.embedThumbnail
    this[P.sponsorBlock.key] = o.sponsorBlock
    if (o.type == "video") {
        this[P.subtitles.key] = o.subtitles
        this[P.videoQuality.key] = o.videoQuality
    } else {
        this[P.audioFormat.key] = o.audioFormat
        this[P.audioConvert.key] = o.audioConvert
        this[P.audioQuality.key] = o.audioQuality
        this[P.getLyrics.key] = o.getLyrics
    }
}

/** One-off upgrades of stored prefs, oldest first, so that what they're about stays as it was for someone who updates the app. */
internal fun MutablePreferences.migrate() {
    val from = this[P.prefsVersion.key] ?: 1
    // v1.0.x used the "last used" folder as the default.
    if (from < 2) {
        this[P.lastAudioDestination.key]?.let { this[P.defaultAudioDestination.key] = it }
        this[P.lastVideoDestination.key]?.let { this[P.defaultVideoDestination.key] = it }
    }
    // Up to v1.3.1 the classic player was always a sheet.
    if (from < 3) {
        if (this[P.playerStyle.key] == "classic") this[P.playerSize.key] = "sheet"
        this[P.prefsVersion.key] = PREFS_VERSION
    }
}
