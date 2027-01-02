package app.glaida.download

import app.glaida.data.MediaFiles
import java.io.File
import java.text.Normalizer
import kotlin.math.abs

/** Finds the songs of a playlist that a folder already has, under other names or in other formats. */
object ExistingSongs {
    /** [title] and [artist] are the file's tags. [durationMs] is 0 when it can't be read. */
    data class SavedFile(val file: File, val title: String?, val artist: String?, val durationMs: Long)

    data class Near(val song: PlaylistEntry, val file: SavedFile)

    /** [sure] holds archive keys. [near] is for the user to decide, in the order of the playlist. */
    data class Matches(val sure: List<String>, val near: List<Near>)

    private const val SAME_LENGTH_SEC = 3
    /** The same song can differ by this much, for example when a video has an intro. */
    private const val CLOSE_LENGTH_SEC = 30

    // From the surest kind of match to the least.
    private const val BY_ID = 0
    private const val BY_NAME = 1
    private const val BY_NAME_ONLY = 2
    private const val SIMILAR = 3

    private class Candidate(val song: PlaylistEntry, val key: String, val file: SavedFile, val kind: Int, val apart: Long)

    fun match(songs: List<PlaylistEntry>, files: List<SavedFile>): Matches {
        val (sure, near) = pairs(songs, files).partition { it.kind <= BY_NAME }
        return Matches(sure.map { it.key }, near.map { Near(it.song, it.file) })
    }

    /**
     * The file of each song that has one, also when it's only similar, by archive key. A playlist can have two videos of the same
     * title, and then the file is the one that was [downloaded].
     */
    fun filesOf(songs: List<PlaylistEntry>, files: List<SavedFile>, downloaded: Set<String> = emptySet()): Map<String, File> =
        pairs(songs, files, downloaded).associate { it.key to it.file.file }

    /** Each file matches one song at most, and the surest match gets it, or the [preferred] of two. In the order of the playlist. */
    private fun pairs(songs: List<PlaylistEntry>, files: List<SavedFile>, preferred: Set<String> = emptySet()): List<Candidate> {
        val named = files.map { it to names(it) }
        val candidates = songs.flatMap { song ->
            val key = song.archiveKey ?: return@flatMap emptyList()
            val name = if (PlaylistSync.isHidden(song) || song.isUntitled) "" else clean(song.title)
            named.mapNotNull { (file, names) ->
                // Unknown lengths come after known ones.
                val apart = if (song.durationSec > 0 && file.durationMs > 0) abs(song.durationSec - file.durationMs / 1000) else null
                kind(key, name, file, names, apart)?.let { Candidate(song, key, file, it, apart ?: Long.MAX_VALUE) }
            }
        }
        val songsDone = hashSetOf<String>()
        val filesDone = hashSetOf<File>()
        return candidates.sortedWith(compareBy({ it.kind }, { it.key !in preferred }, { it.apart }, { it.song.index })).filter { p ->
            (p.key !in songsDone && p.file.file !in filesDone).also { if (it) { songsDone += p.key; filesDone += p.file.file } }
        }.sortedBy { it.song.index }
    }

    /**
     * Which of the [saved] songs have no file any more. [playlist] is all of its songs, because a file that belongs to one
     * doesn't count for another. When in doubt, a song is there: a similar file is enough, and so is one of the same name,
     * however long it is. That's also why a song with the title of one that's there never counts: both would be one file.
     */
    fun missing(saved: List<PlaylistEntry>, playlist: List<PlaylistEntry>, files: List<SavedFile>): List<PlaylistEntry> {
        val found = match(playlist, files)
        val there = found.sure.toSet() + found.near.mapNotNull { it.song.archiveKey }
        val taken = files.flatMapTo(hashSetOf("")) { names(it) }
        playlist.filter { it.archiveKey in there }.mapTo(taken) { clean(it.title) }
        return saved.filter { it.archiveKey !in there && clean(it.title) !in taken }
    }

    private fun kind(key: String, name: String, file: SavedFile, names: Set<String>, apart: Long?): Int? = when {
        hasId(file.file.name, key) -> BY_ID
        name.isEmpty() -> null
        name in names -> when {
            apart == null -> BY_NAME_ONLY
            apart <= SAME_LENGTH_SEC -> BY_NAME
            apart <= CLOSE_LENGTH_SEC -> BY_NAME_ONLY
            else -> null
        }
        apart != null && apart <= SAME_LENGTH_SEC && names.any { similar(name, it) } -> SIMILAR
        else -> null
    }

    /** YouTube's ids can't be anything else. Other sites use short numbers or words, which only count in brackets. */
    private fun hasId(fileName: String, key: String): Boolean {
        val id = key.substringAfter(' ')
        return "[$id]" in fileName || (key.startsWith("youtube ") && id.length == 11 && id in fileName)
    }

    /** What a file may be called: its name with or without a track number, and its tags. */
    private fun names(f: SavedFile): Set<String> {
        val base = MediaFiles.baseName(f.file.name).replace(YOUTUBE_ID, "")
        return listOfNotNull(base, base.replace(TRACK_NUMBER, ""), f.title, f.title?.let { "${f.artist.orEmpty()} $it" })
            .map(::clean).filterTo(linkedSetOf()) { it.isNotEmpty() }
    }

