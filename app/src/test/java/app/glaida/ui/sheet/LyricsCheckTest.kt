package app.glaida.ui.sheet

import android.app.Application
import androidx.compose.runtime.saveable.SaverScope
import app.glaida.data.LrcLib.Answer
import app.glaida.data.LrcLib.Found
import app.glaida.data.LrcLib.Song
import app.glaida.data.Lyrics
import app.glaida.data.UiText
import app.glaida.data.english
import app.glaida.download.LyricsResult
import app.glaida.download.LyricsResult.Failed
import app.glaida.download.LyricsResult.None
import app.glaida.download.LyricsResult.Saved
import app.glaida.download.PlaylistEntry
import app.glaida.download.RecentLyrics
import app.glaida.download.hasLyrics
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class LyricsCheckTest {
    private fun entry(index: Int, song: Boolean = true) =
        PlaylistEntry(index, "Song $index", 200, song = Song("Song $index", "The Lamps", 200_000).takeIf { song })
    private val four = (1..4).map { entry(it) }
    private val asked = mutableListOf<String>()
    private val recent = RecentLyrics()

    /** Has lyrics for every song but the third. */
    private fun answer(query: String): Answer {
        asked += query.substringAfterLast(' ')
        val title = "Song ${asked.last()}"
        return Answer.Results(if (asked.last() == "3") emptyList() else listOf(Found(title, "The Lamps", 200_000, "words", Lyrics.parse("words")!!)))
    }

    private suspend fun LyricsCheck.run(chosen: List<PlaylistEntry>) = run({ chosen }, { answer(it) }, recent)
    private fun status(chosen: List<PlaylistEntry>, vararg results: Pair<Int, LyricsResult>) = lyricsStatus(chosen, LyricsCheck(mapOf(*results)))?.english()

    @Test fun `another choice only checks songs that weren't checked yet`() = runTest {
        val check = LyricsCheck()
        check.run(four.subList(1, 3))
        assertEquals(mapOf(2 to Saved, 3 to None), check.results)
        check.run(four.take(3))
        check.run(four.take(1))
        assertEquals(listOf("2", "3", "1"), asked)
    }

    @Test fun `follows the choice while it runs`() = runTest {
        val check = LyricsCheck()
        var chosen = four.take(2)
        // Another one is chosen during the first request, and one that wasn't checked yet isn't any more.
        check.run({ chosen }, { q -> answer(q).also { chosen = listOf(four[0], four[3]) } }, recent)
        assertEquals(listOf("1", "4"), asked)
    }

    @Test fun `keeps each result when it's stopped, and goes on from there`() = runTest {
        val check = LyricsCheck()
        val job = launch { check.run({ four }, { if (it.endsWith("3")) awaitCancellation() else answer(it) }, recent) }
        testScheduler.runCurrent()
        assertEquals("checking lyrics 3 of 4", lyricsStatus(four, check)?.english())
        job.cancelAndJoin()
        assertEquals(mapOf(1 to Saved, 2 to Saved), check.results)
        // Also after the phone was turned.
        val saved = with(LyricsCheck.Saver) { SaverScope { true }.save(check) }!!
        val after = LyricsCheck.Saver.restore(saved)!!
        after.run(four)
        assertEquals(listOf("1", "2", "3", "4"), asked)
        assertEquals("3 with lyrics", lyricsStatus(four, after)?.english())
    }

    @Test fun `gives up when LRCLIB can't be reached, until it's asked to try again`() = runTest {
        val check = LyricsCheck()
        var requests = 0
        check.run({ four + entry(5, song = false) }, { requests++; Answer.Failed(UiText.Plain("No")) }, recent)
        assertEquals(2, requests)
        assertEquals("couldn't check lyrics", lyricsStatus(four, check)?.english())
        check.retry()
        check.run(four)
        assertEquals("3 with lyrics", lyricsStatus(four, check)?.english())
    }

    @Test fun `the download has what the check found`() = runTest {
        LyricsCheck().run(four)
        assertEquals(Saved, hasLyrics(Song("Song 1 (Official Audio)", "The Lamps - Topic", 200_900), { error("Asked again") }, recent))
    }

    @Test fun `says what's known about the chosen songs`() {
        assertEquals("checking lyrics 1 of 4", status(four))
        assertEquals("checking lyrics 3 of 4", status(four, 1 to Saved, 2 to None))
        assertEquals("2 with lyrics", status(four.take(3), 1 to Saved, 2 to Saved, 3 to None, 4 to Saved))
        assertEquals("none with lyrics", status(four.take(1), 1 to None))
        assertEquals("1 with lyrics, 2 not checked", status(four, 1 to Saved, 2 to None, 3 to Failed, 4 to Failed))
        assertEquals("couldn't check lyrics", status(four.take(2), 1 to Failed, 2 to Failed))
        assertEquals(null, status(emptyList()))
    }

    @Test fun `a song without a length isn't one without lyrics`() {
        val gone = entry(5, song = false)
        assertEquals("checking lyrics 2 of 4", status(four + gone, 1 to Saved))
        assertEquals("1 with lyrics, 1 not checked", status(listOf(four[0], gone), 1 to Saved))
        assertEquals("couldn't check lyrics", status(listOf(gone)))
    }
}
