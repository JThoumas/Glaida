package app.glaida.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.util.Locale

/**
 * The lyrics of a song, from its tags or from a file next to it. Glaida never looks them up online. If they're [timed],
 * the lines are in the order of their times, and one without text is a pause. Otherwise all times are 0.
 */
data class Lyrics(val lines: List<Line>, val timed: Boolean) {
    data class Line(val timeMs: Long, val text: String)

    /** The line that's sung at [positionMs], the first one if several start together, or -1 before all of them. */
    fun lineAt(positionMs: Long): Int {
        if (!timed) return -1
        val last = lines.indexOfLast { it.timeMs <= positionMs }
        return if (last < 0) -1 else lines.indexOfFirst { it.timeMs == lines[last].timeMs }
    }

    companion object {
        private const val MAX_BYTES = 1_000_000L

        /** "[01:02.34]". Some files have a colon before the decimals as well. */
        private const val TIME = """(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?"""
        private val time = Regex("""\[$TIME]""")
        private val times = Regex("""^\s*(?:\[$TIME]\s*)+""")
        private val wordTime = Regex("""<$TIME>|\[$TIME]""")
        private val spaces = Regex("""[ \t]+""")
        private val offset = Regex("""^\s*\[offset:\s*([+-]?\d{1,9})\s*]\s*$""", RegexOption.IGNORE_CASE)
        /** Such as "[ar:Someone]". Only the usual names count, because lyrics can have headings such as "[Chorus: Someone]". */
        private val info = Regex("""^\s*\[(?:ar|al|ti|au|by|re|ve|la|id|tool|length|offset|#):.*]\s*$""", RegexOption.IGNORE_CASE)

        /** Lyrics as plain text or in the LRC format. Null when there's nothing to show. */
        fun parse(text: String): Lyrics? {
            val rows = text.removePrefix("\uFEFF").lines()
            val shift = rows.firstNotNullOfOrNull { offset.find(it) }?.let { it.groupValues[1].toLong() } ?: 0L
            val found = mutableListOf<Pair<List<Long>, StringBuilder>>()
            for (row in rows) {
                val start = times.find(row)
                if (start != null) {
                    val words = row.substring(start.range.last + 1).replace(wordTime, " ").replace(spaces, " ").trim()
                    found += time.findAll(start.value).map { (ms(it) - shift).coerceAtLeast(0L) }.toList() to StringBuilder(words)
                } else if (row.isNotBlank() && !info.matches(row)) found.lastOrNull()?.second?.append('\n')?.append(row.trim())
            }
            val lines = found.flatMap { (at, words) -> at.map { Line(it, words.toString().trim()) } }.sortedBy { it.timeMs }
            // Plain lyrics can be saved with the same time on every line.
            return if (lines.size == 1 || lines.distinctBy { it.timeMs }.size > 1) Lyrics(lines, timed = true).takeIf { l -> l.lines.any { it.text.isNotEmpty() } }
            else plain(if (lines.isEmpty()) rows.filterNot(info::matches) else lines.map { it.text })
        }

        private fun plain(rows: List<String>): Lyrics? = rows.map { it.trimEnd() }
            .dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }
            .takeIf { it.isNotEmpty() }?.let { l -> Lyrics(l.map { Line(0L, it) }, timed = false) }

        private fun ms(m: MatchResult): Long {
            val (minutes, seconds, decimals) = m.destructured
            return (minutes.toLong() * 60 + seconds.toLong()) * 1000 + decimals.padEnd(3, '0').toLong()
        }

        /** LRC files don't say which encoding they have. */
        internal fun decode(bytes: ByteArray): String {
            fun at(i: Int) = bytes.getOrNull(i)?.toInt()?.and(0xFF) ?: -1
            // Without a mark, UTF-16 shows by the empty half of its first character, which is usually a bracket.
            val wide = when {
                at(0) == 0xFF && at(1) == 0xFE || at(0) > 0 && at(1) == 0 -> Charsets.UTF_16LE
                at(0) == 0xFE && at(1) == 0xFF || at(0) == 0 && at(1) > 0 -> Charsets.UTF_16BE
                else -> null
            }
            val text = if (wide != null) String(bytes, wide) else try {
                Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
            } catch (_: CharacterCodingException) {
                String(bytes, charset("windows-1252"))
            }
            return text.removePrefix("\uFEFF")
        }

        /**
         * The LRC files of [mediaName] among the folder's [siblings], the best one first: "Song.lrc", then those with a
         * language, as "Song.en.lrc", where the phone's own [language] goes before the others.
         */
        internal fun find(mediaName: String, siblings: Collection<String>, language: String = Locale.getDefault().language): List<String> {
            val base = MediaFiles.baseName(mediaName)
            val files = siblings.filter { it.substringAfterLast('.', "").equals("lrc", ignoreCase = true) }.sorted()
            val songs = siblings.filter(MediaFiles::isMedia).mapTo(hashSetOf(), MediaFiles::baseName)
            val (own, others) = files.filter { f ->
                MediaFiles.baseName(f).let { it == base || (it !in songs && it.replace(MediaDelete.LANGUAGE, "") == base) }
            }.partition { MediaFiles.baseName(it) == base }
            return own + others.sortedByDescending {
                MediaFiles.baseName(it).removePrefix("$base.").substringBefore('-').equals(language, ignoreCase = true)
            }
        }

        /** Timed lyrics are better than plain ones, and the song's own tags better than a file. */
        suspend fun load(song: File): Lyrics? = withContext(Dispatchers.IO) {
            // The queue can still hold a song that was deleted.
            if (!song.isFile) return@withContext null
            val own = SongDetails.read(song).tags[SongDetails.Tag.Lyrics]?.let(::parse)
            if (own?.timed == true) return@withContext own
            val file = file(song)
            if (file?.timed == true) file else own ?: file
        }

        /** The first file with timed lyrics, or else the first one with any. */
        private fun file(song: File): Lyrics? {
            var plain: Lyrics? = null
            for (name in find(song.name, song.parentFile?.list()?.toList().orEmpty())) {
                val f = File(song.parentFile, name)
                val lyrics = runCatching { f.takeIf { it.length() <= MAX_BYTES }?.readBytes() }.getOrNull()?.let { parse(decode(it)) }
                if (lyrics?.timed == true) return lyrics
                plain = plain ?: lyrics
            }
            return plain
        }
    }
}
