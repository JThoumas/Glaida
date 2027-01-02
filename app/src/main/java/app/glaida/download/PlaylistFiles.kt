package app.glaida.download

import app.glaida.data.db.LinkedPlaylist
import java.io.File

/** What is deleted with a linked playlist: its [files]. [staying] is how many of its songs have another reason to be there. */
data class PlaylistFiles(val files: List<File>, val staying: Int) {
    /** A playlist with the [files] of its songs, by archive key. */
    class Of(val link: LinkedPlaylist, val files: Map<String, File>)

    companion object {
        /**
         * The file of each song of [link] in [dirs], where the first folder that has one counts. Shared storage ignores case, and so
         * does this.
         */
        fun of(link: LinkedPlaylist, dirs: List<List<File>>): Of {
            val named = dirs.map { files -> files.associateBy { it.name.lowercase() } }
            return Of(link, link.songs.mapNotNull { s -> named.firstNotNullOfOrNull { it[s.name.lowercase()] }?.let { s.key to it } }.toMap())
        }

        /**
         * Only what came from the [playlist] goes. [saved] are files that Glaida saved in the folder, with the address each came from.
         * For a file that isn't one of those, [before] are the keys of the songs that were there when the playlist was linked. What one
         * of the [others] has stays too.
         */
        fun choose(playlist: Of, others: List<Of>, saved: List<Pair<File, String>>, before: Set<String>): PlaylistFiles {
            fun id(f: File) = f.path.lowercase()
            val from = saved.groupBy({ id(it.first) }, { it.second })
            val theirs = others.flatMapTo(hashSetOf()) { o -> o.files.values.map(::id) }
            val theirUrls = others.mapTo(hashSetOf()) { it.link.url }
            fun isShared(f: File) = id(f) in theirs || from[id(f)].orEmpty().any { it in theirUrls }
            fun isOwn(f: File, key: String?) = from[id(f)]?.contains(playlist.link.url) ?: (key !in before)

            val (go, stay) = playlist.files.entries.partition { (key, f) -> !isShared(f) && isOwn(f, key) }
            // A link doesn't know all of its songs if its last sync didn't finish.
            val more = saved.filter { it.second == playlist.link.url }.map { it.first }.filterNot(::isShared)
            return PlaylistFiles((go.map { it.value } + more).distinctBy(::id), stay.distinctBy { id(it.value) }.size)
        }
    }
}
