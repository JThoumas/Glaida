package app.glaida.data

import app.glaida.data.SongEdit.Result
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class SongEditTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun file(name: String, text: String = "old") = File(tmp.root, name).apply { writeText(text) }
    private fun left() = tmp.root.list()!!.sorted()

    @Test fun `the song is replaced, and keeps its place by date`() {
        val song = file("One.mp3").apply { setLastModified(1_600_000_000_000) }
        val result = SongEdit.run(song) { copy ->
            assertEquals("mp3", copy.extension)
            assertEquals(false, MediaFiles.isMedia(copy.name))
            assertEquals("old", song.readText())
            copy.writeText("new")
        }
        assertEquals(Result.Done, result)
        assertEquals("new", song.readText())
        // Another date even though the size is the same, so nothing cached about the old file is used.
        assertEquals(1_600_000_002_000, song.lastModified())
        assertEquals(listOf("One.mp3"), left())
    }

    @Test fun `the song stays when something goes wrong`() {
        val song = file("One.mp3")
        val at = song.lastModified()
        assertEquals(Result.Failed, SongEdit.run(song) { it.writeText("half"); throw IOException("broken") })
        assertEquals(Result.Failed, SongEdit.run(song, rename = { _, _ -> false }) { it.writeText("new") })
        assertEquals(Result.NoSpace, SongEdit.run(song, space = { 5 }) { it.writeText("new") })
        assertEquals("old" to at, song.readText() to song.lastModified())
        assertEquals(listOf("One.mp3"), left())
        assertEquals(Result.Failed, SongEdit.run(File(tmp.root, "Gone.mp3")) {})
    }

    @Test fun `a song that changes meanwhile isn't overwritten`() {
        val song = file("One.mp3")
        assertEquals(Result.Failed, SongEdit.run(song) { song.writeText("from another app") })
        assertEquals("from another app", song.readText())
        assertEquals(listOf("One.mp3"), left())
    }

    @Test fun `copies left over are deleted, and nothing else`() {
        file("One.mp3"); file(".glaida-edit-12.mp3"); file(".glaida-12.part"); file(".other")
        SongEdit.clean(tmp.root)
        assertEquals(listOf(".glaida-12.part", ".other", "One.mp3"), left())
    }

    @Test fun `the picture file goes only when nothing else uses it`() {
        val one = file("One.mp3"); file("One.jpg"); file("Two.mp3")
        val both = file("Both.mp3"); val video = file("Both.mp4"); file("Both.jpg")
        assertEquals(listOf("One.jpg"), SongEdit.deletePictures(listOf(one)).map { it.name })
        assertEquals(emptyList<File>(), SongEdit.deletePictures(listOf(one)))
        assertEquals(emptyList<File>(), SongEdit.deletePictures(listOf(both)))
        assertEquals(listOf("Both.jpg", "Both.mp3", "Both.mp4", "One.mp3", "Two.mp3"), left())
        // Once for both of them.
        assertEquals(listOf("Both.jpg"), SongEdit.deletePictures(listOf(both, video)).map { it.name })
    }

    @Test fun `songs with the same name in the same folder share a picture file`() {
        val (a, b, c) = listOf("a/One.mp3", "a/Two.mp3", "a/One.mp4").map(::File)
        val d = File("b/One.mp3")
        assertEquals(listOf(listOf(a, c), listOf(b), listOf(d)), SongEdit.sharing(listOf(a, b, c, d)))
    }

    @Test fun `it says how it went`() {
        val (ok, bad, full) = listOf(Result.Done, Result.Failed, Result.NoSpace)
        assertEquals("Tags saved", editText(listOf(ok)))
        assertEquals("Lyrics saved", editText(listOf(ok), "Lyrics saved"))
        assertEquals("Couldn't change 1 song", editText(listOf(bad), "Lyrics saved"))
        assertEquals("Changed 2 songs", editText(listOf(ok, ok)))
        assertEquals("Lyrics saved", lyricsSavedText(0))
        assertEquals("Lyrics saved, also for 1 copy", lyricsSavedText(1))
        assertEquals("Lyrics saved, also for 2 copies", lyricsSavedText(2))
        assertEquals("Changed 1 of 2 songs", editText(listOf(ok, bad)))
        assertEquals("Couldn't change 1 song", editText(listOf(bad)))
        assertEquals("Changed 1 of 2 songs. There isn't enough free storage.", editText(listOf(ok, full)))
    }
}
