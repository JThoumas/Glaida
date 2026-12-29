package app.glaida.data

import app.glaida.data.SongTags.Tags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SongCopiesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val file = File("/m/Paper Boats.m4a")
    private val tags = Tags("Paper Boats", "The Lamps", 200_000)
    private fun isCopy(path: String, other: Tags, own: Tags = tags) =
        SongCopies.isCopy(file, own, File(path), other).also { assertEquals("the other way around", it, SongCopies.isCopy(File(path), other, file, own)) }

    @Test fun `the same song in another folder, format or under another name is a copy`() {
        assertTrue(isCopy("/p/Paper Boats.m4a", tags))
        assertTrue(isCopy("/m/Paper Boats.mp3", tags.copy(lengthMs = 201_900)))
        assertTrue(isCopy("/p/x.opus", Tags("The Lamps - Paper Boats (Official Video) [4K]", "TheLampsVEVO", 199_000)))
    }

    @Test fun `the file itself isn't one`() {
        assertFalse(isCopy("/m/Paper Boats.m4a", tags))
        assertFalse(isCopy("/M/paper boats.m4a", tags))
    }

    @Test fun `another length, version, title or artist isn't one`() {
        assertFalse(isCopy("/p/Paper Boats.m4a", tags.copy(lengthMs = 202_100)))
        assertFalse(isCopy("/p/Paper Boats.m4a", tags.copy(lengthMs = 0)))
        for (version in listOf("Live", "Remix", "Acoustic", "Sped Up")) assertFalse(version, isCopy("/p/Paper Boats.m4a", tags.copy(title = "Paper Boats ($version)")))
        assertFalse(isCopy("/p/Paper Boats.m4a", tags.copy(title = "Paper Planes")))
        assertFalse(isCopy("/p/Paper Boats.m4a", tags.copy(artist = "Someone")))
    }

    @Test fun `both can be live`() {
        val live = tags.copy(title = "Paper Boats (Live)")
        assertTrue(isCopy("/p/x.m4a", tags.copy(title = "Paper Boats - Live"), live))
    }

    @Test fun `a video isn't a copy of its song`() = assertFalse(isCopy("/p/Paper Boats.mp4", tags))

    @Test fun `without an artist only the same file name counts`() {
        val unknown = tags.copy(artist = null)
        assertTrue(isCopy("/p/paper boats.mp3", unknown))
        assertTrue(isCopy("/p/Paper Boats.mp3", unknown, unknown))
        assertFalse(isCopy("/p/Other.mp3", unknown))
        assertFalse(isCopy("/p/Paper Boats.mp3", unknown.copy(lengthMs = 210_000)))
    }

    @Test fun `it looks in folders for sites and playlists, and nowhere deeper or hidden`() {
        listOf("m/youtube/Mix/deep", "m/.hidden", "m/Android/data", "p").forEach { File(tmp.root, it).mkdirs() }
        File(tmp.root, "m/song.mp3").writeText("x")
        fun dirs(vararg roots: String) = SongCopies.dirs(roots.map { File(tmp.root, it) }).map { it.relativeTo(tmp.root).path }.sorted()
        assertEquals(listOf("m", "m/youtube", "m/youtube/Mix", "p"), dirs("m", "p"))
        // A saved folder inside another one is read once.
        assertEquals(listOf("m", "m/youtube", "m/youtube/Mix", "m/youtube/Mix/deep"), dirs("m", "m/youtube"))
        assertEquals(listOf("gone"), dirs("gone"))
    }
}
