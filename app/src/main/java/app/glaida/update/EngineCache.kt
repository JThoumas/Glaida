package app.glaida.update

import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

/**
 * Has yt-dlp keep what it prepares from YouTube's player script, which takes several seconds and is the same for every
 * video until YouTube changes the script. yt-dlp has that turned off, because the files are large and it never deletes old
 * ones. So one of the [EnginePlugins] turns it on, and [clean] deletes them.
 */
internal class EngineCache(private val cacheDir: File) {
    private val dir = File(cacheDir, "yt-dlp")
    private var users = 0

    /** Everything that [clear] deletes. */
    val files: List<File> get() = scripts() + dir

    /** The copies of prepared scripts that yt-dlp makes for a run. A canceled one leaves them behind. */
    private fun scripts(): List<File> = cacheDir.listFiles { f -> f.name.startsWith("tmp") && f.name.endsWith(".js") }.orEmpty().toList()

    /** Runs [block], during which [clear] deletes nothing. */
    fun <T> use(block: () -> T): T {
        synchronized(this) { users++ }
        try {
            return block()
        } finally {
            synchronized(this) { users-- }
        }
    }

    fun addTo(r: YoutubeDLRequest) { r.addOption("--cache-dir", dir.path) }

    /** Deletes all but the newest prepared scripts, and the copies of them that a canceled run leaves behind. */
    fun clean(now: Long = System.currentTimeMillis()) {
        val sections = dir.listFiles { f -> f.name.startsWith("challenge-solver") }.orEmpty()
        sections.flatMap { it.listFiles { f -> f.name.startsWith("player,") }.orEmpty().toList() }
            .sortedByDescending { it.lastModified() }.drop(KEEP).forEach { it.delete() }
        // Those of an earlier yt-dlp. A folder that isn't empty stays.
        sections.forEach { it.delete() }
        scripts().filter { now - it.lastModified() > HOUR }.forEach { it.delete() }
    }

    /** Deletes all of it, which yt-dlp makes again. Returns false and leaves it alone while something uses it. */
    @Synchronized fun clear(): Boolean {
        if (users > 0) return false
        files.forEach { it.deleteRecursively() }
        return true
    }

    private companion object {
        /** About 5 MB each. YouTube has a few in use at the same time. */
        const val KEEP = 3
        const val HOUR = 3_600_000L
    }
}
