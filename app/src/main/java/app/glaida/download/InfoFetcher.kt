package app.glaida.download

import android.content.Context
import app.glaida.R
import app.glaida.data.LrcLib
import app.glaida.data.P
import app.glaida.data.Settings
import app.glaida.data.UiException
import app.glaida.update.YtDlpEngine
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.net.URI
import kotlin.math.roundToInt

/** A text that is only an email address. archive.org names the uploader by theirs. Read by Kotlin and by yt-dlp (Python). */
internal const val EMAIL_PATTERN = """[^@\s]+@[^@\s]+\.[^@\s]+"""

internal val YOUTUBE_HOSTS = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com")

/** Whether [url] can only be one video, and no playlist. False when that can't be told from the link. */
internal fun isSingleVideo(url: String): Boolean {
    val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
    val params = uri.query.orEmpty().split('&').map { it.substringBefore('=') }
    if ("list" in params) return false
    val path = uri.path.orEmpty().trim('/').split('/')
    return when (uri.host?.lowercase()) {
        "youtu.be" -> path.size == 1 && path[0].isNotEmpty()
        in YOUTUBE_HOSTS -> (path == listOf("watch") && "v" in params) || (path.size == 2 && path[0] in setOf("shorts", "live", "embed") && path[1] != "videoseries")
        else -> false
    }
}

/** Whether yt-dlp has to say if the link of [t] is a playlist before the download, because the names of the files depend on it. */
internal fun needsLookup(t: TaskState, o: DownloadOptions, indexPrefix: Boolean): Boolean =
    o.type != "command" && o.downloadPlaylist && (o.playlistSubfolder || indexPrefix) && !t.isPlaylist && !t.lookedUp && !isSingleVideo(t.url)

/**
 * Whether a download of [url] can bring several files, so songs that are in the folder already have to be told apart
 * from new ones. A link that hasn't been [lookedUp] counts, unless it can only be one video.
 */
internal fun mayBePlaylist(url: String, o: DownloadOptions, isPlaylist: Boolean, lookedUp: Boolean): Boolean =
    o.type != "command" && (isPlaylist || (o.downloadPlaylist && !lookedUp && !isSingleVideo(url)))

object InfoFetcher {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val email = Regex(EMAIL_PATTERN)

    /** Looks the URL up without downloading. Playlists are flattened so this stays fast. [processId] lets it be canceled. */
    suspend fun fetch(ctx: Context, url: String, s: Settings, processId: String? = null): MediaInfo {
        return try {
            lookUp(ctx, url, s, processId, quick = true)
        } catch (e: YoutubeDLException) {
            if (!needsFullLookup(e.message, cookies = s[P.cookies])) throw e
            // A cancel between the two lookups has no process to stop.
            currentCoroutineContext().ensureActive()
            lookUp(ctx, url, s, processId, quick = false)
        }
    }

    /**
     * YouTube may refuse a quick lookup of a video that a full one can read, but not when the video is gone. A private
     * one may open with the user's [cookies]. Other sites ignore the difference.
     */
    internal fun needsFullLookup(error: String?, cookies: Boolean): Boolean {
        if (error == null || !error.contains("ERROR: [youtube]")) return false
        return !PlaylistSync.isGone(error) || (cookies && error.contains("Private video"))
    }

