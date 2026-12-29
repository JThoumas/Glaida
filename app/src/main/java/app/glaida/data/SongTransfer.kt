package app.glaida.data

import java.io.File
import java.util.Locale

/** Moves or copies songs and videos to another folder, with the cover and subtitle files that belong to them. Never overwrites. */
object SongTransfer {
    /** One file on its way. With [move] false, the original stays. */
    data class Step(val from: File, val to: File, val move: Boolean)

    /** Media files that share their name, and the [extras] that go along. */
    data class Group(val media: List<Step>, val extras: List<Step>) {
        val steps get() = media + extras
    }

    /** [moved] and [copied] are complete, media and extras. [failed] and [leftover] count media: not there, or there with the original still in its old place too. */
    data class Result(val moved: List<FolderMove.Move>, val copied: List<String>, val done: Int, val failed: Int, val leftover: Int)

    /** Songs that are already in [dir] are left out. Reads the folders, so call it on IO. */
    fun plan(songs: Collection<File>, dir: File, copy: Boolean): List<Group> {
        // Phone storage doesn't tell "Song" and "song" apart.
        val taken = dir.list().orEmpty().mapTo(hashSetOf(), ::fold)
        return songs.distinct().filter { it.parentFile != null && it.parentFile != dir }.groupBy { it.parentFile!! }.flatMap { (source, files) ->
            val names = files.map { it.name }
            val others = source.listFiles()?.filter { it.isFile }?.map { it.name }.orEmpty() - names.toSet()
            // A cover that a file staying behind uses as well is copied.
            val free = MediaDelete.extras(names, others).toSet()
            val extras = MediaDelete.extras(names, others.filterNot(MediaFiles::isMedia)).toMutableSet()
            // The longest name first, so "Song.en.srt" goes with "Song.en.mp3" if there is one, and else with "Song.mp3".
            names.groupBy(MediaFiles::baseName).entries.sortedByDescending { it.key.length }.associate { (base, media) ->
                val own = extras.filter { it.startsWith("$base.") }
                extras -= own.toSet()
                val to = freeBase(base, media + own, taken)
                fun step(name: String, move: Boolean) = Step(File(source, name), File(dir, to + name.removePrefix(base)), move)
                (media + own).mapTo(taken) { fold(to + it.removePrefix(base)) }
                base to Group(media.map { step(it, !copy) }, own.map { step(it, !copy && it in free) })
            }.let { groups -> names.map(MediaFiles::baseName).distinct().map(groups::getValue) }
        }
    }

    /** [base], or the first "base (n)" with which none of [names] is in [taken]. */
    private fun freeBase(base: String, names: List<String>, taken: Set<String>): String =
        (sequenceOf(base) + generateSequence(2) { it + 1 }.map { "$base ($it)" })
            .first { b -> names.none { fold(b + it.removePrefix(base)) in taken } }

    private fun fold(name: String) = name.lowercase(Locale.ROOT)

    /** How much room the files need that can't just be renamed. */
    fun bytesToCopy(groups: List<Group>): Long = groups.flatMap { it.steps }.filterNot(::canRename).sumOf { it.from.length() }

    private fun canRename(s: Step) = s.move && FolderMove.volumeOf(s.from.path) == FolderMove.volumeOf(s.to.path)

    /** Carries out one [group]. [rename] and [delete] are swappable for tests. A copy stops as soon as [goOn] says no. Call on IO. */
    fun run(
        group: Group,
        rename: (File, File) -> Boolean = { a, b -> a.renameTo(b) },
        delete: (File) -> Boolean = { it.delete() },
        goOn: () -> Boolean = { true },
    ): Result {
        val moved = mutableListOf<FolderMove.Move>()
        val copied = mutableListOf<String>()
        var leftover = 0
        /** Whether [s] is complete in its new place. */
        fun carry(s: Step, isMedia: Boolean): Boolean {
            if (!s.from.isFile || s.to.exists()) return false
            if (!(canRename(s) && rename(s.from, s.to))) {
                if (!copy(s.from, s.to, goOn)) return false
                if (!s.move) { copied += s.to.path; return true }
                if (!delete(s.from) && isMedia) leftover++
            }
            moved += FolderMove.Move(s.from.path, s.to.path, isDir = false)
            return true
        }
        val done = group.media.count { carry(it, isMedia = true) }
        // One that has to stay behind keeps its cover too.
        val all = done == group.media.size
        if (done > 0) group.extras.forEach { carry(if (all) it else it.copy(move = false), isMedia = false) }
        return Result(moved, copied, done, group.media.size - done, leftover)
    }

    /** Under a hidden name until it's complete, so half a song never shows up in the folder. */
    private fun copy(from: File, to: File, goOn: () -> Boolean): Boolean {
        val part = File(to.parentFile, ".glaida-${from.name.hashCode()}.part")
        val ok = runCatching {
            from.inputStream().use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(1 shl 16)
                    while (true) {
                        if (!goOn()) return@runCatching false
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                    }
                }
            }
            part.setLastModified(from.lastModified())
            part.length() == from.length() && !to.exists() && part.renameTo(to)
        }.getOrDefault(false)
        if (!ok) part.delete()
        return ok
    }
}
