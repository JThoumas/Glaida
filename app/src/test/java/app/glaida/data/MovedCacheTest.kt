package app.glaida.data

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class MovedCacheTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun `a moved file keeps its cover and waveform`() {
        val ctx = RuntimeEnvironment.getApplication()
        val from = File(tmp.root, "One.mp3").apply { writeText("song") }
        fun cached(dir: String, name: String) = File(ctx.cacheDir, "$dir/$name").apply { parentFile!!.mkdirs() }
        val old = MediaInfo.key(from)
        cached("artwork", "$old.jpg").writeText("small")
        cached("artwork", "$old-full.jpg").writeText("big")
        cached("waveform", old).writeText("wave")

        val to = File(tmp.root, "One (2).mp3")
        from.renameTo(to)
        MediaInfo.moved(ctx, from, to)

        val new = MediaInfo.key(to)
        assertEquals("small", cached("artwork", "$new.jpg").readText())
        assertEquals("big", cached("artwork", "$new-full.jpg").readText())
        assertEquals("wave", cached("waveform", new).readText())
        // The queue still points at it.
        assertEquals("small", cached("artwork", "$old.jpg").readText())
    }
}
