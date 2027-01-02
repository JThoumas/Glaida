package app.glaida.download

import app.glaida.R
import app.glaida.data.UiException
import app.glaida.data.UiText
import app.glaida.data.db.LinkedSong
import java.io.File
import java.io.IOException

/** Decides what a sync of a linked playlist has to do, and what to tell the user afterwards. */
object PlaylistSync {
    /** The line yt-dlp writes to an archive file, such as "youtube BaW_jenozKc". */
    fun archiveKey(extractor: String, id: String) = "${extractor.lowercase()} $id"

    fun parseArchive(text: String): Set<String> = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    /** Comes before the key of a song that the folder had when the playlist was linked. yt-dlp skips those lines. */
    private const val BEFORE = "before "

    /** What the archive gets for songs that the folder already has, by their [keys]. */
    fun linesForExisting(keys: List<String>): String = keys.joinToString("") { "$it\n$BEFORE$it\n" }

    /** The songs in the [archive] that the folder had when the playlist was linked. */
    fun hadBefore(archive: Set<String>): Set<String> = archive.filter { it.startsWith(BEFORE) }.mapTo(hashSetOf()) { it.removePrefix(BEFORE) }

    /** YouTube Mixes (list=RD…) are made up on each visit. RDCLAK… are YouTube Music's own fixed playlists. */
    fun isMix(url: String): Boolean {
        val list = Regex("[?&]list=([^&#]+)").find(url)?.groupValues?.get(1) ?: return false
        return list.startsWith("RD") && !list.startsWith("RDCLAK")
    }

    /** Only playlists whose videos can be matched to an archive. That rules out a channel's list of tabs. */
    fun canLink(info: MediaInfo): Boolean =
        info.isPlaylist && !isMix(info.url) && info.entries.isNotEmpty() && info.entries.all { it.archiveKey != null }

    /**
     * [new] is what to download. [unavailable] counts videos the playlist itself marks as private or deleted.
     * YouTube may list those with no title instead, as SoundCloud does for every track, so untitled ones are
     * tried, and [outcome] tells from the error.
     */
    data class Plan(val new: List<PlaylistEntry>, val unavailable: Int)

    fun plan(entries: List<PlaylistEntry>, archive: Set<String>): Plan {
        val missing = entries.distinctBy { it.archiveKey ?: it.index }.filter { it.archiveKey == null || it.archiveKey !in archive }
        val (gone, new) = missing.partition(::isHidden)
        return Plan(new, gone.size)
    }

    /**
     * The songs that were downloaded, or already there, and that can be told apart from others by their title. Private
     * and deleted videos can't be downloaded again anyway.
     */
    fun saved(entries: List<PlaylistEntry>, archive: Set<String>): List<PlaylistEntry> =
        entries.filter { it.archiveKey in archive && !isHidden(it) && !it.isUntitled }.distinctBy { it.archiveKey }

