package app.glaida.data

import java.io.File

/** Which files in a folder count as playable media, in what order they play, and where their cover art is. */
object MediaFiles {
    val AUDIO = setOf("mp3", "m4a", "aac", "opus", "ogg", "oga", "flac", "wav", "wma", "mka", "weba", "aiff", "aif", "amr")
    val VIDEO = setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp", "ts", "flv", "wmv", "mpg", "mpeg")
    private val IMAGE = listOf("jpg", "jpeg", "webp", "png")

    private fun ext(name: String) = name.substringAfterLast('.', "").lowercase()

    fun isMedia(name: String): Boolean = !name.startsWith(".") && ext(name).let { it in AUDIO || it in VIDEO }
    fun isVideo(name: String): Boolean = ext(name) in VIDEO

    /**
     * The file a player queue item may open: [path] must be absolute and, once `..` and links are resolved,
     * an existing media file outside the app-private `/data` tree. Anything else is null.
     */
    fun playable(path: String): File? {
        val raw = File(path)
        if (!raw.isAbsolute) return null
        val f = runCatching { raw.canonicalFile }.getOrNull() ?: return null
        if (f.path == "/data" || f.path.startsWith("/data/")) return null
        return f.takeIf { it.isFile && isMedia(it.name) }
    }

    /** The name without its extension, shown when a file has no title tag. */
    fun baseName(name: String): String = name.substringBeforeLast('.').ifEmpty { name }

    /** Case-insensitive, with runs of digits compared as numbers, so "Track 2" comes before "Track 10". */
    val naturalOrder: Comparator<String> = Comparator { a, b ->
        var i = 0; var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]; val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                val si = i; val sj = j
                while (i < a.length && a[i].isDigit()) i++
                while (j < b.length && b[j].isDigit()) j++
                val na = a.substring(si, i).trimStart('0'); val nb = b.substring(sj, j).trimStart('0')
                if (na.length != nb.length) return@Comparator na.length - nb.length
                val c = na.compareTo(nb)
                if (c != 0) return@Comparator c
            } else {
                val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (c != 0) return@Comparator c
                i++; j++
            }
        }
        val rest = (a.length - i) - (b.length - j)
        if (rest != 0) rest else a.compareTo(b)
    }

    /** The media file names among [names], in play order. */
    fun filterAndSort(names: Collection<String>): List<String> = names.filter(::isMedia).sortedWith(naturalOrder)

    /**
     * A cover image next to [mediaName] with the same base name (as yt-dlp writes with --write-thumbnail),
     * looked up among the folder's [siblings]. Prefers jpg, then webp, then png; extension case is ignored.
     */
    fun sidecar(mediaName: String, siblings: Collection<String>): String? {
        val base = baseName(mediaName)
        val byExt = siblings.filter { baseName(it) == base && it != mediaName }.associateBy { ext(it) }
        return IMAGE.firstNotNullOfOrNull { byExt[it] }
    }

    /** The playable files in [dir], in play order; empty when it can't be read. */
    fun list(dir: File): List<File> {
        val files = dir.listFiles()?.filter { it.isFile } ?: return emptyList()
        val byName = files.associateBy { it.name }
        return filterAndSort(byName.keys).map { byName.getValue(it) }
    }
}
