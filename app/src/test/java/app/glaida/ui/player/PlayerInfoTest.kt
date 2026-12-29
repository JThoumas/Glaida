package app.glaida.ui.player

import app.glaida.data.MediaInfo
import app.glaida.ui.player.PlayerInfo.Folder
import app.glaida.ui.player.PlayerInfo.Next
import app.glaida.ui.player.PlayerInfo.Quality
import app.glaida.ui.player.PlayerInfo.Queue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerInfoTest {
    private val all = infoTexts("44.1 kHz", "Music", 21, 22, "Two - Someone")

    /** What every tap shows, starting with [first]. */
    private fun taps(first: PlayerInfo, texts: Map<PlayerInfo, String>, n: Int) = generateSequence(first) { it.after(texts) }.take(n).toList()

    @Test fun `each tap goes on, and starts over at the end`() {
        assertEquals(listOf(Quality, Folder, Queue, Next, Quality), taps(Quality, all, 5))
        assertEquals("21 / 22", all[Queue])
    }

    @Test fun `what's missing is skipped`() {
        val last = infoTexts("44.1 kHz", "Music", 22, 22, null)
        assertEquals(listOf(Quality, Folder, Queue, Quality), taps(Quality, last, 4))
        assertEquals(listOf(Folder, Queue, Folder), taps(Folder, infoTexts("", "Music", 1, 1, null), 3))
        assertNull(Folder.after(infoTexts(null, "Music", 0, 0, null)))
    }

    @Test fun `without a next song the last choice makes room for another, and comes back later`() {
        assertEquals(Next, PlayerInfo.shown("next", all))
        assertEquals(Quality, PlayerInfo.shown("next", infoTexts("44.1 kHz", "Music", 22, 22, null)))
        assertEquals(Folder, PlayerInfo.shown("next", infoTexts(null, "Music", 22, 22, null)))
        assertEquals("from a newer version", Quality, PlayerInfo.shown("something", all))
        assertNull(PlayerInfo.shown("quality", emptyMap()))
    }

    @Test fun `the next song has its title and artist`() {
        assertEquals("Two - Someone", songLine("/m/2.mp3", MediaInfo.Info("Two", "Someone", 0L, null)))
        assertEquals("Two", songLine("/m/2.mp3", MediaInfo.Info("Two", null, 0L, null)))
        assertEquals("still loading", "2", songLine("/m/2.mp3", null))
    }
}
