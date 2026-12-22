package app.glaida.download

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Everything the user can decide per download. Seeded from Settings, overridable in the configure sheet.
 * Linked playlists store it as JSON, so a new field needs a default, or older links can't be read.
 */
@Serializable
data class DownloadOptions(
    val type: String,                       // audio | video | command
    val destinationId: Long,
    val destinationName: String,
    val destinationPath: String,
    val playlistSubfolder: Boolean,
    val saveThumbnail: Boolean,
    val embedThumbnail: Boolean,
    val sponsorBlock: Boolean,
    val subtitles: Boolean,
    val videoQuality: String,
    val audioFormat: String,
    val audioConvert: String,
    val audioQuality: String,
    val downloadPlaylist: Boolean,
    val playlistItems: String? = null,      // "1,3,5-7"
    val clipStart: String? = null,
    val clipEnd: String? = null,
    val formatId: String? = null,           // manual "137+140"
    val commandTemplate: String? = null,
) {
    val isAudio get() = type == "audio"

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Null when [text] can't be read. */
        fun fromJson(text: String): DownloadOptions? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
    }
}

data class FormatInfo(
    val id: String,
    val ext: String,
    val resolution: String,
    val vcodec: String,
    val acodec: String,
    val sizeBytes: Long,
    val note: String,
) {
    val hasVideo get() = vcodec != "none" && vcodec.isNotBlank()
    val hasAudio get() = acodec != "none" && acodec.isNotBlank()
}

/** [archiveKey] is the line yt-dlp writes to an archive file for this video, or null when it can't be known. */
data class PlaylistEntry(val index: Int, val title: String, val durationSec: Long, val archiveKey: String? = null)

data class MediaInfo(
    /** For a playlist, its own page rather than the link that was shared, which may point at one video in it. */
    val url: String,
    val title: String,
    val uploader: String,
    val thumbnail: String?,
    val durationSec: Long,
    val isPlaylist: Boolean,
    val entries: List<PlaylistEntry>,
    val formats: List<FormatInfo>,
)

enum class TaskStatus { Queued, Running, Done, Skipped, Failed, Canceled }

data class TaskState(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val title: String,
    val thumbnail: String?,
    val options: DownloadOptions,
    val isPlaylist: Boolean = false,
    /** Set when this is a sync of a linked playlist. */
    val playlistId: Long? = null,
    val status: TaskStatus = TaskStatus.Queued,
    val progress: Float = 0f,
    val etaSec: Long = 0,
    val line: String = "",
    val error: String? = null,
    val files: List<String> = emptyList(),
) {
    val active get() = status == TaskStatus.Queued || status == TaskStatus.Running
}
