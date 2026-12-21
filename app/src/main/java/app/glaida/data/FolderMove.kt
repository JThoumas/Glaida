package app.glaida.data

import java.io.File

/**
 * Moving a folder's contents when its path is edited (D7). [plan] is pure so it can be unit tested; [run]
 * does the file work and must be called on an IO dispatcher.
 */
object FolderMove {
    /** One entry at the top level of the old folder. */
    data class Entry(val name: String, val isDir: Boolean)

    data class Move(val from: String, val to: String, val isDir: Boolean)

    data class Plan(
        val from: String,
        val to: String,
        val moves: List<Move>,
        /** Entries left in place because they are, or hold, the new folder or another saved folder. */
        val kept: List<String>,
    ) {
        val files: Int get() = moves.count { !it.isDir }
        val folders: Int get() = moves.count { it.isDir }
        val isEmpty: Boolean get() = moves.isEmpty()
    }

    data class Result(val moved: List<Move>, val failed: List<Move>) {
        val total: Int get() = moved.size + failed.size
    }

    /**
     * Plans moving every top-level entry of [from] into [to]. [existing] are the names already in [to];
     * a clash gets a " (1)", " (2)", … suffix before the extension. [protected] are other saved folders'
     * paths: an entry that is one of them, or holds one, stays where it is, and so does an entry that holds
     * [to] itself.
     */
    fun plan(from: String, to: String, entries: List<Entry>, existing: Set<String>, protected: Set<String>): Plan {
        if (from == to) return Plan(from, to, emptyList(), emptyList())
        val keep = protected + to
        val taken = existing.toMutableSet()
        val moves = mutableListOf<Move>()
        val kept = mutableListOf<String>()
        for (e in entries.sortedBy { it.name }) {
            val src = "$from/${e.name}"
            if (keep.any { it == src || it.startsWith("$src/") }) { kept += e.name; continue }
            val name = freeName(e.name, e.isDir, taken)
            taken += name
            moves += Move(src, "$to/$name", e.isDir)
        }
        return Plan(from, to, moves, kept)
    }

    /** [name], or the first "name (n).ext" not in [taken]. Folders and dot files get the suffix at the end. */
    fun freeName(name: String, isDir: Boolean, taken: Set<String>): String {
        if (name !in taken) return name
        val dot = name.lastIndexOf('.')
        val (base, ext) = if (isDir || dot <= 0) name to "" else name.substring(0, dot) to name.substring(dot)
        var n = 1
        while ("$base ($n)$ext" in taken) n++
        return "$base ($n)$ext"
    }

    /** The storage volume a path lives on: "/storage/emulated/0", "/storage/1234-ABCD", or "/" otherwise. */
    fun volumeOf(path: String): String {
        val parts = path.trimStart('/').split('/')
        return when {
            parts.size >= 3 && parts[0] == "storage" && parts[1] == "emulated" -> "/storage/emulated/${parts[2]}"
            parts.size >= 2 && parts[0] == "storage" && parts[1] != "emulated" && parts[1] != "self" -> "/storage/${parts[1]}"
            else -> "/"
        }
    }

    /** Reads [from] and [to] from disk and plans the move. Call on IO. */
    fun scan(from: String, to: String, protected: Set<String>): Plan {
        val entries = File(from).listFiles()?.map { Entry(it.name, it.isDirectory) }.orEmpty()
        val existing = File(to).list()?.toSet().orEmpty()
        return plan(from, to, entries, existing, protected)
    }

    /**
     * Carries out [plan]: rename when both paths share a volume, otherwise (or when the rename fails) copy and
     * then delete the source. [rename] is swappable for tests. Call on IO.
     */
    fun run(plan: Plan, rename: (File, File) -> Boolean = { a, b -> a.renameTo(b) }): Result {
        val moved = mutableListOf<Move>()
        val failed = mutableListOf<Move>()
        if (plan.moves.isNotEmpty() && !Storage.ensureDir(plan.to)) return Result(emptyList(), plan.moves)
        val sameVolume = volumeOf(plan.from) == volumeOf(plan.to)
        for (m in plan.moves) {
            val src = File(m.from)
            val dst = File(m.to)
            val ok = !dst.exists() && src.exists() &&
                ((sameVolume && rename(src, dst)) || copyThenDelete(src, dst))
            if (ok) moved += m else failed += m
        }
        return Result(moved, failed)
    }

    /** Copies [src] (file or folder) to [dst], then deletes [src]. On a failed copy the partial copy is removed. */
    private fun copyThenDelete(src: File, dst: File): Boolean {
        val copied = runCatching { src.copyRecursively(dst, overwrite = false) }.getOrDefault(false)
        if (!copied) { dst.deleteRecursively(); return false }
        src.deleteRecursively()
        return true
    }
}
