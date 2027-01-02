package app.glaida.download

import app.glaida.R
import app.glaida.data.LrcLib
import app.glaida.data.UiText
import app.glaida.data.db.Destination
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

/** A folder that a download is saved to. */
@Serializable
data class Target(val id: Long, val name: String, val path: String, val playlistSubfolder: Boolean) {
    constructor(d: Destination) : this(d.id, d.name, d.path, d.playlistSubfolder)

    /** Whether the file at [path] is in it, also in a subfolder. Shared storage ignores case. */
    fun holds(path: String) = path.startsWith("${this.path}/", ignoreCase = true)
}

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
    val formatId: String? = null,           // chosen by hand, such as "137+140"
    val commandTemplate: String? = null,
    val getLyrics: Boolean = false,         // only for audio
    /** The other folders that get a copy. Never for commands, which save where they want, or for linked playlists. */
    val alsoTo: List<Target> = emptyList(),
    /** Only for syncs, which use this instead of [sponsorBlock]: always, never, or null for as in the settings. */
    val syncSponsors: Boolean? = null,
) {
    val isAudio get() = type == "audio"

    /** Every folder it's saved to. The download goes into the first one. */
    val folders get() = listOf(Target(destinationId, destinationName, destinationPath, playlistSubfolder)) + alsoTo

    /**
     * The same for these [folders]. One with subfolders for playlists comes first if there is any, because yt-dlp names those.
     * The copies for the others can leave the subfolder out, but couldn't know its name.
     */
    fun savedTo(folders: List<Target>): DownloadOptions {
        val all = folders.sortedByDescending { it.playlistSubfolder }
        val first = all.first()
        return copy(
            destinationId = first.id, destinationName = first.name, destinationPath = first.path, playlistSubfolder = first.playlistSubfolder,
            alsoTo = all.drop(1),
        )
    }

    /** The same once for each folder, because a linked playlist syncs with every one on its own. */
    fun perFolder(): List<DownloadOptions> = folders.map { savedTo(listOf(it)) }

    /** What a sync does now, if the settings say to [cutSponsors] or not. */
    fun forSync(cutSponsors: Boolean): DownloadOptions = copy(sponsorBlock = syncSponsors ?: cutSponsors)

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Null when [text] can't be read. */
        fun fromJson(text: String): DownloadOptions? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
    }
}

/** A stream that a song or video can be downloaded as. Numbers are 0 if the site doesn't say them. */
data class FormatInfo(
    val id: String,
    val ext: String,
    /** "none" if it has no picture, and null if the site doesn't say. The same goes for the sound in [acodec]. */
    val vcodec: String?,
    val acodec: String?,
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 0,
    val hdr: Boolean = false,
    val kbps: Int = 0,
    val sampleRate: Int = 0,
    val channels: Int = 0,
    val language: String? = null,
    val note: String = "",
    val sizeBytes: Long = 0,
    /** [sizeBytes] was worked out from the length and the bitrate. */
    val sizeGuessed: Boolean = false,
    /** It comes in many small parts (HLS). */
    val inParts: Boolean = false,
    /** How much yt-dlp likes it, if it says so. */
    val preference: Int? = null,
) {
    val hasVideo get() = vcodec != "none"
    val hasAudio get() = acodec != "none"
    val onlyAudio get() = hasAudio && !hasVideo

    /** What a resolution such as 1080p counts, also for a video in portrait. */
    val lines get() = listOf(width, height).filter { it > 0 }.minOrNull() ?: 0
}

/**
 * [archiveKey] is the line yt-dlp writes to an archive file for this video, or null when it can't be known. [song] is what
 * lyrics are looked up with, or null without a length. The downloaded file can know more, because a playlist lists little.
 */
