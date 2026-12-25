package app.glaida.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class EngineFileTest {
    @get:Rule val tmp = TemporaryFolder()

    private val current by lazy { tmp.newFile("yt-dlp").apply { writeText("old") } }
    private val waiting by lazy { File(tmp.root, "yt-dlp.new") }
    private val engine by lazy { EngineFile(current, waiting) }

    private fun downloaded(text: String = "new") = tmp.newFile().apply { writeText(text) }

    @Test fun `an update is used at once when nothing runs`() {
        engine.replaceWith(downloaded())
        assertEquals("new", current.readText())
        assertFalse(waiting.exists())
    }

    @Test fun `an update waits for a run that already reads the file`() {
        engine.use {
            engine.replaceWith(downloaded())
            assertEquals("old", current.readText())
        }
        assertEquals("new", current.readText())
    }

    @Test fun `it waits for the last of several runs`() {
        engine.use {
            engine.use { engine.replaceWith(downloaded()) }
            assertEquals("old", current.readText())
        }
        assertEquals("new", current.readText())
    }

    @Test fun `a run that fails lets the update through too`() {
        assertThrows(IOException::class.java) {
            engine.use { engine.replaceWith(downloaded()); throw IOException() }
        }
        assertEquals("new", current.readText())
    }

    @Test fun `the newest of two waiting updates wins`() {
        engine.use { engine.replaceWith(downloaded("newer")); engine.replaceWith(downloaded("newest")) }
        assertEquals("newest", current.readText())
    }

    @Test fun `an update left waiting when the app was closed is used by the next run`() {
        waiting.writeText("new")
        engine.use { assertEquals("new", current.readText()) }
    }

    @Test(timeout = 20_000) fun `runs don't wait for each other`() {
        val together = CyclicBarrier(2)
        var met = 0
        val other = thread { engine.use { together.await(10, TimeUnit.SECONDS) } }
        engine.use { together.await(10, TimeUnit.SECONDS); met++ }
        other.join()
        assertEquals(1, met)
    }

    @Test fun `a download that's gone is reported and leaves the old version`() {
        assertThrows(IOException::class.java) { engine.replaceWith(File(tmp.root, "missing")) }
        assertEquals("old", current.readText())
        assertTrue(current.exists())
    }

    @Test fun `it tells whether an update is waiting`() {
        engine.use {
            assertFalse(engine.isUpdateWaiting)
            engine.replaceWith(downloaded())
            assertTrue(engine.isUpdateWaiting)
        }
        assertFalse(engine.isUpdateWaiting)
    }
}
