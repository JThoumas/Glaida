package app.glaida.data

import java.io.File

/** Deletes songs and videos with the cover and subtitle files that belong to them, and nothing else. */
object MediaDelete {
    private val COVERS = setOf("jpg", "jpeg", "webp", "png")
    private val SUBTITLES = setOf("srt", "vtt", "ass", "ssa", "lrc", "ttml", "srv1", "srv2", "srv3", "json3")
    /** yt-dlp puts the language before the ending, as in "Song.en.srt" or "Song.pt-BR.vtt". */
    internal val LANGUAGE = Regex("\\.[A-Za-z]{2,3}(-[A-Za-z0-9]+)*$")

    /** What deleting the media of a folder would remove. */
    data class Size(val media: Int, val extras: Int, val bytes: Long)

    /** [deleted] are the paths that are gone now, and [failed] is how many of the songs are still there. */
    data class Result(val deleted: List<String>, val failed: Int)

    /** The covers and subtitles among [others] that belong to the [deleted] media files and to none that stays. */
    fun extras(deleted: Collection<String>, others: Collection<String>): List<String> {
        val gone = deleted.mapTo(hashSetOf(), MediaFiles::baseName)
        val kept = others.filter(MediaFiles::isMedia).mapTo(hashSetOf(), MediaFiles::baseName)
        return others.filter { name ->
            val base = MediaFiles.baseName(name)
            val owners = when (name.substringAfterLast('.', "").lowercase()) {
                in COVERS -> listOf(base)
                in SUBTITLES -> listOf(base, base.replace(LANGUAGE, ""))
                else -> emptyList()
            }
            owners.any { it in gone } && owners.none { it in kept }
        }
    }

    /** Counts what's directly in [dir]. Folders inside it are never part of a delete. */
    fun size(dir: File): Size = size(MediaFiles.list(dir))

    /** Counts [media] files with what would go with them. */
    fun size(media: Collection<File>): Size {
        val extras = media.groupBy { it.parentFile }.flatMap { (dir, files) ->
            val names = files.mapTo(hashSetOf()) { it.name }
            if (dir == null) emptyList() else extras(names, others(dir, names)).map { File(dir, it) }
        }
        return Size(media.size, extras.size, media.sumOf { it.length() } + extras.sumOf { it.length() })
    }

    /** Deletes [songs], then the covers and subtitles that no remaining file uses. A song that's already gone counts as deleted. */
    fun run(songs: Collection<File>): Result {
        val (gone, failed) = songs.distinct().partition { f -> if (f.isFile) f.delete() else !f.exists() }
        val extras = gone.groupBy { it.parentFile }.flatMap { (dir, files) ->
            if (dir == null) emptyList()
            else extras(files.map { it.name }, others(dir, emptySet())).map { File(dir, it) }.filter { it.delete() }
        }
        return Result((gone + extras).map { it.path }, failed.size)
    }

    private fun others(dir: File, except: Set<String>): List<String> =
        dir.listFiles()?.filter { it.isFile && it.name !in except }?.map { it.name }.orEmpty()
}