data class PlaylistEntry(
    val index: Int, val title: String, val durationSec: Long, val archiveKey: String? = null, val thumbnail: String? = null, val uploader: String? = null,
    val song: LrcLib.Song? = null,
) {
    /** The playlist didn't give a title, so [title] is made up. */
    val isUntitled get() = title == untitled(index)

    /** [title] for the screen, where a made-up one is in the user's language. */
    val shownTitle get() = shownTitle(title, index)

    companion object {
        fun untitled(index: Int) = "Item $index"

        fun shownTitle(title: String, index: Int) =
            if (title == untitled(index)) UiText(R.string.untitled_item, index) else UiText.Plain(title)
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
    /**
     * The name of the song and who made it, as the downloaded file will have them. Null for a playlist, and if the length isn't
     * known yet, because lyrics can't be looked up without it.
     */
    val song: LrcLib.Song? = null,
)

enum class TaskStatus { Queued, Running, Done, Skipped, Failed, Canceled }

enum class ItemStatus {
    Waiting, Downloading, Done,
    /** The folder had it already. */
    There,
    Skipped, Unavailable, Failed;

    /** Still to come. */
    val open get() = this == Waiting || this == Downloading
}

/**
 * Whether a downloaded song has lyrics now, or would get some. [None] if LRCLIB has no clear match, [Failed] if they couldn't be looked
 * up or saved. From best to worst, because [SongLyrics.result] is the worst one of a song's files.
 */
enum class LyricsResult { Saved, None, Failed }

/**
 * What came of looking up the lyrics of a song, for each of its [files] by the path it has now. Null for one that is still
 * looked up.
 */
data class SongLyrics(val files: Map<String, LyricsResult?>) {
    /** [LyricsResult.Saved] only if all the files have some. */
    val result: LyricsResult? get() = if (null in files.values) null else files.values.filterNotNull().maxOrNull()

    /** The file that the user can add lyrics to, or null if none is without. */
    val without: String? get() = result?.takeIf { it != LyricsResult.Saved }?.let { r -> files.entries.first { it.value == r }.key }
}

/**
 * One song or video of a playlist download. [index] is its place in the playlist, [key] its [PlaylistEntry.archiveKey], and
 * [file] its key in [TaskState.lyrics], or null if lyrics weren't looked for.
 */
data class TaskItem(
    val index: Int, val title: String, val key: String?, val status: ItemStatus = ItemStatus.Waiting, val reason: UiText? = null,
    val file: String? = null,
) {
    val shownTitle get() = PlaylistEntry.shownTitle(title, index)

    fun reset() = copy(status = ItemStatus.Waiting, reason = null, file = null)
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
    /** What it's doing, or how it ended. Null if there's nothing to say. */
    val line: UiText? = null,
    val error: UiText? = null,
    val files: List<String> = emptyList(),
    /** Those of the [files] that this download made. The others were there before. */
    val created: List<String> = emptyList(),
    /**
     * What came of the songs whose lyrics were looked for, by the path that their first file was saved to. That stays the key when the
     * file is moved or deleted. The results change when the user adds or removes some.
     */
    val lyrics: Map<String, SongLyrics> = emptyMap(),
    /** The songs of a playlist. Empty until they're known. */
    val items: List<TaskItem> = emptyList(),
    /** [items] is every song it will try, and not only the ones that have started. */
    val itemsKnown: Boolean = false,
) {
    val active get() = status == TaskStatus.Queued || status == TaskStatus.Running
    private val gotThrough get() = status == TaskStatus.Done || status == TaskStatus.Skipped

    /** For a single song, if its lyrics were looked for. In a playlist, each of the [items] has its own. */
    val ownLyrics get() = lyrics.values.singleOrNull()?.takeIf { gotThrough && it.result != null && !isPlaylist && playlistId == null }

    /** The [line], and how many songs have no lyrics. The card of a single song shows that with an icon instead. */
    val said get() = UiText.joined(line, if (gotThrough && ownLyrics == null) lyricsText(lyrics.values.mapNotNull { it.result }, sync = playlistId != null) else null)

    /** The files that its card can delete. Not those that were there before, or that are only a guess after a command. */
    val deletable get() = if (active || options.type == "command") emptyList() else created

    /**
     * Whether it belongs in the list of the folder with this [id]. One that was saved to several is only in those that still have
     * a file of it. [all] are the saved folders, with the paths they have now.
     */
    fun isIn(id: Long, all: List<Target>): Boolean = options.folders.any { it.id == id } &&
        (active || options.alsoTo.isEmpty() || files.isEmpty() || having(all).any { it.id == id })

    /** The names of the folders that got it, which can be fewer than it was meant for. */
    val savedTo: UiText get() = UiText.Names(
        having(options.folders).takeIf { options.alsoTo.isNotEmpty() }?.map { it.name }?.ifEmpty { null } ?: listOf(options.destinationName),
    )

    /** The names of the folders that the [deletable] files are in now, or null if one of them is in none of [all], the saved folders. */
    fun deletesFrom(all: List<Target>): UiText? {
        val holders = deletable.map { all.holding(it) ?: return null }
        return all.filter { it in holders }.map { it.name }.ifEmpty { null }?.let(UiText::Names)
    }

    /** Its folders among [all] that have any of its files. */
    private fun having(all: List<Target>): List<Target> {
        val own = all.filter { f -> options.folders.any { it.id == f.id } }
        val holders = files.mapNotNull { own.holding(it) }
        return own.filter { it in holders }
    }

    /** With one folder inside another, a file is only in the inner one. */
    private fun List<Target>.holding(file: String) = filter { it.holds(file) }.maxByOrNull { it.path.length }

    /** Whether its files were all deleted, or at least those that it [made]. Its card doesn't stay for a song that was there before. */
    fun nothingLeft(made: Collection<String>) = files.isEmpty() || (made.isNotEmpty() && created.isEmpty())

    /** With more [files], of which this download made the [created] ones. A retry keeps those of the tries before. */
    fun saved(files: List<String>, created: List<String>) =
        copy(files = (this.files + files).distinct(), created = (this.created + created).distinct())

    /**
     * The same from the start. What it made stays its own, because the next try finds that already there. A sync finds out again
     * which songs are new.
     */
    fun restarted() = copy(
        status = TaskStatus.Queued, progress = 0f, indeterminate = true, error = null, line = null, files = created, lyrics = emptyMap(),
        items = if (itemsKnown && playlistId == null) items.map(TaskItem::reset) else emptyList(),
    )
}
