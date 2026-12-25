package app.glaida.update

import android.app.Application
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class EngineCacheTest {
    @get:Rule val tmp = TemporaryFolder()
    private val now = 1_800_000_000_000L
    private val cacheDir by lazy { tmp.newFolder("cache") }
    private val plugins by lazy { File(tmp.root, "plugins") }
    private val cache by lazy { EngineCache(cacheDir, plugins) }

    private fun file(path: String, minutesAgo: Int) = File(cacheDir, path).apply { parentFile!!.mkdirs(); writeText("x"); setLastModified(now - minutesAgo * 60_000L) }
    private fun player(section: String, id: String, minutesAgo: Int) = file("yt-dlp/$section/player,3Ahttps,3A,2F,2F$id.json", minutesAgo)

    @Test fun `yt-dlp gets the cache and the plugin`() {
        val r = YoutubeDLRequest("u").also(cache::addTo)
        assertEquals(File(cacheDir, "yt-dlp").path, r.getOption("--cache-dir"))
        assertEquals(plugins.path, r.getOption("--plugin-dirs"))
        assertTrue(File(plugins, "glaida/yt_dlp_plugins/extractor/glaida_cache.py").readText().contains("_ENABLE_PREPROCESSED_PLAYER_CACHE = True"))
    }

    @Test fun `a plugin of an earlier version is replaced`() {
        val f = File(plugins, "glaida/yt_dlp_plugins/extractor/glaida_cache.py").apply { parentFile!!.mkdirs(); writeText("old") }
        cache.addTo(YoutubeDLRequest("u"))
        assertFalse("old" == f.readText())
    }

    @Test fun `without the plugin yt-dlp still runs`() {
        plugins.writeText("a file in its place")
        assertFalse(YoutubeDLRequest("u").also(cache::addTo).hasOption("--plugin-dirs"))
    }

    @Test fun `only the newest scripts stay, whichever yt-dlp made them`() {
        val old = listOf(player("challenge-solver-1", "a", 50), player("challenge-solver-2", "b", 40))
        val new = listOf(player("challenge-solver-1", "c", 30), player("challenge-solver-2", "d", 20), player("challenge-solver-2", "e", 10))
        val other = file("yt-dlp/youtube-nsig/x.json", 90)
        cache.clean(now)
        assertTrue(old.none { it.exists() })
        assertTrue((new + other).all { it.exists() })
    }

    @Test fun `the folder of an earlier yt-dlp goes once it's empty`() {
        val old = player("challenge-solver-1", "a", 50)
        repeat(3) { player("challenge-solver-2", "$it", it) }
        cache.clean(now)
        assertFalse(old.parentFile!!.exists())
    }

    @Test fun `scripts a canceled run left behind go, but not one that may be in use`() {
        val left = file("tmpe54o0q7c.js", 61)
        val used = file("tmpunpg1bgv.js", 5)
        val others = listOf(file("tmp40ya6mbv.cookies", 90), file("other.js", 90), file("artwork/tmpa.js", 90))
        cache.clean(now)
        assertFalse(left.exists())
        assertTrue((others + used).all { it.exists() })
    }

    @Test fun `nothing to clean is fine`() = EngineCache(File(tmp.root, "none"), plugins).clean(now)
}
