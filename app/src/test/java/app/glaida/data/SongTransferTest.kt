package app.glaida.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SongTransferTest {
    @get:Rule val tmp = TemporaryFolder()
    private val to get() = File(tmp.root, "to").apply { mkdirs() }

    private fun file(path: String, text: String = path) = File(tmp.root, path).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun left() = tmp.root.walk().filter { it.isFile }.map { it.relativeTo(tmp.root).path }.sorted().toList()

    private fun run(
        vararg songs: File, copy: Boolean = false,
        rename: (File, File) -> Boolean = { a, b -> a.renameTo(b) }, delete: (File) -> Boolean = { it.delete() },
    ) = SongTransfer.plan(songs.toList(), to, copy).map { SongTransfer.run(it, rename, delete) }

    @Test fun `a song moves with its cover and subtitles, and nothing else`() {
        val song = file("a/One.mp3")
        file("a/One.jpg"); file("a/One.en.srt"); file("a/Two.mp3"); file("a/Two.jpg"); file("a/One.txt")
        val r = run(song).single()
        assertEquals(listOf("a/One.txt", "a/Two.jpg", "a/Two.mp3", "to/One.en.srt", "to/One.jpg", "to/One.mp3"), left())
        assertEquals(1 to 0, r.done to r.failed)
        assertTrue(FolderMove.Move(song.path, File(to, "One.mp3").path, false) in r.moved)
    }

    @Test fun `a copy leaves the originals`() {
        val song = file("a/One.mp3").apply { setLastModified(1_600_000_000_000) }
        file("a/One.jpg")
        val r = run(song, copy = true).single()
        assertEquals(listOf("a/One.jpg", "a/One.mp3", "to/One.jpg", "to/One.mp3"), left())
        assertEquals(emptyList<FolderMove.Move>(), r.moved)
        assertEquals("a/One.mp3", File(to, "One.mp3").readText())
        assertEquals(1_600_000_000_000, File(to, "One.mp3").lastModified())
    }

    @Test fun `a taken name gets a number, also for what goes along`() {
        file("to/one.mp3", "old"); file("to/One (2).jpg", "old")
        val song = file("a/One.mp3"); file("a/One.jpg"); file("a/One.en.srt")
        run(song)
        assertEquals(listOf("to/One (2).jpg", "to/One (3).en.srt", "to/One (3).jpg", "to/One (3).mp3", "to/one.mp3"), left())
        assertEquals("old", File(to, "one.mp3").readText())
    }

    @Test fun `two songs with the same name from two folders both arrive`() {
        run(file("a/One.mp3"), file("b/One.mp3"))
        assertEquals(listOf("to/One (2).mp3", "to/One.mp3"), left())
    }

    @Test fun `a cover that another file still uses is copied`() {
        val song = file("a/One.mp3"); file("a/One.mp4"); file("a/One.jpg")
        run(song)
        assertEquals(listOf("a/One.jpg", "a/One.mp4", "to/One.jpg", "to/One.mp3"), left())
    }

    @Test fun `a song and its video share what goes along`() {
        val groups = SongTransfer.plan(listOf(file("a/One.mp3"), file("a/One.mp4"), file("a/One.jpg").resolveSibling("One.en.mp3").apply { writeText("x") }, ), to, false)
        assertEquals(listOf(2, 1), groups.map { it.media.size })
        assertEquals(listOf(1, 0), groups.map { it.extras.size })
    }

    @Test fun `songs that are in the folder already are left out`() = assertEquals(0, run(file("to/One.mp3")).size)

    @Test fun `a file that's gone fails and its cover stays`() {
        file("a/One.jpg")
        val r = run(File(tmp.root, "a/One.mp3")).single()
        assertEquals(0 to 1, r.done to r.failed)
        assertEquals(listOf("a/One.jpg"), left())
    }

    @Test fun `without a rename it copies, and an original that can't be deleted is counted`() {
        val song = file("a/One.mp3")
        val r = run(song, rename = { _, _ -> false }, delete = { false }).single()
        assertEquals(1 to 1, r.done to r.leftover)
        assertEquals(listOf("a/One.mp3", "to/One.mp3"), left())
        run(file("a/Two.mp3"), rename = { _, _ -> false })
        assertEquals(listOf("a/One.mp3", "to/One.mp3", "to/Two.mp3"), left())
    }

    @Test fun `a failed copy keeps the original and leaves nothing behind`() {
        val song = file("a/One.mp3")
        val group = SongTransfer.plan(listOf(song), to, false).single()
        // Something took the name in the meantime.
        file("to/One.mp3", "new")
        assertEquals(1, SongTransfer.run(group).failed)
        assertEquals(listOf("a/One.mp3", "to/One.mp3"), left())
        assertEquals("new", File(to, "One.mp3").readText())
    }

    @Test fun `only what can't be renamed needs room`() {
        val song = file("a/One.mp3", "12345"); file("a/One.jpg", "123")
        assertEquals(0L, SongTransfer.bytesToCopy(SongTransfer.plan(listOf(song), to, copy = false)))
        assertEquals(8L, SongTransfer.bytesToCopy(SongTransfer.plan(listOf(song), to, copy = true)))
    }

    @Test fun `a cover isn't taken from a song that couldn't be moved`() {
        val song = file("a/One.mp3"); val video = file("a/One.mp4"); file("a/One.jpg")
        val group = SongTransfer.plan(listOf(song, video), to, copy = false).single()
        file("to/One.mp4", "new")
        val r = SongTransfer.run(group)
        assertEquals(1 to 1, r.done to r.failed)
        assertEquals(listOf("a/One.jpg", "a/One.mp4", "to/One.jpg", "to/One.mp3", "to/One.mp4"), left())
    }
}
