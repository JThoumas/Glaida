package app.glaida.data

import app.glaida.data.LrcLib.Found
import app.glaida.data.LrcLib.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class LrcLibTest {
    private val timed = "[00:01.00]one\n[00:02.00]two"

    private fun found(title: String, artist: String, sec: Int, text: String = "$title $artist $sec") =
        Found(title, artist, sec * 1000L, text, Lyrics.parse(text)!!)

    private fun clear(song: Song, vararg list: Found) = LrcLib.rank(song, list.toList()).let { (all, n) -> all.take(n) }

    // Titles

    @Test fun `what describes the upload isn't part of a title`() {
        for (raw in listOf(
            "Paper Boats", "Paper Boats (Official Video)", "Paper Boats [Official Music Video] [4K]", "Paper Boats Official Lyric Video", "Paper Boats (Lyrics)",
            "Paper Boats (feat. Someone & Other)", "Paper Boats ft. Someone", "Paper Boats feat. Someone (Official Audio)", "Paper Boats (Remastered 2011)",
            "Paper Boats - 2011 Remaster", "Paper Boats (1987)", "Paper Boats - Remastered", "Paper Boats | Official Video", "01 - Paper Boats", "Paper Boats [dQw4w9WgXcQ]",
        )) assertEquals(raw, "Paper Boats", LrcLib.title(raw))
    }

    @Test fun `another version keeps its name`() {
        for (raw in listOf("Paper Boats (Live)", "Paper Boats (Someone Remix)", "Paper Boats - Acoustic", "Paper Boats (Sped Up)", "Paper Boats (with Someone, Live)")) {
            assertEquals(raw, LrcLib.title(raw))
        }
        assertEquals("Paper Boats (Live)", LrcLib.title("Paper Boats ft. Someone (Live) [HD]"))
    }

    @Test fun `a title that is only such words stays`() {
        assertEquals("(Video)", LrcLib.title("(Video)"))
        assertEquals("Defeat the Left", LrcLib.title("Defeat the Left"))
        assertEquals("1999", LrcLib.title("1999"))
    }

    @Test fun `channels are called like their artist`() {
        assertEquals("The Lamps", LrcLib.artist("The Lamps - Topic"))
        assertEquals("The Lamps", LrcLib.artist("TheLampsVEVO"))
        assertEquals("McLamp", LrcLib.artist("McLamp"))
    }

    // Searching

    @Test fun `searches for the artist and the title`() {
        fun query(title: String, artist: String?) = LrcLib.query(Song(title, artist, 0))
        assertEquals("The Lamps Paper Boats", query("Paper Boats", "The Lamps"))
        assertEquals("The Lamps Paper Boats", query("The Lamps - Paper Boats (Official Video)", "thelampsVEVO"))
        assertEquals("The Lamps Paper Boats", query("Paper Boats (Official Video)", "TheLampsVEVO"))
        assertEquals("The Lamps Paper Boats", query("The Lamps - Paper Boats", "Some Channel"))
        assertEquals("The Lamps Live Forever", query("The Lamps - Live Forever", "Some Channel"))
        assertEquals("The Lamps Paper Boats", query("The Lamps - Paper Boats", null))
        assertEquals("The Lamps Paper Boats", query("Paper Boats - The Lamps", "The Lamps"))
        assertEquals("The Lamps Paper Boats - Live", query("Paper Boats - Live", "The Lamps"))
        assertEquals("The Lamps Paper Boats", query("Paper Boats", "The Lamps, Someone & Other"))
        assertEquals("Paper Boats", query("Paper Boats", null))
    }

    // Answers

    @Test fun `reads the songs that have lyrics`() {
        val list = LrcLib.parse(
            """[
            {"id":1,"trackName":"A","artistName":"X","albumName":null,"duration":100.5,"instrumental":false,"plainLyrics":"one\ntwo","syncedLyrics":"[00:01.00]one\n[00:02.00]two","new":{}},
            {"id":2,"trackName":"B","artistName":"X","duration":100,"plainLyrics":"one\ntwo","syncedLyrics":null},
            {"id":3,"trackName":"Instrumental","artistName":"X","duration":100,"instrumental":true,"plainLyrics":null,"syncedLyrics":null},
            {"id":4,"trackName":"Empty","artistName":"X","duration":100,"plainLyrics":" ","syncedLyrics":""},
            {"id":5,"trackName":"Unknown length","artistName":"X","duration":null,"plainLyrics":"one"},
            {"id":6,"trackName":"Broken","artistName":"X","duration":"long","plainLyrics":"one"},
            {"id":7,"trackName":"Word by word","artistName":"X","duration":100,"hasWordSync":true,"plainLyrics":"one","syncedLyrics":null,"lyricsfile":"lines: []"}
            ]""",
        )
        assertEquals(listOf("A", "B", "Unknown length", "Word by word"), list.map { it.title })
        assertEquals(listOf(true, false, false, false), list.map { it.lyrics.timed })
        assertEquals(timed, list[0].text)
        assertEquals(listOf(100_500L, 100_000L, 0L, 100_000L), list.map { it.durationMs })
    }

    @Test fun `nothing found is an empty list, and something else is an error`() {
        assertEquals(emptyList<Found>(), LrcLib.parse("[]"))
        assertThrows(IOException::class.java) { LrcLib.parse("""{"message":"no"}""") }
        assertThrows(Exception::class.java) { LrcLib.parse("<html>") }
    }

    @Test fun `a text that is too long for lyrics is left out`() {
        fun answer(synced: String) = """[{"trackName":"Paper Boats","artistName":"The Lamps","duration":200,"plainLyrics":"one\ntwo","syncedLyrics":"$synced"}]"""
        assertTrue(LrcLib.parse(answer("[00:01.00]one\\n[00:02.00]two")).single().lyrics.timed)
        assertEquals("one\ntwo", LrcLib.parse(answer("[00:01.00]one\\n[00:02.00]" + "o".repeat(LrcLib.MAX_TEXT))).single().text)
    }

    @Test fun `an answer that is too large isn't read to its end`() {
        assertEquals("abc", LrcLib.read("abc".byteInputStream()))
        assertThrows(IOException::class.java) { LrcLib.read(ByteArray(5_000_000).inputStream()) }
    }

    @Test fun `waits as long as it's told to`() {
        assertNull(LrcLib.pauseAfter(200, null, 1.0))
        assertNull(LrcLib.pauseAfter(500, "10", 1.0))
        assertEquals(10_000L, LrcLib.pauseAfter(429, "10", 0.0))
        assertEquals(13_000L, LrcLib.pauseAfter(429, " 10 ", 1.0))
        assertEquals(1_000L, LrcLib.pauseAfter(503, "0", 0.0))
        assertEquals(60_000L, LrcLib.pauseAfter(429, "soon", 0.0))
    }

    // Picking

    private val song = Song("Paper Boats", "The Lamps", 200_000)

    @Test fun `a clear match has the same title, artist and length`() {
        val good = found("Paper boats", "The Lamps", 202)
        assertEquals(
            listOf(good),
            clear(song, found("Paper Boats", "The Lamps", 203), found("Paper Boat", "The Lamps", 200), found("Paper Boats", "Someone", 200), good),
        )
        assertEquals(listOf(good), clear(song.copy(title = "THE LAMPS - Paper Boats (Official Video)", artist = "Some Channel"), good))
        assertEquals(listOf(good), clear(song.copy(artist = "TheLampsVEVO"), good))
        assertEquals(1, clear(song, found("Paper Boats (feat. Someone)", "The Lamps feat. Someone", 200)).size)
        assertEquals(1, clear(song, found("The Lamps - Paper Boats (Official Video)", "The Lamps", 200)).size)
        assertTrue(clear(song, found("Someone - Paper Boats", "Someone", 200)).isEmpty())
    }

    @Test fun `another version isn't a clear match, either way`() {
        val live = found("Paper Boats (Live)", "The Lamps", 200)
        val studio = found("Paper Boats", "The Lamps", 200)
        assertEquals(listOf(studio), clear(song, live, studio))
        assertEquals(listOf(live), clear(song.copy(title = "Paper Boats - Live"), studio, live))
        for (version in listOf("Remix", "Acoustic", "Sped Up", "Slowed", "Karaoke Version")) {
            assertTrue(version, clear(song, found("Paper Boats ($version)", "The Lamps", 200)).isEmpty())
        }
    }

    @Test fun `without a length or an artist nothing is a clear match`() {
        val f = found("Paper Boats", "The Lamps", 200)
        assertTrue(clear(song.copy(durationMs = 0), f).isEmpty())
        assertTrue(clear(song.copy(artist = null), f).isEmpty())
        assertTrue(clear(song, f.copy(durationMs = 0)).isEmpty())
        assertFalse(clear(song.copy(title = "The Lamps - Paper Boats", artist = null), f).isEmpty())
    }

    @Test fun `timed goes first, then the closest length, and the rest stays as it was`() {
        val plain = found("Paper Boats", "The Lamps", 200, "plain")
        val far = found("Paper Boats", "The Lamps", 198, "[00:03.00]far\n[00:04.00]far")
        val near = found("Paper Boats", "The Lamps", 201, timed)
        val other = found("Paper Boats", "The Lamps", 260, "[00:05.00]b\n[00:06.00]b")
        val last = found("Another", "Someone", 200)
        assertEquals(listOf(near, far, plain, other, last) to 3, LrcLib.rank(song, listOf(other, plain, last, far, near)))
    }

    @Test fun `copies of the same text count once, as the clear match if it's one`() {
        val wrong = found("Paper Boats", "The Lamps", 260, timed)
        val right = found("Paper Boats", "The Lamps", 200, timed)
        assertEquals(listOf(right) to 1, LrcLib.rank(song, listOf(wrong, right, right.copy(title = "Paper boats"))))
    }

    @Test fun `titles in other scripts`() {
        assertEquals(1, clear(Song("紙の船", "灯り", 200_000), found("紙の船", "灯り", 200)).size)
        assertTrue(clear(Song("紙の船", "灯り", 200_000), found("紙の家", "灯り", 200)).isEmpty())
    }
}