    /** [quick] skips running YouTube's player script, which takes several seconds and only adds a few formats. */
    private fun lookUp(ctx: Context, url: String, s: Settings, processId: String?, quick: Boolean): MediaInfo {
        val req = YoutubeDLRequest(url)
            .addOption("-J")
            .addOption("--flat-playlist")
            .addOption("--no-warnings")
            .applyNetwork(ctx, s)
        if (quick) req.addOption("--extractor-args", "youtube:player_skip=js")
        val out = YtDlpEngine.execute(ctx, req, processId).out
        val start = out.indexOf('{')
        if (start < 0) throw UiException(R.string.error_no_media_info)
        return parse(url, json.parseToJsonElement(out.substring(start)).jsonObject)
    }

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it != "null" }
    private fun JsonObject.num(k: String): Long? = (this[k] as? JsonPrimitive)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() }

    /** What yt-dlp will write to an archive for a flat entry. Null for a nested playlist, such as a channel's tabs. */
    private fun archiveKey(e: JsonObject): String? {
        val ie = e.str("ie_key") ?: e.str("extractor_key") ?: return null
        val id = e.str("id") ?: return null
        if (e.str("_type") == "playlist" || ie == "YoutubeTab" || ie == "YoutubePlaylist") return null
        return PlaylistSync.archiveKey(ie, id)
    }

    private fun uploader(o: JsonObject): String? = listOf("uploader", "channel", "uploader_id").firstNotNullOfOrNull { k -> o.str(k)?.takeUnless(email::matches) }

    /** The artist that RequestBuilder has yt-dlp write into the file. The first name counts even if it's then left out as an email address. */
    private fun artist(o: JsonObject): String? =
        listOf(listOf("artist", "creator", "uploader").firstNotNullOfOrNull { o.str(it) }, o.str("channel"), o.str("uploader_id"))
            .firstOrNull { !it.isNullOrEmpty() && !email.matches(it) }

    /** The song as the downloaded file will name it. Null without a length, because lyrics can't be looked up without it. */
    private fun song(o: JsonObject): LrcLib.Song? =
        LrcLib.Song(o.str("track") ?: o.str("title") ?: "", artist(o), (o.num("duration") ?: 0) * 1000).takeIf { it.durationMs > 0 }

    /** The smallest picture that is sharp in a list. The sizes aren't always known, and the last one is the largest. */
    private fun picture(e: JsonObject): String? {
        val all = (e["thumbnails"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        return (all.firstOrNull { (it.num("width") ?: 0) >= 320 } ?: all.lastOrNull())?.str("url") ?: e.str("thumbnail")
    }

    private fun format(id: String, f: JsonObject, seconds: Double): FormatInfo {
        fun real(k: String) = (f[k] as? JsonPrimitive)?.doubleOrNull?.takeIf { it > 0 }
        val vcodec = f.str("vcodec")
        val kbps = (if (vcodec == "none") real("abr") else null) ?: real("tbr") ?: 0.0
        val size = f.num("filesize") ?: 0
        return FormatInfo(
            id = id, ext = f.str("ext") ?: "", vcodec = vcodec, acodec = f.str("acodec"),
            width = real("width")?.toInt() ?: 0, height = real("height")?.toInt() ?: 0, fps = real("fps")?.roundToInt() ?: 0,
            hdr = f.str("dynamic_range").let { it != null && it != "SDR" },
            kbps = kbps.roundToInt(), sampleRate = real("asr")?.toInt() ?: 0, channels = real("audio_channels")?.toInt() ?: 0,
            language = f.str("language"), note = f.str("format_note") ?: "",
            // A kilobit per second is 125 bytes.
            sizeBytes = if (size > 0) size else f.num("filesize_approx")?.takeIf { it > 0 } ?: (seconds * kbps * 125).toLong(), sizeGuessed = size <= 0,
            inParts = f.str("protocol")?.startsWith("m3u8") == true, preference = f.num("preference")?.toInt(),
        )
    }

    internal fun parse(url: String, o: JsonObject): MediaInfo {
        val isPlaylist = o.str("_type") == "playlist"
        val entries = if (isPlaylist) {
            ((o["entries"] as? JsonArray) ?: JsonArray(emptyList())).mapIndexedNotNull { i, e ->
                val eo = e as? JsonObject ?: return@mapIndexedNotNull null
                PlaylistEntry(i + 1, eo.str("title") ?: PlaylistEntry.untitled(i + 1), eo.num("duration") ?: 0, archiveKey(eo), picture(eo), uploader(eo), song(eo))
            }
        } else emptyList()
        val thumb = o.str("thumbnail")
            ?: (o["thumbnails"] as? JsonArray)?.lastOrNull()?.let { (it as? JsonObject)?.str("url") }
            ?: (o["entries"] as? JsonArray)?.firstOrNull()?.let { (it as? JsonObject)?.let { e ->
                e.str("thumbnail") ?: (e["thumbnails"] as? JsonArray)?.lastOrNull()?.let { t -> (t as? JsonObject)?.str("url") }
            } }
        val formats = if (!isPlaylist) {
            ((o["formats"] as? JsonArray) ?: JsonArray(emptyList())).mapNotNull { f ->
                val fo = f as? JsonObject ?: return@mapNotNull null
                val id = fo.str("format_id") ?: return@mapNotNull null
                format(id, fo, (o["duration"] as? JsonPrimitive)?.doubleOrNull ?: 0.0)
            }.filter { it.hasVideo || it.hasAudio }
        } else emptyList()
        return MediaInfo(
            url = if (isPlaylist) o.str("webpage_url") ?: url else url,
            title = o.str("title") ?: url,
            uploader = uploader(o) ?: "",
            thumbnail = thumb,
            durationSec = o.num("duration") ?: 0,
            isPlaylist = isPlaylist,
            entries = entries,
            formats = formats,
            song = if (isPlaylist) null else song(o),
        )
    }
}
