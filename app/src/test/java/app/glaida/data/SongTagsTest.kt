package app.glaida.data

import app.glaida.data.SongTags.Tags
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Collections

class SongTagsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val cache by lazy { File(tmp.root, "tags/folder.json") }
    private val read: MutableList<String> = Collections.synchronizedList(mutableListOf())

    private fun song(name: String, text: String = "x") = File(tmp.root, name).apply { writeText(text) }

    /** The titles, and which files had to be read for them. */
    private suspend fun load(vararg files: File): Pair<List<String>, Set<String>> {
        read.clear()
        val tags = SongTags.load(cache, files.toList()) { f -> read += f.name; if (f.name == "broken.mp3") null else Tags(f.readText(), null, 1) }
        return files.mapNotNull { tags[it]?.title } to read.toSet()
    }

    @Test fun `each file is read once`() = runTest {
        val a = song("a.mp3", "A"); val b = song("b.mp3", "B")
        assertEquals(listOf("A", "B") to setOf("a.mp3", "b.mp3"), load(a, b))
        assertEquals(listOf("A", "B") to emptySet<String>(), load(a, b))
    }

    @Test fun `only a new or changed one is read again`() = runTest {
        val a = song("a.mp3", "A"); val b = song("b.mp3", "B")
        load(a, b)
        b.writeText("Better"); val c = song("c.mp3", "C")
        assertEquals(listOf("A", "Better", "C") to setOf("b.mp3", "c.mp3"), load(a, b, c))
        a.setLastModified(1_000_000)
        assertEquals(setOf("a.mp3"), load(a, b, c).second)
    }

    @Test fun `one that's gone is forgotten`() = runTest {
        val a = song("a.mp3", "A"); val b = song("b.mp3", "B")
        load(a, b); load(a)
        assertTrue("b.mp3" !in cache.readText())
    }

    @Test fun `one that can't be read is left out and tried again`() = runTest {
        val a = song("a.mp3", "A"); val x = song("broken.mp3")
        assertEquals(listOf("A") to setOf("a.mp3", "broken.mp3"), load(a, x))
        assertEquals(listOf("A") to setOf("broken.mp3"), load(a, x))
    }

    @Test fun `a broken cache is read as none, and nothing else is left in its folder`() = runTest {
        cache.parentFile!!.mkdirs(); cache.writeText("{oops")
        assertEquals(listOf("A") to setOf("a.mp3"), load(song("a.mp3", "A")))
        assertEquals(listOf("folder.json"), cache.parentFile!!.list()!!.toList())
    }
}
