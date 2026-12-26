package app.glaida.data

import app.glaida.GlaidaApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** What the songs in a folder can be sorted by. [fromTags] says that the files have to be read for it. */
enum class SongSort(val id: String, val label: String, val fromTags: Boolean = false) {
    Name("name", "Name"),
    Title("title", "Title", fromTags = true),
    Artist("artist", "Artist", fromTags = true),
    Added("added", "Date added"),
    Length("length", "Length", fromTags = true),
    Size("size", "Size"),
}

/** How a folder shows its songs. */
enum class SongView(val id: String, val label: String, val grid: Boolean = false) {
    List("list", "List"),
    Compact("compact", "Compact list"),
    Text("text", "List without images"),
    Grid("grid", "Grid", grid = true),
    SmallGrid("small_grid", "Small grid", grid = true);

    companion object {
        fun of(id: String): SongView = entries.firstOrNull { it.id == id } ?: List
    }
}

/** The order of the songs in every folder, which is also the one they play in. The list and the queue both get it from here. */
data class SongOrder(val sort: SongSort = SongSort.Name, val reverse: Boolean = false) {
    /** What a file can be sorted by. [addedAt] and [lengthMs] are 0 when they aren't known. */
    class Song(val file: File, val title: String, val artist: String?, val lengthMs: Long, val addedAt: Long, val bytes: Long)

    /** Text goes from A to Z, and the newest, longest and largest come first. Songs without what it's sorted by are always last. */
    fun sorted(songs: List<Song>): List<Song> = when (sort) {
        SongSort.Name -> by(songs, MediaFiles.naturalOrder) { it.file.name }
        // In lower case, so that songs by "ABBA" and "Abba" aren't apart.
        SongSort.Title -> by(songs, MediaFiles.naturalOrder) { it.title.lowercase() }
        SongSort.Artist -> by(songs, MediaFiles.naturalOrder) { it.artist?.lowercase() }
        SongSort.Added -> by(songs, reverseOrder()) { s -> s.addedAt.takeIf { it > 0 } }
        SongSort.Length -> by(songs, reverseOrder()) { s -> s.lengthMs.takeIf { it > 0 } }
        SongSort.Size -> by(songs, reverseOrder()) { it.bytes }
    }

    private fun <T : Any> by(songs: List<Song>, order: Comparator<T>, key: (Song) -> T?): List<Song> {
        val (known, unknown) = songs.map { key(it) to it }.partition { it.first != null }
        val names = compareBy<Pair<T?, Song>, String>(MediaFiles.naturalOrder) { it.second.file.name }
        val keys = Comparator<Pair<T?, Song>> { a, b -> order.compare(a.first!!, b.first!!) }
        return (known.sortedWith((if (reverse) keys.reversed() else keys).then(names)) + unknown.sortedWith(names)).map { it.second }
    }

    /** The playable files in [dir] in this order; empty when it can't be read. */
    suspend fun list(app: GlaidaApp, dir: File): List<File> = withContext(Dispatchers.IO) {
        val files = MediaFiles.list(dir)
        if (sort == SongSort.Name) return@withContext if (reverse) files.reversed() else files
        val tags = if (sort.fromTags) SongTags.load(app, dir, files) else emptyMap()
        // The history knows when a file was downloaded, also after something else has changed it.
        val saved = if (sort == SongSort.Added) app.db.history().savedAt().associate { it.path to it.at } else emptyMap()
        sorted(files.map { f ->
            val t = tags[f]
            Song(f, t?.title ?: MediaFiles.baseName(f.name), t?.artist, t?.lengthMs ?: 0, saved[f.path] ?: f.lastModified(), f.length())
        }).map { it.file }
    }

    companion object {
        fun of(s: Settings) = SongOrder(SongSort.entries.firstOrNull { it.id == s[P.songSort] } ?: SongSort.Name, s[P.songSortReverse])
    }
}
