package app.glaida.download

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class NoLyricsTest {
    @get:Rule val temp = TemporaryFolder()
    private var time = 1_000_000_000_000
    private val day = 24 * 3_600_000L
    private val file by lazy { File(temp.root, "no_lyrics.txt") }
    private fun list() = NoLyrics(file) { time }

    @Test fun `a song is remembered for 30 days, also after a restart`() {
        list().add(listOf("a"))
        time += 10 * day
        list().add(listOf("b"))
        assertEquals(setOf("a", "b"), list().keys())
        time += 20 * day - 1
        assertEquals(setOf("a", "b"), list().keys())
        time += 1
        assertEquals(setOf("b"), list().keys())
    }

    @Test fun `old songs leave the file, and looking one up again starts its 30 days anew`() {
        list().add(listOf("a", "b"))
        time += 29 * day
        list().add(listOf("b"))
        time += 2 * day
        list().add(listOf("c"))
        assertEquals(setOf("b", "c"), list().keys())
        assertEquals(2, file.readLines().size)
    }

    @Test fun `a broken file or a time to come doesn't keep a song from being looked up`() {
        file.writeText("a\n\nb x\nc ${time + day}\nd $time\n")
        assertEquals(setOf("d"), list().keys())
    }

    @Test fun `nothing is saved for nothing`() {
        list().add(emptyList())
        assertEquals(false, file.exists())
        assertEquals(emptySet<String>(), list().keys())
    }
}
