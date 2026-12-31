package app.glaida.data

import android.app.Application
import app.glaida.data.CopySongs.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class CopySongsTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun file(path: String, text: String = path) = File(tmp.root, path).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun all() = tmp.root.walk().filter { it != tmp.root }.map { it.relativeTo(tmp.root).path }.sorted().toList()
    private fun copy(song: File, to: String, goOn: () -> Boolean = { true }) =
        CopySongs.copy(song, File(tmp.root, to), song.parentFile!!.list()!!.toList(), goOn)

    @Test fun `a copy comes with its cover and subtitles, and nothing else`() {
        val song = file("a/One.mp3")
        listOf("a/One.jpg", "a/One.en.srt", "a/One.lrc", "a/One.txt", "a/One.mp4", "a/One more.jpg", "a/Two.mp3").forEach(::file)
        val before = all()
        assertEquals(Outcome.Copied, copy(song, "b/One.mp3"))
        assertEquals(before + listOf("b", "b/One.en.srt", "b/One.jpg", "b/One.lrc", "b/One.mp3"), all())
        // Each file has its own first path as its text.
        for (name in listOf("One.en.srt", "One.jpg", "One.lrc", "One.mp3")) assertEquals("a/$name", File(tmp.root, "b/$name").readText())
    }

    @Test fun `a file that's there is never overwritten`() {
        val song = file("a/One.mp3"); file("a/One.jpg"); file("b/One.mp3", "old")
        assertEquals(Outcome.There, copy(song, "b/One.mp3"))
        assertEquals("old", File(tmp.root, "b/One.mp3").readText())
        assertEquals(listOf("a", "a/One.jpg", "a/One.mp3", "b", "b/One.mp3"), all())
    }

    @Test fun `a cover that's there stays, and the song still arrives`() {
        val song = file("a/One.mp3"); file("a/One.jpg"); file("b/One.jpg", "old")
        assertEquals(Outcome.Copied, copy(song, "b/One.mp3"))
        assertEquals("old", File(tmp.root, "b/One.jpg").readText())
        assertEquals("a/One.mp3", File(tmp.root, "b/One.mp3").readText())
    }

    @Test fun `a failed copy leaves nothing behind`() {
        val song = file("a/One.mp3"); file("a/One.jpg"); song.delete()
        assertEquals(Outcome.Failed, copy(song, "b/site/Mix/One.mp3"))
        assertEquals(listOf("a", "a/One.jpg"), all())
    }

    @Test fun `a folder that can't be made is a failure`() {
        val song = file("a/One.mp3"); file("b", "a file")
        assertEquals(Outcome.Failed, copy(song, "b/One.mp3"))
        assertEquals(listOf("a", "a/One.mp3", "b"), all())
    }

    @Test fun `it can be canceled at any point without leaving anything behind`() {
        val song = file("a/One.mp3"); file("a/One.jpg"); file("a/One.lrc"); file("b/Other.mp3")
        val before = all()
        var asked = 0
        copy(song, "c/One.mp3") { asked++; true }
        File(tmp.root, "c").deleteRecursively()
        for (stop in 0 until asked) {
            var n = 0
            assertEquals("stopped at $stop", Outcome.Failed, copy(song, "b/Mix/One.mp3") { n++ < stop })
            assertEquals("stopped at $stop", before, all())
        }
    }

    private fun place(song: String, without: Int?) = CopySongs.place(File(song), File("/m"), File("/p"), without).path

    @Test fun `a copy keeps its subfolders, except the playlist's if the folder doesn't want one`() {
        assertEquals("/p/One.mp3", place("/m/One.mp3", null))
        assertEquals("/p/Mix/One.mp3", place("/m/Mix/One.mp3", null))
        assertEquals("/p/One.mp3", place("/m/Mix/One.mp3", 0))
        assertEquals("/p/youtube/One.mp3", place("/m/youtube/Mix/One.mp3", 1))
        assertEquals("/p/Artist/One.mp3", place("/m/Mix/Artist/One.mp3", 0))
    }

    @Test fun `the file itself is never left out, nor is one from elsewhere`() {
        assertEquals("/p/One.mp3", place("/m/One.mp3", 0))
        assertEquals("/p/One.mp3", place("/music/Mix/One.mp3", null))
    }

    @Test fun `says which folders couldn't get everything`() {
        assertNull(notCopiedText(3, emptyMap()))
        assertEquals("couldn't copy to Podcasts", notCopiedText(1, mapOf("Podcasts" to 1))?.english())
        assertEquals("couldn't copy 2 of 3 to Podcasts · couldn't copy to Car", notCopiedText(3, linkedMapOf("Podcasts" to 2, "Car" to 3))?.english())
    }
}
