package app.glaida.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Finds the other files of a song, such as the same song in another folder or in another format. */
object SongCopies {
    /** How far below a saved folder its songs can be: in one folder per site, and in that one per playlist. */
    private const val LEVELS = 2

    /**
     * Whether [a] and [b] are the same recording: the same title and artist, the same length, and both live or a remix, or
     * neither. If the artist of one isn't known, only the same file name counts. A song and its video aren't copies.
     */
    internal fun isCopy(a: File, aTags: SongTags.Tags, b: File, bTags: SongTags.Tags): Boolean {
        // First, because it's quick and leaves almost none.
        if (!LrcLib.isSameLength(aTags.lengthMs, bTags.lengthMs) || a.path.equals(b.path, ignoreCase = true)) return false
        if (MediaFiles.isVideo(a.name) != MediaFiles.isVideo(b.name)) return false
        val (x, y) = listOf(aTags, bTags).map { LrcLib.Song(it.title, it.artist, it.lengthMs) }
        return if (LrcLib.canMatch(x) && LrcLib.canMatch(y)) LrcLib.isSame(x, y)
        else MediaFiles.baseName(a.name).equals(MediaFiles.baseName(b.name), ignoreCase = true)
    }

    /** The folders [roots] and those in them that downloads can go into. */
    internal fun dirs(roots: List<File>): List<File> {
        fun File.below() = listFiles { f -> f.isDirectory && !f.name.startsWith(".") && f.name != "Android" }.orEmpty().toList()
        return generateSequence(roots) { level -> level.flatMap { it.below() } }.take(LEVELS + 1).flatten().distinct().toList()
    }

    /**
     * The copies of each of the [songs] in the folders [roots]. Reads the tags of all songs there. That takes seconds the first
     * time, and then they're kept.
     */
    suspend fun find(ctx: Context, songs: Collection<File>, roots: List<File>): Map<File, List<File>> = withContext(Dispatchers.IO) {
        val known = songs.mapNotNull { song -> MediaInfo.tags(song)?.let { song to it } }
        if (known.isEmpty()) return@withContext emptyMap()
        val all = dirs(roots).flatMap { dir -> MediaFiles.list(dir).takeIf { it.isNotEmpty() }?.let { SongTags.load(ctx, dir, it).toList() }.orEmpty() }
        known.associate { (song, tags) -> song to all.filter { (file, its) -> isCopy(song, tags, file, its) }.map { it.first } }
    }
}
