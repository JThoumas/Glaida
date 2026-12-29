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
    val getLyrics: Boolean = false,         // only for audio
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
data class PlaylistEntry(
    val index: Int, val title: String, val durationSec: Long, val archiveKey: String? = null, val thumbnail: String? = null, val uploader: String? = null,
) {
    /** The playlist didn't give a title, so [title] is made up. */
    val isUntitled get() = title == untitled(index)

    companion object {
        fun untitled(index: Int) = "Item $index"
    }
}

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

enum class ItemStatus {
    Waiting, Downloading, Done, Skipped, Unavailable, Failed;

    /** Still to come. */
    val open get() = this == Waiting || this == Downloading
}

/** Whether a downloaded song has lyrics now. [None] if LRCLIB has no clear match, [Failed] if they couldn't be looked up or saved. */
enum class LyricsResult { Saved, None, Failed }

/**
 * One song or video of a playlist download. [index] is its place in the playlist, [key] its [PlaylistEntry.archiveKey], and
 * [lyrics] is null unless they were looked for.
 */
data class TaskItem(
    val index: Int, val title: String, val key: String?, val status: ItemStatus = ItemStatus.Waiting, val reason: String? = null,
    val lyrics: LyricsResult? = null,
) {
    fun reset() = copy(status = ItemStatus.Waiting, reason = null, lyrics = null)
}

data class TaskState(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val title: String,
    val thumbnail: String?,
    val options: DownloadOptions,
    val isPlaylist: Boolean = false,
    /** yt-dlp has read the link already, so [isPlaylist] is certain. */
    val lookedUp: Boolean = false,
    /** Set when this is a sync of a linked playlist. */
    val playlistId: Long? = null,
    /** How many of its songs the folder already had when the playlist was linked. */
    val existing: Int = 0,
    /** Archive keys of deleted songs that this sync still has to take out of the archive, so it downloads them again. */
    val again: Set<String> = emptySet(),
    val status: TaskStatus = TaskStatus.Queued,
    /** 0 to 100, for the whole playlist if it is one. */
    val progress: Float = 0f,
    /** It's working, but how far along it is can't be told. */
    val indeterminate: Boolean = true,
    /** What it's doing, or how it ended. */
    val line: String = "",
    val error: String? = null,
    val files: List<String> = emptyList(),
    /** For a single song, if its lyrics were looked for. In a playlist, each of the [items] has its own. */
    val lyrics: LyricsResult? = null,
    /** The songs of a playlist. Empty until they're known. */
    val items: List<TaskItem> = emptyList(),
    /** [items] is every song it will try, and not only the ones that have started. */
    val itemsKnown: Boolean = false,
) {
    val active get() = status == TaskStatus.Queued || status == TaskStatus.Running
}
