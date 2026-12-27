package app.glaida.download

import app.glaida.download.ExistingSongs.SavedFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ExistingSongsTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun song(id: String, title: String, sec: Long, index: Int = 1) = PlaylistEntry(index, title, sec, "youtube $id")

    private fun file(name: String, sec: Long, title: String? = null, artist: String? = null) =
        SavedFile(File("/Music/Car/$name"), title, artist, sec * 1000)

    private fun match(song: PlaylistEntry, vararg files: SavedFile): String {
        val m = ExistingSongs.match(listOf(song), files.toList())
        return if (m.sure.isNotEmpty()) "sure" else if (m.near.isNotEmpty()) "near" else "none"
    }

    private fun match(title: String, sec: Long, file: SavedFile) = match(song("jNQXAC9IVRw", title, sec), file)

    @Test fun `the video id in the file name is enough`() {
        assertEquals("sure", match("Me at the zoo", 19, file("Something else [jNQXAC9IVRw].mp3", 300)))
        // As --restrict-filenames writes it.
        assertEquals("sure", match("Me at the zoo", 19, file("Something_else_jNQXAC9IVRw.mp3", 0)))
    }

    @Test fun `the files of songs are found by id, name and tags, and also when they are only similar`() {
        val songs = listOf(song("aaaaaaaaaaa", "Red Car", 200, 1), song("b", "Blue Boat", 180, 2), song("c", "Green Plane", 220, 3), song("d", "Gone", 100, 4))
        val files = listOf(file("Green Plane (Remix).m4a", 221), file("track 2.m4a", 180, "Blue Boat"), file("Other [aaaaaaaaaaa].m4a", 9), file("Unknown.m4a", 5))
        assertEquals(
            mapOf("youtube aaaaaaaaaaa" to files[2].file, "youtube b" to files[1].file, "youtube c" to files[0].file),
            ExistingSongs.filesOf(songs, files),
        )
    }

    @Test fun `the short id of another site has to be in brackets`() {
        val e = PlaylistEntry(1, "Night Drive", 200, "bandcamp 1999")
        assertEquals("none", match(e, file("Party like it's 1999.mp3", 400)))
        assertEquals("sure", match(e, file("Renamed [1999].mp3", 400)))
    }

    @Test fun `the same name and length is sure, up to 3 seconds apart`() {
        assertEquals("sure", match("Artist - Song", 200, file("Artist - Song.m4a", 203)))
        assertEquals("near", match("Artist - Song", 200, file("Artist - Song.m4a", 204)))
    }

    @Test fun `the same name with a very different length is another version`() {
        assertEquals("none", match("Artist - Song", 200, file("Artist - Song.mp3", 420)))
    }

    @Test fun `the same name is asked about when a length isn't known`() {
        assertEquals("near", match("Artist - Song", 0, file("Artist - Song.mp3", 200)))
        assertEquals("near", match("Artist - Song", 200, file("Artist - Song.mp3", 0)))
    }

    @Test fun `words that only describe the upload don't count`() {
        assertEquals("sure", match("Artist - Song (Official Video)", 200, file("Artist - Song.mp3", 200)))
        assertEquals("sure", match("Artist - Song [Official Music Video] [4K]", 200, file("Artist - Song (Lyrics).mp3", 200)))
        assertEquals("sure", match("Artist - Song 【MV】", 200, file("Artist - Song Official Audio.mp3", 200)))
    }

    @Test fun `words that name another version do count`() {
        assertEquals("near", match("Artist - Song (Live)", 200, file("Artist - Song.mp3", 200)))
        assertEquals("near", match("Artist - Song (Nightcore Remix)", 200, file("Artist - Song.mp3", 200)))
    }

    @Test fun `characters that file names can't have don't matter`() {
        assertEquals("sure", match("AC/DC: \"What?\" | Song", 200, file("AC⧸DC： ＂What？＂ ｜ Song.mp3", 200)))
        assertEquals("sure", match("Don't Stop", 200, file("Don’t Stop.mp3", 200)))
        // As --restrict-filenames writes it.
        assertEquals("sure", match("Beyoncé - Déjà Vu", 200, file("Beyonce_-_Deja_Vu.mp3", 200)))
    }

    @Test fun `Japanese titles match, with full-width letters too`() {
        assertEquals("sure", match("YOASOBI「夜に駆ける」 Official Music Video", 258, file("ＹＯＡＳＯＢＩ 夜に駆ける.m4a", 259)))
        assertEquals("near", match("夜に駆ける", 258, file("YOASOBI「夜に駆ける」.m4a", 258)))
        assertEquals("none", match("夜に駆ける", 258, file("群青.m4a", 258)))
        // A voiced letter is another letter, not an accent.
        assertEquals("none", match("かき", 100, file("がき.mp3", 100)))
    }

    @Test fun `the tags count when the file was named differently`() {
        assertEquals("sure", match("Artist - Song", 200, file("track07.mp3", 200, title = "Artist - Song")))
        assertEquals("sure", match("Artist - Song", 200, file("track07.mp3", 200, title = "Song", artist = "Artist")))
    }

    @Test fun `a number in front of the name doesn't matter`() {
        assertEquals("sure", match("Artist - Song", 200, file("07 - Artist - Song.mp3", 200)))
        assertEquals("sure", match("99 - Problems", 200, file("99 - Problems.mp3", 200)))
    }

    @Test fun `a similar name is only asked about when the length fits`() {
        assertEquals("near", match("Song", 200, file("Artist - Song.mp3", 201)))
        assertEquals("near", match("Song - Artist", 200, file("Artist - Song.mp3", 201)))
        assertEquals("near", match("Artist - A Fairly Long Song", 200, file("Artist - A Fairly Long Sonng.mp3", 200)))
        assertEquals("none", match("Song", 200, file("Artist - Song.mp3", 210)))
        assertEquals("none", match("Song", 0, file("Artist - Song.mp3", 210)))
    }

    @Test fun `other songs of the same artist aren't similar`() {
        assertEquals("none", match("Stevia Sphere - Drizzle", 200, file("Stevia Sphere - Dolphin.mp3", 200)))
        assertEquals("none", match("The Long Running Podcast Episode 12", 200, file("The Long Running Podcast Episode 13.mp3", 200)))
    }

    @Test fun `each file matches one song only, and the best one`() {
        val m = ExistingSongs.match(
            listOf(song("aaaaaaaaaaa", "Intro", 62, 1), song("bbbbbbbbbbb", "Intro", 60, 2), song("ccccccccccc", "Intro", 61, 3)),
            listOf(file("Intro.mp3", 60), file("Intro (Audio).mp3", 62)),
        )
        assertEquals(listOf("youtube aaaaaaaaaaa", "youtube bbbbbbbbbbb"), m.sure.sorted())
        assertTrue(m.near.isEmpty())
    }

    @Test fun `a file that surely is one song isn't offered for another`() {
        val m = ExistingSongs.match(
            listOf(song("aaaaaaaaaaa", "Song (Live)", 200, 1), song("bbbbbbbbbbb", "Song", 200, 2)), listOf(file("Song.mp3", 200)),
        )
        assertEquals(ExistingSongs.Matches(listOf("youtube bbbbbbbbbbb"), emptyList()), m)
    }

    @Test fun `near matches come in the order of the playlist`() {
        val m = ExistingSongs.match(
            listOf(song("aaaaaaaaaaa", "First Song", 0, 1), song("bbbbbbbbbbb", "Second Song", 200, 2)),
            listOf(file("Second Song.mp3", 210), file("First Song.mp3", 100)),
        )
        assertEquals(listOf("First Song", "Second Song"), m.near.map { it.song.title })
        assertEquals(listOf("First Song.mp3", "Second Song.mp3"), m.near.map { it.file.file.name })
    }

    @Test fun `titles that say nothing never match by name`() {
        assertEquals("none", match("[Private video]", 0, file("Private video.mp3", 0)))
        assertEquals("none", match(PlaylistEntry(3, "Item 3", 0, "soundcloud 123"), file("Item 3.mp3", 100)))
        assertEquals("none", match("???", 100, file("!!!.mp3", 100)))
    }

    @Test fun `it looks in the folder and in the playlist's own subfolder`() {
        val root = tmp.root
        listOf("Road Trip： 2026", "Other list", "youtube/Road Trip： 2026", "soundcloud").forEach { File(root, it).mkdirs() }
        fun dirs(subfolder: Boolean, bySite: Boolean) =
            ExistingSongs.dirs(root, "Road Trip: 2026", setOf("youtube"), subfolder, bySite).map { it.relativeTo(root).path }.toSet()
        assertEquals(setOf(""), dirs(subfolder = false, bySite = false))
        assertEquals(setOf("", "Road Trip： 2026"), dirs(subfolder = true, bySite = false))
        assertEquals(setOf("", "youtube"), dirs(subfolder = false, bySite = true))
        assertEquals(setOf("", "youtube", "Road Trip： 2026", "youtube/Road Trip： 2026"), dirs(subfolder = true, bySite = true))
    }

    @Test fun `songs moved to another folder still count, also when that one is inside this one`() {
        fun file(path: String) = File(tmp.root, path).apply { parentFile!!.mkdirs(); writeText("x") }
        val here = file("Music/One.mp3")
        val inside = file("Music/Podcasts/Two.mp3")
        val elsewhere = file("Other/Three.mp3")
        val gone = File(tmp.root, "Music/Four.mp3")
        assertEquals(
            listOf(here, inside, elsewhere),
            ExistingSongs.withMoved(listOf(here), listOf(here.path, inside.path, null, elsewhere.path, gone.path)),
        )
    }
}