    internal val YOUTUBE_ID = Regex("\\s*\\[[\\w-]{11}]$")
    private val TRACK_NUMBER = Regex("^\\d{1,4} - ")
    private val ACCENTS = Regex("[\\u0300-\\u036f]")
    private val APOSTROPHES = Regex("['’‘`´]")
    private val NOT_A_WORD = Regex("[^\\p{L}\\p{N}\\p{M}]+")
    internal val BRACKETS = Regex("[(\\[\\{【]([^()\\[\\]\\{\\}【】]*)[)\\]\\}】]")
    internal val UPLOAD_WORDS = setOf(
        "official", "music", "video", "audio", "lyric", "lyrics", "visualizer", "visualiser", "mv", "m", "v", "clip", "hd", "hq", "uhd", "4k", "1080p", "720p",
    )
    internal val UPLOAD_PHRASE =
        Regex("\\bofficial\\s+((music|lyrics?)\\s+)?(video|audio|visuali[sz]er|mv)\\b|\\blyrics?\\s+video\\b", RegexOption.IGNORE_CASE)

    /**
     * The words of a title, without what file names can't have and words that only describe the upload. "Live" or
     * "Remix" stay, because those are other versions.
     */
    internal fun clean(title: String): String {
        val apart = Normalizer.normalize(title.replace(APOSTROPHES, ""), Normalizer.Form.NFKD).replace(ACCENTS, "")
        val plain = Normalizer.normalize(apart, Normalizer.Form.NFC).lowercase()
        val short = plain.replace(BRACKETS) { m -> if (words(m.groupValues[1]).all(UPLOAD_WORDS::contains)) " " else m.value }
            .replace(UPLOAD_PHRASE, " ")
        return words(short).ifEmpty { words(plain) }.joinToString(" ")
    }

    internal fun words(s: String) = s.split(NOT_A_WORD).filter { it.isNotEmpty() }

    /** One name has all the words of the other, or they only differ in how a word is spelled. */
    private fun similar(a: String, b: String): Boolean {
        val (short, long) = if (a.length <= b.length) a to b else b to a
        // Japanese and Chinese have no spaces between words.
        if (short.any { it.code > 0x2E7F }) { if (short.length >= 2 && short in long) return true } else if (short.length < 4) return false
        val wa = a.split(' ').toSet()
        val wb = b.split(' ').toSet()
        val onlyA = (wa - wb).joinToString(" ")
        val onlyB = (wb - wa).joinToString(" ")
        if (onlyA.isEmpty() || onlyB.isEmpty()) return true
        // "Part 1" and "Part 2" are spelled alike too.
        return onlyA.none(Char::isDigit) && onlyB.none(Char::isDigit) && alike(onlyA, onlyB) >= 0.7
    }

    /** How many of their pairs of letters two texts share, from 0 to 1. */
    private fun alike(a: String, b: String): Double {
        val pa = a.windowed(2)
        val pb = b.windowed(2).toMutableList()
        if (pa.isEmpty() || pb.isEmpty()) return 0.0
        val total = pa.size + pb.size
        return 2.0 * pa.count(pb::remove) / total
    }

    /**
     * Where the songs of [playlist] may be: the folder itself, and the subfolders its downloads go into. [subfolder]
     * and [bySite] are the options that make those, and [sites] are the sites its songs come from.
     */
    fun dirs(root: File, playlist: String, sites: Set<String>, subfolder: Boolean, bySite: Boolean): List<File> {
        val bases = listOf(root) + if (bySite) root.folders().filter { it.name.lowercase() in sites } else emptyList()
        // yt-dlp replaces characters that a folder name can't have.
        val name = clean(playlist)
        return bases + if (subfolder && name.isNotEmpty()) bases.flatMap { it.folders() }.filter { clean(it.name) == name } else emptyList()
    }

    /**
     * Where they may be if the settings or the name of the [playlist] were different before. Without [subfolder], only a
     * subfolder with its name now is known to be its own. Leaves out the [others], which are folders saved in Glaida on
     * their own.
     */
    fun dirsEver(root: File, playlist: String, sites: Set<String>, subfolder: Boolean, others: Set<String>): List<File> {
        val bases = listOf(root) + root.folders().filter { it.name.lowercase() in sites }
        val name = clean(playlist)
        val own = bases.flatMap { it.folders() }.filter { subfolder || (name.isNotEmpty() && clean(it.name) == name) }
        return (bases + own).distinct().filter { it == root || it.path !in others }
    }

    /**
     * The [files] in a playlist's folder, and those that were moved to another one in Glaida and so aren't deleted. The
     * history knows where a download is now: [downloaded] are the paths of the folder's own.
     */
    fun withMoved(files: List<File>, downloaded: List<String?>): List<File> =
        (files + downloaded.mapNotNull { it?.let(::File) }.filter { it.isFile }).distinct()

    private fun File.folders() = listFiles()?.filter { it.isDirectory }.orEmpty()
}
