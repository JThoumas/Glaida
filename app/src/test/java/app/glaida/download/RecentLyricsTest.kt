package app.glaida.download

import app.glaida.data.LrcLib.Answer
import app.glaida.data.LrcLib.Found
import app.glaida.data.LrcLib.Song
import app.glaida.data.Lyrics
import app.glaida.data.UiText
import app.glaida.download.RecentLyrics.Lookup
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentLyricsTest {
    private var time = 0L
    private val asked = mutableListOf<String>()
    private val recent = RecentLyrics(maxChars = 100) { time }
    private fun song(title: String, ms: Long = 200_000, artist: String = "The Lamps") = Song(title, artist, ms)
    private fun found(title: String, text: String = "words of $title") = Found(title, "The Lamps", 200_000, text, Lyrics.parse(text)!!)

    private suspend fun lookUp(song: Song, vararg has: Found) = recent.lookUp(song) { asked += it; Answer.Results(has.toList()) }

    @Test fun `doesn't ask again for a file that is named a bit differently`() = runTest {
        val text = Lookup.Found("words of Harbor")
        assertEquals(text, lookUp(song("The Lamps - Harbor (Official Video)", artist = "Lamp Records"), found("Harbor")))
        assertEquals(text, lookUp(song("Harbor")))
        assertEquals(text, lookUp(song("Harbor", ms = 201_400, artist = "The Lamps, Someone")))
        assertEquals(1, asked.size)
    }

    @Test fun `asks again for what could be another recording`() = runTest {
        lookUp(song("Harbor"), found("Harbor"))
        assertEquals(Lookup.None, lookUp(song("Harbor", ms = 203_000)))
        assertEquals(Lookup.None, lookUp(song("Harbor (Live)")))
        assertEquals(Lookup.None, lookUp(song("Harbor", artist = "The Others")))
        assertEquals(4, asked.size)
    }

    @Test fun `no lyrics only counts for the same song, and for an hour`() = runTest {
        repeat(2) { assertEquals(Lookup.None, lookUp(song("Harbor"))) }
        assertEquals(1, asked.size)
        // The file can say more than the playlist did.
        assertEquals(Lookup.Found("words of Harbor"), lookUp(song("Harbor", ms = 200_400), found("Harbor")))
        lookUp(song("Tides"))
        time += 3_600_000
        lookUp(song("Tides"))
        assertEquals(4, asked.size)
    }

    @Test fun `a failure isn't kept`() = runTest {
        assertEquals(Lookup.Failed(5), recent.lookUp(song("Harbor")) { Answer.Failed(UiText.Plain("Busy"), 5) })
        assertEquals(Lookup.Found("words of Harbor"), lookUp(song("Harbor"), found("Harbor")))
    }

    @Test fun `two downloads at once ask once`() = runTest {
        val both = List(2) {
            async { recent.lookUp(song("Harbor")) { asked += it; delay(100); Answer.Results(listOf(found("Harbor"))) } }
        }.awaitAll()
        assertEquals(List(2) { Lookup.Found("words of Harbor") }, both)
        assertEquals(1, asked.size)
    }

    @Test fun `forgets the oldest when it's full`() = runTest {
        listOf("One", "Two", "Three").forEach { lookUp(song(it), found(it, it.repeat(50 / it.length))) }
        asked.clear()
        listOf("Three", "Two").forEach { lookUp(song(it)) }
        assertEquals(0, asked.size)
        lookUp(song("One"))
        assertEquals(1, asked.size)
    }
}
