package app.glaida.update

import android.util.Log
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

/**
 * Has yt-dlp keep what it prepares from YouTube's player script, which takes several seconds and is the same for every
 * video until YouTube changes the script. yt-dlp has that turned off, because the files are large and it never deletes old
 * ones. So a plugin turns it on, and [clean] deletes them.
 */
internal class EngineCache(private val cacheDir: File, private val plugins: File) {
    private val dir = File(cacheDir, "yt-dlp")

    /** yt-dlp stops with an error if the folder it should read plugins from is missing. */
    private val hasPlugin by lazy {
        runCatching {
            val f = File(plugins, "glaida/yt_dlp_plugins/extractor/glaida_cache.py")
            if (!f.exists() || f.readText() != PLUGIN) { f.parentFile!!.mkdirs(); f.writeText(PLUGIN) }
        }.onFailure { Log.w("EngineCache", "No plugin", it) }.isSuccess
    }

    fun addTo(r: YoutubeDLRequest) {
        r.addOption("--cache-dir", dir.path)
        if (hasPlugin) r.addOption("--plugin-dirs", plugins.path)
    }

    /** Deletes all but the newest prepared scripts, and the copies of them that a canceled run leaves behind. */
    fun clean(now: Long = System.currentTimeMillis()) {
        val sections = dir.listFiles { f -> f.name.startsWith("challenge-solver") }.orEmpty()
        sections.flatMap { it.listFiles { f -> f.name.startsWith("player,") }.orEmpty().toList() }
            .sortedByDescending { it.lastModified() }.drop(KEEP).forEach { it.delete() }
        // Those of an earlier yt-dlp. A folder that isn't empty stays.
        sections.forEach { it.delete() }
        cacheDir.listFiles { f -> f.name.startsWith("tmp") && f.name.endsWith(".js") && now - f.lastModified() > HOUR }?.forEach { it.delete() }
    }

    private companion object {
        /** About 5 MB each. YouTube has a few in use at the same time. */
        const val KEEP = 3
        const val HOUR = 3_600_000L

        /** A new yt-dlp may prepare scripts in another way, so each version has its own. If yt-dlp changes too much for this, it runs without. */
        val PLUGIN = """
            try:
                from yt_dlp.extractor.youtube.jsc._builtin.ejs import EJSBaseJCP
                from yt_dlp.version import __version__
                EJSBaseJCP._CACHE_SECTION += '-' + __version__
                EJSBaseJCP._ENABLE_PREPROCESSED_PLAYER_CACHE = True
            except Exception:
                pass
        """.trimIndent() + "\n"
    }
}
