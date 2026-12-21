package app.glaida.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MediaFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun `audio and video count, thumbnails subtitles and partials don't`() {
        val names = listOf("a.mp3", "b.M4A", "c.opus", "d.webm", "e.mkv", "a.jpg", "a.webp", "a.en.vtt", "x.mp3.part", "notes.txt", ".hidden.mp3", "noext")
        assertEquals(listOf("a.mp3", "b.M4A", "c.opus", "d.webm", "e.mkv"), MediaFiles.filterAndSort(names))
    }

    @Test fun `video is told apart from audio`() {
        assertTrue(MediaFiles.isVideo("clip.MP4"))
        assertFalse(MediaFiles.isVideo("song.m4a"))
    }

    @Test fun `natural order puts 2 before 10 and ignores case`() {
        val sorted = listOf("Track 10.mp3", "track 2.mp3", "Track 1.mp3", "album.mp3", "Track 02b.mp3")
            .sortedWith(MediaFiles.naturalOrder)
        assertEquals(listOf("album.mp3", "Track 1.mp3", "track 2.mp3", "Track 02b.mp3", "Track 10.mp3"), sorted)
    }

    @Test fun `natural order is a total order on names that differ only by case or zeros`() {
        val c = MediaFiles.naturalOrder
        assertTrue(c.compare("a.mp3", "A.mp3") != 0)
        assertTrue(c.compare("01.mp3", "1.mp3") != 0)
        assertEquals(0, c.compare("same.mp3", "same.mp3"))
    }

    @Test fun `base name drops only the last extension`() {
        assertEquals("Song.live", MediaFiles.baseName("Song.live.mp3"))
        assertEquals("noext", MediaFiles.baseName("noext"))
    }

    @Test fun `sidecar matches the same base name and prefers jpg then webp then png`() {
        val siblings = listOf("Song.mp3", "Song.png", "Song.webp", "Other.jpg")
        assertEquals("Song.webp", MediaFiles.sidecar("Song.mp3", siblings))
        assertEquals("Song.JPG", MediaFiles.sidecar("Song.mp3", siblings + "Song.JPG"))
    }

    @Test fun `no sidecar when only other files have images`() {
        assertNull(MediaFiles.sidecar("Song.mp3", listOf("Song.mp3", "Song 2.jpg", "Song.en.vtt")))
    }

    @Test fun `list reads a real folder, skipping subfolders`() {
        val dir = tmp.newFolder("music")
        listOf("b 10.mp3", "b 9.flac", "cover.jpg").forEach { dir.resolve(it).writeText("x") }
        dir.resolve("sub.mp3").mkdir()
        assertEquals(listOf("b 9.flac", "b 10.mp3"), MediaFiles.list(dir).map { it.name })
        assertEquals(emptyList<String>(), MediaFiles.list(dir.resolve("missing")).map { it.name })
    }

    // --- playable(): what a player queue item may open ---

    @Test fun playableAcceptsAnExistingMediaFile() {
        val f = java.io.File(tmp.newFolder("Music"), "a.m4a").apply { writeText("x") }
        assertEquals(f.canonicalFile, MediaFiles.playable(f.path))
    }

    @Test fun playableResolvesDotDot() {
        val dir = tmp.newFolder("Music")
        val f = java.io.File(dir, "a.m4a").apply { writeText("x") }
        tmp.newFolder("Other")
        assertEquals(f.canonicalFile, MediaFiles.playable("${tmp.root.path}/Other/../Music/a.m4a"))
    }

    @Test fun playableRejectsOthers() {
        val dir = tmp.newFolder("Music")
        java.io.File(dir, "notes.txt").writeText("x")
        java.io.File(dir, "Album.mp3").mkdirs()
        assertNull(MediaFiles.playable("Music/a.m4a"))                     // relative
        assertNull(MediaFiles.playable("${dir.path}/missing.m4a"))         // missing
        assertNull(MediaFiles.playable("${dir.path}/notes.txt"))           // not media
        assertNull(MediaFiles.playable("${dir.path}/Album.mp3"))           // a folder
        assertNull(MediaFiles.playable("/data/data/app.glaida/files/x.m4a"))
        assertNull(MediaFiles.playable("/storage/../data/data/app.glaida/files/x.m4a"))
    }

    @Test fun playableFollowsLinksToTheirTarget() {
        val target = java.io.File(tmp.newFolder("real"), "secret.txt").apply { writeText("x") }
        val link = java.io.File(tmp.root, "song.m4a").toPath()
        java.nio.file.Files.createSymbolicLink(link, target.toPath())
        assertNull(MediaFiles.playable(link.toString()))                   // a .m4a name pointing at a non-media file
    }
}
