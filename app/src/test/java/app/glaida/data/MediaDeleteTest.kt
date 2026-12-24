package app.glaida.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MediaDeleteTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun file(path: String, size: Int = 1) =
        File(tmp.root, path).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(size)) }

    private fun left() = tmp.root.walk().filter { it.isFile }.map { it.relativeTo(tmp.root).path }.sorted().toList()

    @Test fun `covers and subtitles go with their song`() = assertEquals(
        listOf("Song.jpg", "Song.srt", "Song.en.vtt", "Song.pt-BR.srt", "Song.en-orig.vtt", "Song.WEBP"),
        MediaDelete.extras(
            listOf("Song.mp3"),
            listOf("Song.jpg", "Song.srt", "Song.en.vtt", "Song.pt-BR.srt", "Song.en-orig.vtt", "Song.WEBP"),
        ),
    )

    @Test fun `other files stay`() = assertEquals(
        emptyList<String>(),
        MediaDelete.extras(
            listOf("Song.mp3"),
            listOf("cover.jpg", "Song 2.jpg", "Song.txt", "Song.pdf", "Song", "My Song.srt", "Song.live.jpg", "Song.part1.srt", ".nomedia"),
        ),
    )

    @Test fun `a cover that another file uses stays`() = assertEquals(
        emptyList<String>(), MediaDelete.extras(listOf("Song.mp3"), listOf("Song.mp4", "Song.jpg", "Song.en.srt")),
    )

    @Test fun `a subtitle of a file with a similar name stays`() = assertEquals(
        listOf("Song.srt"), MediaDelete.extras(listOf("Song.mp3"), listOf("Song.en.mp3", "Song.en.srt", "Song.srt")),
    )

    @Test fun `deletes only what was chosen`() {
        val song = file("a/One.mp3")
        file("a/One.jpg"); file("a/Two.mp3"); file("a/Two.jpg"); file("a/notes.txt"); file("b/One.jpg"); file("a/sub/One.jpg")
        val result = MediaDelete.run(listOf(song))
        assertEquals(listOf(song.path, File(tmp.root, "a/One.jpg").path), result.deleted)
        assertEquals(0, result.failed)
        assertEquals(listOf("a/Two.jpg", "a/Two.mp3", "a/notes.txt", "a/sub/One.jpg", "b/One.jpg"), left())
    }

    @Test fun `deleting a folder's media keeps other files and folders`() {
        file("One.mp3"); file("One.jpg"); file("Two.mp4"); file("photo.jpg"); file("notes.txt"); file("sub/Three.mp3")
        MediaDelete.run(MediaFiles.list(tmp.root))
        assertEquals(listOf("notes.txt", "photo.jpg", "sub/Three.mp3"), left())
    }

    @Test fun `the size counts what a delete removes`() {
        file("One.mp3", 100); file("One.jpg", 10); file("Two.mp4", 1000); file("photo.jpg", 5); file("sub/Three.mp3", 7)
        assertEquals(MediaDelete.Size(media = 2, extras = 1, bytes = 1110), MediaDelete.size(tmp.root))
    }

    @Test fun `a folder that's gone is empty`() =
        assertEquals(MediaDelete.Size(0, 0, 0), MediaDelete.size(File(tmp.root, "missing")))

    @Test fun `a song that's already gone counts as deleted`() {
        val missing = File(tmp.root, "One.mp3")
        val cover = file("One.jpg")
        assertEquals(MediaDelete.Result(listOf(missing.path, cover.path), 0), MediaDelete.run(listOf(missing)))
    }

    @Test fun `a folder is never deleted`() {
        val dir = File(tmp.root, "Album.mp3").apply { mkdirs() }
        assertEquals(MediaDelete.Result(emptyList(), 1), MediaDelete.run(listOf(dir)))
        assertTrue(dir.isDirectory)
        assertFalse(File(tmp.root, "Album.jpg").exists())
    }
}
