package app.glaida.ui.sheet

import androidx.compose.runtime.saveable.SaverScope
import app.glaida.data.LrcLib.Answer
import app.glaida.data.LrcLib.Found
import app.glaida.data.LrcLib.Song
import app.glaida.data.Lyrics
import app.glaida.download.LyricsResult
import app.glaida.download.LyricsResult.Failed
import app.glaida.download.LyricsResult.None
import app.glaida.download.LyricsResult.Saved
import app.glaida.download.PlaylistEntry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsCheckTest {
    private fun entry(index: Int, song: Boolean = true) =
        PlaylistEntry(index, "Song $index", 200, song = Song("Song $index", "The Lamps", 200_000).takeIf { song })
    private val four = (1..4).map { entry(it) }
    private val asked = mutableListOf<String>()

    /** Has lyrics for every song but the third. */
    private fun answer(query: String): Answer {
        asked += query.substringAfterLast(' ')
        val title = "Song ${asked.last()}"
        return Answer.Results(if (asked.last() == "3") emptyList() else listOf(Found(title, "The Lamps", 200_000, "words", Lyrics.parse("words")!!)))
    }

    private fun status(chosen: List<PlaylistEntry>, vararg results: Pair<Int, LyricsResult>, asked: Set<Int> = emptySet()) = lyricsStatus(chosen, mapOf(*results), asked)

    @Test fun `checks only the songs it was asked for`() = runTest {
        val check = LyricsCheck()
        check.run(four) { answer(it) }
        assertEquals(emptyList<String>(), asked)
        check.start(setOf(2, 3))
        check.run(four) { answer(it) }
        assertEquals(listOf("2", "3"), asked)
        assertEquals(mapOf(2 to Saved, 3 to None), check.results)
        assertEquals(emptySet<Int>(), check.asked)
    }

    @Test fun `shows each result right away, and keeps them when it's stopped`() = runTest {
        val check = LyricsCheck()
        check.start(setOf(1, 2, 3, 4))
        val job = launch { check.run(four) { if (it.endsWith("3")) awaitCancellation() else answer(it) } }
        testScheduler.runCurrent()
        assertEquals("Checking for lyrics… 3 of 4", lyricsStatus(four, check.results, check.asked).progress)
        check.stop()
        job.cancelAndJoin()
        assertEquals(mapOf(1 to Saved, 2 to Saved), check.results)
        assertEquals("Check 2 more for lyrics", lyricsStatus(four, check.results, check.asked).check)
    }

    @Test fun `goes on where it was after the phone was turned`() = runTest {
        val saved = with(LyricsCheck.Saver) { SaverScope { true }.save(LyricsCheck(mapOf(1 to Saved, 3 to None, 7 to Failed), setOf(1, 3, 4))) }!!
        val check = LyricsCheck.Saver.restore(saved)!!
        assertEquals(setOf(1, 3, 4), check.asked)
        assertEquals(mapOf(1 to Saved, 3 to None, 7 to Failed), check.results)
        check.run(four) { answer(it) }
        assertEquals(listOf("4"), asked)
        assertEquals(mapOf(1 to Saved, 3 to None, 7 to Failed, 4 to Saved), check.results)
    }

    @Test fun `songs it doesn't get to can be tried again`() = runTest {
        val check = LyricsCheck()
        check.start(setOf(1, 2, 3, 4))
        check.run(four) { Answer.Failed("No") }
        val status = lyricsStatus(four, check.results, check.asked)
        assertEquals(LyricsStatus(check = "Couldn't check 4 songs. Try again", open = setOf(1, 2, 3, 4)), status)
        check.start(status.open)
        check.run(four) { answer(it) }
        assertEquals(LyricsStatus(found = "3 of 4 songs have lyrics"), lyricsStatus(four, check.results, check.asked))
    }

    @Test fun `offers to check the chosen songs`() {
        assertEquals(LyricsStatus(check = "Check 4 songs for lyrics", open = setOf(1, 2, 3, 4)), status(four))
        assertEquals("Check 1 song for lyrics", status(four.take(1)).check)
        assertEquals(LyricsStatus(), status(emptyList()))
    }

    @Test fun `counts only the chosen songs`() {
        val results = arrayOf(1 to Saved, 2 to Saved, 3 to None)
        assertEquals(LyricsStatus(found = "2 of 3 songs have lyrics"), status(four.take(3), *results))
        assertEquals(LyricsStatus(found = "1 of 2 songs has lyrics"), status(four.subList(1, 3), *results))
        assertEquals(LyricsStatus("2 of 3 checked songs have lyrics", check = "Check 1 more for lyrics", open = setOf(4)), status(four, *results))
    }

    @Test fun `a song without a length isn't one without lyrics`() {
        val gone = entry(5, song = false)
        assertEquals(LyricsStatus(check = "Check 4 songs for lyrics", open = setOf(1, 2, 3, 4)), status(four + gone))
        assertEquals("1 of 1 songs has lyrics · can't check 1", status(listOf(four[0], gone), 1 to Saved).found)
        assertEquals(LyricsStatus(found = "Can't check 1 song for lyrics"), status(listOf(gone)))
    }

    @Test fun `says how far it is`() {
        assertEquals(LyricsStatus(progress = "Checking for lyrics… 1 of 4"), status(four, asked = setOf(1, 2, 3, 4)))
        assertEquals("Checking for lyrics… 2 of 2", status(four, 1 to Saved, 2 to None, asked = setOf(1, 2)).progress)
        assertEquals("Checking for lyrics…", status(four, asked = setOf(1)).progress)
    }
}
