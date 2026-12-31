package app.glaida.update

import android.app.Application
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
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
    private val cache by lazy { EngineCache(cacheDir) }

    private fun file(path: String, minutesAgo: Int) = File(cacheDir, path).apply { parentFile!!.mkdirs(); writeText("x"); setLastModified(now - minutesAgo * 60_000L) }
    private fun player(section: String, id: String, minutesAgo: Int) = file("yt-dlp/$section/player,3Ahttps,3A,2F,2F$id.json", minutesAgo)

    @Test fun `yt-dlp gets the cache`() =
        assertEquals(File(cacheDir, "yt-dlp").path, YoutubeDLRequest("u").also(cache::addTo).getOption("--cache-dir"))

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

    @Test fun `nothing to clean is fine`() = EngineCache(File(tmp.root, "none")).clean(now)

    @Test fun `nothing is cleared while yt-dlp runs`() {
        val files = listOf(file("yt-dlp/challenge-solver/player,1.json", 0), file("tmpe54o0q7c.js", 0))
        cache.use {
            cache.use { assertFalse(cache.clear()) }
            assertFalse("the first run goes on", cache.clear())
        }
        assertTrue(files.all { it.exists() })
        assertThrows(IllegalStateException::class.java) { cache.use { error("the run failed") } }
        assertTrue(cache.clear())
        assertTrue(files.none { it.exists() })
    }

    @Test fun `clearing takes the scripts a canceled run left behind too, and leaves the other caches alone`() {
        val gone = listOf(file("yt-dlp/challenge-solver/player,1.json", 0), file("tmpe54o0q7c.js", 0))
        val others = listOf(file("artwork/a.jpg", 0), file("artwork/tmpa.js", 0), file("tmp40ya6mbv.cookies", 0))
        assertTrue(cache.clear())
        assertTrue(gone.none { it.exists() })
        assertTrue(others.all { it.exists() })
    }
}
