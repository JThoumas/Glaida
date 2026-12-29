package app.glaida.download

import app.glaida.data.LrcLib.Answer
import app.glaida.data.LrcLib.Found
import app.glaida.data.LrcLib.Song
import app.glaida.data.Lyrics
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FindLyricsTest {
    private fun song(title: String, sec: Int = 200) = Song(title, "The Lamps", sec * 1000L)
    private fun found(title: String, sec: Int = 200, text: String = "words of $title") = Found(title, "The Lamps", sec * 1000L, text, Lyrics.parse(text)!!)
    private val asked = mutableListOf<String>()

    private suspend fun find(vararg songs: Song, answer: (String) -> Answer) = findLyrics(songs.toList(), { it }, { asked += it; answer(it) })

    @Test fun `takes only clear matches`() = runTest {
        val (a, b, c) = listOf(song("Paper Boats"), song("Harbor"), song("Tides"))
        val all = Answer.Results(listOf(found("Paper Boats"), found("Harbor", sec = 230), found("Tides (Live)")))
        assertEquals(FoundLyrics(mapOf(a to "words of Paper Boats"), without = 2, failed = 0), find(a, b, c) { all })
    }

    @Test fun `doesn't ask about a song without an artist or a length`() = runTest {
        assertEquals(FoundLyrics<Song>(emptyMap(), without = 2, failed = 0), find(Song("Paper Boats", null, 200_000), song("Harbor", 0)) { Answer.Results(emptyList()) })
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun `stops after two failures in a row`() = runTest {
        val songs = listOf("One", "Two", "Three", "Four", "Five").map { song(it) }
        val f = find(*songs.toTypedArray()) { if ("Two" in it) Answer.Results(listOf(found("Two"))) else Answer.Failed("No") }
        assertEquals(FoundLyrics(mapOf(songs[1] to "words of Two"), without = 0, failed = 4), f)
        assertEquals(4, asked.size)
    }

    @Test fun `waits once when there are too many requests`() = runTest {
        val f = find(song("Paper Boats")) { if (asked.size == 1) Answer.Failed("Busy", 30_000) else Answer.Results(listOf(found("Paper Boats"))) }
        assertEquals(1, f.texts.size)
        assertEquals(30_000L, currentTime)
    }

    @Test fun `doesn't wait for hours`() = runTest {
        assertEquals(1, find(song("Paper Boats")) { Answer.Failed("Busy", 3_600_000) }.failed)
        assertEquals(0L, currentTime)
        assertEquals(1, asked.size)
    }

    @Test fun `one song that can't be read doesn't stop the others`() = runTest {
        val songs = listOf(song("Paper Boats"), song("Harbor"), song("Tides"))
        val f = findLyrics(songs, { if (it == songs[1]) error("Broken") else it }, { Answer.Results(songs.map { s -> found(s.title) }) })
        assertEquals(FoundLyrics(mapOf(songs[0] to "words of Paper Boats", songs[2] to "words of Tides"), without = 0, failed = 1), f)
    }

    @Test fun `keeps what it found when it's canceled`() = runTest {
        val songs = listOf(song("Paper Boats"), song("Harbor"))
        val texts = mutableMapOf<Song, String>()
        val job = launch { findLyrics(songs, { it }, { if ("Harbor" in it) awaitCancellation() else Answer.Results(listOf(found("Paper Boats"))) }, texts) }
        testScheduler.runCurrent()
        job.cancelAndJoin()
        assertEquals(mapOf(songs[0] to "words of Paper Boats"), texts)
    }

    @Test fun `says which songs have none`() {
        assertNull(lyricsText(1, 0, 0))
        assertNull(lyricsText(0, 0, 0))
        assertEquals("no lyrics found", lyricsText(1, 1, 0))
        assertEquals("couldn't get lyrics", lyricsText(1, 0, 1))
        assertEquals("3 without lyrics", lyricsText(31, 3, 0))
        assertEquals("3 without lyrics · couldn't get lyrics for 2", lyricsText(31, 3, 2))
    }
}
