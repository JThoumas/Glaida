package app.glaida.download

/**
 * Puts yt-dlp's errors on one line. For a download that breaks off it prints "ERROR: ", goes back to the start of the line
 * and then says what's wrong, which arrives here as two lines.
 */
internal class ErrorLines {
    private var cut = false

    /** The [line] to go on with, or null if the rest of it is still to come. */
    fun next(line: String): String? {
        val text = line.trim()
        if (text == MARK) { cut = true; return null }
        if (!cut || text.isEmpty()) return text
        cut = false
        return "$MARK $text"
    }

    companion object {
        private const val MARK = "ERROR:"

        /** What [output] says went wrong, without the mark. Null if it says nothing. */
        fun reason(output: String): String? {
            val join = ErrorLines()
            val lines = output.lines().mapNotNull(join::next).filter { it.isNotEmpty() }
            val line = lines.lastOrNull { it.contains("ERROR", true) } ?: lines.lastOrNull()
            return line?.substringAfter(MARK)?.trim()?.takeIf { it.isNotEmpty() }
        }
    }
}