    /**
     * The songs of a playlist that its folder has now, in the playlist's order. [printed] are the
     * file names that yt-dlp has just told, by archive key, and [earlier] is what the last sync found, which counts while
     * those files are among [files]. [others] are the songs of the folder's other playlists. The rest is looked for by name
     * and then, with [read], by the tags of the files that are left.
     */
    suspend fun songs(
        entries: List<PlaylistEntry>, archive: Set<String>, printed: Map<String, String>, earlier: List<LinkedSong>, others: List<LinkedSong>,
        files: List<File>, read: (suspend (File) -> ExistingSongs.SavedFile)?,
    ): List<LinkedSong> {
        val there = files.mapTo(hashSetOf()) { it.name }
        // Shared storage ignores case, so yt-dlp can tell a name that differs from the file's by that.
        val byLowercase = files.associate { it.name.lowercase() to it.name }
        fun real(name: String) = if (name in there) name else byLowercase[name.lowercase()]
        fun names(songs: List<LinkedSong>) = songs.mapNotNull { s -> real(s.name)?.let { s.key to it } }.toMap()

        val keys = entries.mapNotNullTo(hashSetOf()) { it.archiveKey }
        val theirs = names(others)
        val known = theirs.filterKeys { it in keys } + names(earlier) + printed.mapValues { real(it.value) ?: it.value }
        val taken = known.values.toSet()
        val songs = entries.filter { it.archiveKey in archive }.distinctBy { it.archiveKey }
        val found = hashMapOf<String, File>()
        fun missing() = songs.filter { it.archiveKey !in known && it.archiveKey !in found }
        // Matched with all songs of the playlist, so a file that belongs to one isn't taken for another.
        fun left() = entries.filter { it.archiveKey !in known && it.archiveKey !in found }
        val free = files.filter { it.name !in taken }
        // The names are mostly enough. Reading the tags of a big folder takes a while.
        if (missing().isNotEmpty()) found += ExistingSongs.filesOf(left(), free.map { ExistingSongs.SavedFile(it, null, null, 0) }, archive)
        // Without a title, tags are no help either.
        if (read != null && missing().any { !it.isUntitled && !isHidden(it) }) {
            // By tags a file can also be only similar, so one that another playlist has isn't for a song that was deleted here.
            val used = found.values.mapTo(hashSetOf()) { it.name } + theirs.values
            found += ExistingSongs.filesOf(left(), free.filter { it.name !in used }.map { read(it) }, archive)
        }
        return songs.mapNotNull { e -> e.archiveKey?.let { key -> (known[key] ?: found[key]?.name)?.let { LinkedSong(key, it) } } }
    }

    /** The text of an archive without [keys], so that the next sync downloads those again. */
    fun forget(archive: String, keys: Set<String>): String = (parseArchive(archive) - keys - keys.map { BEFORE + it }.toSet()).joinToString("") { "$it\n" }

    /** Does the same in the file. Either all of it changes or, if this throws, nothing. */
    fun forget(archive: File, keys: Set<String>) {
        if (!archive.exists()) return
        val new = File(archive.path + ".new")
        try {
            new.writeText(forget(archive.readText(), keys))
            if (!new.renameTo(archive)) throw IOException("Couldn't replace $archive")
        } catch (e: IOException) {
            new.delete()
            throw UiException(UiText(R.string.error_prepare_deleted), e)
        }
    }

    /**
     * What a sync says at the end. [existing] songs were there before the first one, [deleted] ones aren't there any more, and
     * [newLyrics] is how many that were there got lyrics.
     */
    fun line(result: Outcome, existing: Int, deleted: Int, newLyrics: Int = 0): UiText = UiText.joined(
        result.text,
        existing.takeIf { it > 0 }?.let { UiText.count(R.plurals.songs_already_in_folder, it) },
        deleted.takeIf { it > 0 }?.let { UiText.count(R.plurals.songs_deleted, it) },
        newLyrics.takeIf { it > 0 }?.let { UiText.count(R.plurals.songs_new_lyrics, it) },
    ) ?: result.text

    /** The playlist itself marks it as private or deleted. */
    internal fun isHidden(e: PlaylistEntry) = e.title == "[Private video]" || e.title == "[Deleted video]"

    sealed interface Outcome {
        val text: UiText

        data class UpToDate(override val text: UiText) : Outcome
        data class Synced(override val text: UiText) : Outcome
        data class Failed(override val text: UiText) : Outcome
    }

    /** The result when there was nothing to download. */
    fun upToDate(plan: Plan): Outcome = Outcome.UpToDate(texts(UiText(R.string.up_to_date), unavailable(plan.unavailable)))

