package app.glaida.ui.history

import app.glaida.data.Folders
import app.glaida.data.MediaFiles
import app.glaida.data.db.Destination
import app.glaida.data.db.HistoryItem
import app.glaida.data.db.Play
import java.io.File
import java.io.Serializable
import java.time.LocalDate
import java.time.ZoneId

enum class Source { Downloaded, Played }

/** By date the newest come first, and by title it goes from A to Z. */
enum class Sort { Date, Title }

/** The last [days], of which today is one. */
enum class Time(val days: Long?) { Any(null), Today(1), Week(7), Month(30) }

/** What the filter sheet holds. [video] is null for both kinds, and [folder] is the id of a saved one. A Bundle can hold it. */
data class HistoryFilter(
    val video: Boolean? = null, val sort: Sort = Sort.Date, val reverse: Boolean = false, val time: Time = Time.Any, val folder: Long? = null,
) : Serializable {
    val on: Boolean get() = this != HistoryFilter()
}

/** One row of the history: a file with its [downloads], when it was [played], or both. [at] is what the list is sorted by. */
data class HistoryEntry(val path: String?, val downloads: List<HistoryItem>, val played: Play?, val at: Long) {
    /** The same row keeps it when it's played or downloaded again. */
    val key: String get() = path ?: "download ${downloads.first().id}"
    val title: String get() = downloads.firstOrNull()?.title ?: MediaFiles.baseName(File(path.orEmpty()).name)
    val video: Boolean get() = downloads.firstOrNull()?.let { !it.isAudio } ?: MediaFiles.isVideo(path.orEmpty())
}

object HistoryList {
    /**
     * Every file once, latest first. With a [source] only what was downloaded or only what was played, sorted by that date.
     * [downloads] come newest first.
     */
    fun entries(downloads: List<HistoryItem>, plays: List<Play>, source: Source?): List<HistoryEntry> {
        // One without a file can't be the same as any other.
        val byFile = downloads.groupBy { it.filePath ?: it.id }
        val played = plays.associateBy { it.path }
        val saved = byFile.values.map { d -> d.first().let { HistoryEntry(it.filePath, d, played[it.filePath], it.createdAt) } }
        val all = when (source) {
            Source.Downloaded -> saved
            Source.Played -> plays.map { HistoryEntry(it.path, byFile[it.path].orEmpty(), it, it.playedAt) }
            null -> saved.map { it.copy(at = maxOf(it.at, it.played?.playedAt ?: 0)) } +
                plays.filter { it.path !in byFile }.map { HistoryEntry(it.path, emptyList(), it, it.playedAt) }
        }
        return all.sortedByDescending { it.at }
    }

    /** Those with [query] in their title, in the name of their folder, or in what [more] knows about them. */
    fun search(entries: List<HistoryEntry>, query: String, more: (HistoryEntry) -> List<String?> = { emptyList() }): List<HistoryEntry> {
        val q = query.trim()
        if (q.isEmpty()) return entries
        return entries.filter { e -> (more(e) + e.title + e.downloads.map { it.destinationName }).any { it?.contains(q, true) == true } }
    }

    /** Those that fit [filter]. A folder that isn't one of [folders] anymore is ignored. */
    fun filter(entries: List<HistoryEntry>, filter: HistoryFilter, folders: List<Destination>, today: LocalDate, zone: ZoneId): List<HistoryEntry> {
        val since = filter.time.days?.let { today.minusDays(it - 1).atStartOfDay(zone).toInstant().toEpochMilli() }
        val folder = folders.firstOrNull { it.id == filter.folder }
        return entries.filter { e ->
            (filter.video == null || e.video == filter.video) && (since == null || e.at >= since) &&
                (folder == null || folderOf(e, folders) == folder)
        }
    }

    private fun folderOf(e: HistoryEntry, folders: List<Destination>): Destination? =
        if (e.path != null) Folders.holding(e.path, folders) else e.downloads.firstOrNull()?.let { Folders.of(it, folders) }

    /** [entries] come newest first. [title] is what the list shows for one. */
    fun sort(entries: List<HistoryEntry>, sort: Sort, reverse: Boolean, title: (HistoryEntry) -> String): List<HistoryEntry> {
        val sorted = when (sort) {
            Sort.Date -> entries
            Sort.Title -> entries.map { title(it) to it }.sortedWith(compareBy(MediaFiles.naturalOrder) { it.first }).map { it.second }
        }
        return if (reverse) sorted.reversed() else sorted
    }

    /** What "History only" removes: only what the list shows, so a song taken out of the played ones is still a download. */
    data class Removal(val downloads: List<Long>, val plays: List<String>)

    fun removal(entries: List<HistoryEntry>, source: Source?) = Removal(
        if (source == Source.Played) emptyList() else entries.flatMap { e -> e.downloads.map { it.id } },
        if (source == Source.Downloaded) emptyList() else entries.mapNotNull { it.played?.path },
    )
}
