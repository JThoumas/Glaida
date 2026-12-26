package app.glaida.data

import java.io.File
import java.io.RandomAccessFile

/** Reads the description of an MP4 or M4A file, which Media3 and Android skip. yt-dlp puts the one of the video there. */
internal object Mp4Description {
    private const val MAX_BYTES = 1_000_000L

    /** The longer one of the short ("desc") and the long ("ldes") description, or null. */
    fun read(file: File): String? = try {
        RandomAccessFile(file, "r").use { f ->
            // The boxes are nested: moov > udta > meta > ilst > desc > data.
            val tags = listOf("moov", "udta", "meta", "ilst").fold<String, LongRange?>(0 until f.length()) { inside, name ->
                // "meta" has a version of 4 bytes before its content.
                inside?.let { f.box(name, it) }?.let { if (name == "meta") it.first + 4..it.last else it }
            }
            listOf("desc", "ldes").mapNotNull { name ->
                val data = tags?.let { f.box(name, it) }?.let { f.box("data", it) } ?: return@mapNotNull null
                // The type and the language come before the text.
                val start = data.first + 8
                val size = data.last + 1 - start
                if (size !in 1..MAX_BYTES) return@mapNotNull null
                f.seek(start)
                String(ByteArray(size.toInt()).also(f::readFully), Charsets.UTF_8).replace("\r\n", "\n").trim().ifEmpty { null }
            }.maxByOrNull { it.length }
        }
    } catch (_: Exception) {
        null
    }

    /** Where the content of the first box called [name] is, among those [inside]. Null when there's none or it doesn't fit. */
    private fun RandomAccessFile.box(name: String, inside: LongRange): LongRange? {
        var at = inside.first
        while (at + 8 <= inside.last + 1) {
            seek(at)
            var size = readInt().toLong() and 0xffffffffL
            val type = String(ByteArray(4).also(::readFully), Charsets.ISO_8859_1)
            var header = 8
            if (size == 1L) { size = readLong(); header = 16 }
            // The last box can go on to the end.
            if (size == 0L) size = inside.last + 1 - at
            if (size < header || size > inside.last + 1 - at) return null
            if (type == name) return at + header until at + size
            at += size
        }
        return null
    }
}
