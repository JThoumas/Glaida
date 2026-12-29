package app.glaida.data

import app.glaida.data.db.AppDatabase
import app.glaida.data.db.Destination
import app.glaida.data.db.HistoryItem
import java.io.File

/** Folder rules shared by the Folders tab, onboarding, the configure sheet and Settings. */
object Folders {
    /** Whether a folder of [kind] accepts downloads of [type] (audio | video | command). */
    fun fits(kind: String, type: String): Boolean =
        type == "command" || kind == "any" || kind == (if (type == "video") "video" else "audio")

    /**
     * The folders to preselect: the default for this type, with the others if it was one of the [last] used ones. Without a
     * default, all of the last used ones, or else the first that fits.
     */
    fun preselect(type: String, all: List<Destination>, defaultId: Long, last: List<Long>): List<Destination> {
        val fits = all.filter { fits(it.kind, type) }
        val default = fits.filter { it.id == defaultId }
        val used = fits.filter { it.id in last }
        return if (default.isEmpty() || default[0] in used) used.ifEmpty { fits.take(1) } else default
    }

    /** The folders that the last download of this [type] was saved to. */
    fun last(type: String, s: Settings): List<Long> =
        ids(lastListPref(type)?.let { s[it] }.orEmpty()).ifEmpty { listOf(s[lastPref(type)]) }

    internal fun ids(text: String): List<Long> = text.split(',').mapNotNull(String::toLongOrNull)

    /**
     * New names for [selected], in that order: [name] itself for one folder, or "name 1", "name 2" and so on for
     * several. Skips numbers that would repeat the name of one of the [others].
     */
    fun numbered(name: String, selected: List<Long>, others: Collection<String>): Map<Long, String> {
        if (selected.size == 1) return mapOf(selected[0] to name)
        val taken = others.mapTo(hashSetOf()) { it.lowercase() }
        val free = generateSequence(1) { it + 1 }.map { "$name $it" }.filter { it.lowercase() !in taken }
        return selected.zip(free.take(selected.size).toList()).toMap()
    }

    /** The one of [all] that holds the file at [path], also in a subfolder. With folders inside each other it's the innermost. */
    fun holding(path: String, all: List<Destination>): Destination? =
        all.filter { path.startsWith("${it.path}/") }.maxByOrNull { it.path.length }

    /** The one of [all] a download is in now, which may not be where it was saved. */
    fun of(h: HistoryItem, all: List<Destination>): Destination? =
        h.filePath?.let { holding(it, all) } ?: all.firstOrNull { it.id == h.destinationId }

    fun defaultPref(type: String): Pref<Long>? = when (type) {
        "audio" -> P.defaultAudioDestination
        "video" -> P.defaultVideoDestination
        else -> null
    }

    fun lastPref(type: String): Pref<Long> = when (type) {
        "video" -> P.lastVideoDestination
        "command" -> P.lastCommandDestination
        else -> P.lastAudioDestination
    }

    /** Null for commands, which save to one folder. */
    fun lastListPref(type: String): Pref<String>? = when (type) {
        "audio" -> P.lastAudioDestinations
        "video" -> P.lastVideoDestinations
        else -> null
    }

    sealed interface SaveResult {
        data class Saved(val id: Long) : SaveResult
        data class DuplicatePath(val existing: Destination) : SaveResult
    }

    /** Inserts or updates [d] (path already resolved). Refuses a path another folder already uses. */
    suspend fun save(db: AppDatabase, settings: SettingsRepository, d: Destination): SaveResult {
        val dao = db.destinations()
        dao.findByPath(d.path)?.let { if (it.id != d.id) return SaveResult.DuplicatePath(it) }
        if (d.id == 0L) {
            val id = dao.insert(d.copy(sortOrder = dao.nextOrder()))
            if (id == -1L) return SaveResult.DuplicatePath(dao.findByPath(d.path) ?: d)
            return SaveResult.Saved(id)
        }
        dao.update(d)
        // A folder that no longer takes audio (or video) can't stay the default for it.
        if (!fits(d.kind, "audio")) settings.forgetFolder(d.id, "audio")
        if (!fits(d.kind, "video")) settings.forgetFolder(d.id, "video")
        return SaveResult.Saved(d.id)
    }

    /** Points history entries at the files' new places after [FolderMove.run]. */
    suspend fun relinkHistory(db: AppDatabase, moved: List<FolderMove.Move>) {
        val dao = db.history()
        val plays = db.plays()
        moved.forEach { m ->
            if (m.isDir) { dao.updateDir(m.from, m.to); plays.updateDir(m.from, m.to) }
            else { dao.updatePath(m.from, m.to); plays.updatePath(m.from, m.to) }
        }
    }

    /**
     * Removes the shortcut (files are kept), unlinks its history, drops its playlist links with their
     * [archive] files, and clears prefs that pointed at it.
     */
    suspend fun remove(db: AppDatabase, settings: SettingsRepository, d: Destination, archive: (Long) -> File) {
        val links = db.playlists().forDestination(d.id)
        db.destinations().remove(d)
        links.forEach { archive(it.id).delete() }
        settings.forgetFolder(d.id, "audio", "video", "command")
    }
}
