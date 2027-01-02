package app.glaida.download

import java.io.File

/**
 * The songs that LRCLIB had no lyrics for, by the key that [app.glaida.data.MediaInfo.key] has for their file, so one with new tags
 * counts as another song. They're kept in [file] for 30 days, so that not every sync asks for them again.
 */
internal class NoLyrics(private val file: File, private val now: () -> Long = System::currentTimeMillis) {
    @Synchronized fun keys(): Set<String> = read().keys

    /** If this can't be saved, the next sync just asks again. */
    @Synchronized fun add(keys: Collection<String>) {
        if (keys.isEmpty()) return
        val all = read() + keys.associateWith { now() }
        val new = File(file.path + ".new")
        runCatching {
            new.writeText(all.entries.joinToString("") { (key, time) -> "$key $time\n" })
            check(new.renameTo(file))
        }.onFailure { new.delete() }
    }

    private fun read(): Map<String, Long> = runCatching { file.readLines() }.getOrDefault(emptyList()).mapNotNull { line ->
        val time = line.substringAfter(' ', "").toLongOrNull() ?: return@mapNotNull null
        // A time to come is from before the clock was put right.
        if (now() - time in 0 until KEEP_MS) line.substringBefore(' ') to time else null
    }.toMap()

    private companion object {
        /** Someone can add lyrics at any time. */
        const val KEEP_MS = 30L * 24 * 3_600_000
    }
}