    /**
     * The result of a download. [archive] is the archive after it, [newFiles] how many files weren't in the
     * folder before, and [error] yt-dlp's error output, or null when it reported none.
     */
    fun outcome(plan: Plan, archive: Set<String>, newFiles: Int, isVideo: Boolean, error: String?): Outcome {
        val missing = plan.new.filter { it.archiveKey == null || it.archiveKey !in archive }
        val lines = error?.lines().orEmpty().filter { it.isNotBlank() }
        val (gone, left) = missing.partition { e -> errorAbout(e, lines)?.let(::isGone) == true }
        // Some errors don't name their video, so without this an unavailable one's could pass for the reason.
        val errors = lines - gone.mapNotNull { errorAbout(it, lines) }.toSet()
        if (error != null && newFiles == 0 && left.isNotEmpty() && missing.size == plan.new.size) {
            val line = errorLine(errors, left)
            if (line != null && isOffline(line)) return Outcome.Failed(UiText(R.string.no_internet))
            val reason = reason(line)
            return Outcome.Failed(
                if (left.size == 1) reason
                else UiText.count(if (isVideo) R.plurals.sync_videos_failed else R.plurals.sync_songs_failed, left.size, reason),
            )
        }
        val text = texts(
            when {
                newFiles > 0 -> UiText.count(if (isVideo) R.plurals.sync_new_videos else R.plurals.sync_new_songs, newFiles)
                left.isEmpty() -> UiText(R.string.up_to_date)
                else -> UiText(if (isVideo) R.string.sync_no_new_videos else R.string.sync_no_new_songs)
            },
            when {
                left.isEmpty() -> null
                error != null -> UiText.count(R.plurals.songs_failed_because, left.size, reason(errorLine(errors, left)))
                else -> UiText.count(R.plurals.songs_skipped, left.size) // for example over the size limit in Settings
            },
            unavailable(plan.unavailable + gone.size),
        )
        return if (newFiles == 0 && left.isEmpty()) Outcome.UpToDate(text) else Outcome.Synced(text)
    }

    /**
     * What yt-dlp says about a video this user can't get by trying again. Counted apart, so one such video
     * doesn't turn every sync into a failure. Errors that cookies can fix, like age limits, aren't here.
     */
    private val GONE = Regex(
        "Private video|Video unavailable|This video is unavailable|has been removed|no longer available|has been terminated|DRM protected|" +
            "available in your country|available from your location",
        RegexOption.IGNORE_CASE,
    )

    /** When YouTube limits how much is downloaded, it says "Video unavailable" too, with "try again later". */
    internal fun isGone(error: String) = GONE.containsMatchIn(error) && !error.contains("try again later", ignoreCase = true)

    private fun unavailable(n: Int) = n.takeIf { it > 0 }?.let { UiText.count(R.plurals.songs_unavailable, it) }

    private fun texts(first: UiText, vararg more: UiText?): UiText = UiText.joined(first, *more) ?: first

    /** yt-dlp's line for one video looks like "ERROR: [youtube] BaW_jenozKc: Private video". */
    private fun errorAbout(e: PlaylistEntry, errors: List<String>): String? {
        val key = e.archiveKey ?: return null
        return errors.firstOrNull { isAbout(it, key) }
    }

    internal fun isAbout(error: String, archiveKey: String) =
        error.contains("ERROR:") && error.contains("] ${archiveKey.substringAfter(' ')}: ")

    /** Whether yt-dlp couldn't reach the internet at all. */
    internal fun isOffline(error: String) = "No address associated with hostname" in error || "Network is unreachable" in error

    /** What an error line says, without the site and video it's about. */
    internal fun message(error: String): String =
        error.substringAfter("ERROR:").trim().replace(Regex("^\\[[^]]+] (\\S+: )?"), "").take(200)

    /** The error about one of the [left] videos if there is one, else the last error. */
    private fun errorLine(errors: List<String>, left: List<PlaylistEntry>): String? =
        left.firstNotNullOfOrNull { errorAbout(it, errors) } ?: errors.lastOrNull { it.contains("ERROR", true) } ?: errors.lastOrNull()

    private fun reason(line: String?): UiText = if (line == null) UiText(R.string.unknown_error) else UiText.Plain(message(line))
}
