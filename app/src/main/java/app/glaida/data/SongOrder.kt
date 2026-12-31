package app.glaida.data

import androidx.annotation.StringRes
import app.glaida.GlaidaApp
import app.glaida.R
import app.glaida.data.db.FolderOrder
import app.glaida.data.db.LinkedPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** What the songs in a folder can be sorted by. [fromTags] says that the files have to be read for it. */
enum class SongSort(val id: String, @StringRes val label: Int, val fromTags: Boolean = false) {
    /** As in the folder's linked playlists, and then as downloaded. */
    Original("original", R.string.sort_original),
    Name("name", R.string.sort_name),
    Title("title", R.string.tag_title, fromTags = true),
    Artist("artist", R.string.tag_artist, fromTags = true),
    Added("added", R.string.sort_added),
    Length("length", R.string.sort_length, fromTags = true),
    Size("size", R.string.sort_size),
    /** By hand, and only in the folders where it was chosen. */
    Custom("custom", R.string.sort_custom),
}

/** How a folder shows its songs. */
enum class SongView(val id: String, @StringRes val label: Int, val grid: Boolean = false) {
    List("list", R.string.view_list),
    Compact("compact", R.string.view_compact),
    Text("text", R.string.view_text),
    Grid("grid", R.string.view_grid, grid = true),
    SmallGrid("small_grid", R.string.view_small_grid, grid = true);

    companion object {
        fun of(id: String): SongView = entries.firstOrNull { it.id == id } ?: List
    }
}

/**
 * The order of the songs in a folder, which is also the one they play in. The list and the queue both get it from here.
 * [names] are the files in the order of [SongSort.Custom] or, for [SongSort.Original], in that of the playlists.
 */
data class SongOrder(val sort: SongSort = SongSort.Original, val reverse: Boolean = false, val names: List<String> = emptyList()) {
    /** What a file can be sorted by. [addedAt] and [lengthMs] are 0 when they aren't known. */
    class Song(val file: File, val title: String, val artist: String?, val lengthMs: Long, val addedAt: Long, val bytes: Long)

    /** Text goes from A to Z, and the newest, longest and largest come first. Songs without what it's sorted by are always last. */
    fun sorted(songs: List<Song>): List<Song> = when (sort) {
        SongSort.Original -> custom(songs).let { if (reverse) it.reversed() else it }
        SongSort.Name -> by(songs, MediaFiles.naturalOrder) { it.file.name }
        // In lower case, so that songs by "ABBA" and "Abba" aren't apart.
        SongSort.Title -> by(songs, MediaFiles.naturalOrder) { it.title.lowercase() }
        SongSort.Artist -> by(songs, MediaFiles.naturalOrder) { it.artist?.lowercase() }
        SongSort.Added -> by(songs, reverseOrder()) { s -> s.addedAt.takeIf { it > 0 } }
        SongSort.Length -> by(songs, reverseOrder()) { s -> s.lengthMs.takeIf { it > 0 } }
        SongSort.Size -> by(songs, reverseOrder()) { it.bytes }
        SongSort.Custom -> custom(songs)
    }

    /** Songs that aren't in [names], such as those that came after an order was made by hand, go to the end, the oldest first. */
    private fun custom(songs: List<Song>): List<Song> {
        val place = names.withIndex().associate { (i, name) -> name to i }
        val (known, new) = songs.partition { it.file.name in place }
        return known.sortedBy { place[it.file.name] } + new.sortedWith(compareBy<Song> { it.addedAt }.thenBy(MediaFiles.naturalOrder) { it.file.name })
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
        val saved = if (sort == SongSort.Added || sort == SongSort.Custom || sort == SongSort.Original) app.db.history().savedAt().associate { it.path to it.at } else emptyMap()
        sorted(files.map { f ->
            val t = tags[f]
            Song(f, t?.title ?: MediaFiles.baseName(f.name), t?.artist, t?.lengthMs ?: 0, saved[f.path] ?: f.lastModified(), f.length())
        }).map { it.file }
    }

    companion object {
        /** The order for all folders, or the folder's [own] one while that's in use. [links] are the folder's playlists, in their order. */
        fun of(s: Settings, own: FolderOrder? = null, links: List<LinkedPlaylist> = emptyList()): SongOrder {
            if (own?.active == true) return SongOrder(SongSort.Custom, names = own.names)
            val sort = SongSort.entries.firstOrNull { it.id == s[P.songSort] && it != SongSort.Custom } ?: SongSort.Original
            // A song that's in two playlists has its place in the first.
            val names = if (sort == SongSort.Original) links.flatMap { l -> l.songs.map { it.name } }.distinct() else emptyList()
            return SongOrder(sort, s[P.songSortReverse], names)
        }
    }
}
