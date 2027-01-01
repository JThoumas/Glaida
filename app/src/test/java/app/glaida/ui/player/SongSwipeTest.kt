package app.glaida.ui.player

import androidx.compose.runtime.mutableIntStateOf
import app.glaida.player.NowPlaying
import org.junit.Assert.assertEquals
import org.junit.Test

class SongSwipeTest {
    private fun swipe(shift: Float) = SongSwipe(mutableIntStateOf(400)).apply { this.shift = shift }
    private fun SongSwipe.letGo(velocity: Float = 0f, previous: Boolean = true, next: Boolean = true) = step(velocity, flick = 100f, previous, next)

    @Test fun `past a quarter of the way it changes the song`() {
        assertEquals(1, swipe(-101f).letGo())
        assertEquals(-1, swipe(101f).letGo())
        assertEquals(0, swipe(-99f).letGo())
        assertEquals(0, swipe(99f).letGo())
    }

    @Test fun `a flick decides by its direction`() {
        assertEquals(1, swipe(-10f).letGo(velocity = -200f))
        assertEquals(-1, swipe(10f).letGo(velocity = 200f))
        assertEquals("back again", 0, swipe(-300f).letGo(velocity = 200f))
        assertEquals("back again", 0, swipe(300f).letGo(velocity = -200f))
    }

    @Test fun `without a neighbor it stays, however far or fast`() {
        assertEquals(0, swipe(-300f).letGo(velocity = -900f, next = false))
        assertEquals(0, swipe(300f).letGo(velocity = 900f, previous = false))
    }

    @Test fun `it follows the finger, but only a little where there is no song`() {
        val s = swipe(0f)
        s.dragBy(40f, previous = true, next = false)
        assertEquals(40f, s.shift, 0f)
        s.dragBy(-40f, previous = true, next = false)
        s.dragBy(-40f, previous = true, next = false)
        assertEquals(-10f, s.shift, 0f)
    }

    private val middle = NowPlaying(path = "b", previousPath = "a", nextPath = "c")
    private fun NowPlaying.start(from: String?, shift: Float = 0f) = startOf(this, from, shift, width = 400f)

    @Test fun `a song that comes by itself or with a button slides in from its side`() {
        assertEquals("the next one", 400f, middle.start(from = "a"), 0f)
        assertEquals("the previous one", -400f, middle.start(from = "c"), 0f)
    }

    @Test fun `after a swipe it is in the middle already`() {
        assertEquals(0f, middle.start(from = "a", shift = -400f), 0f)
        assertEquals(0f, middle.start(from = "c", shift = 400f), 0f)
    }

    @Test fun `it goes on from where the row is`() {
        assertEquals("the song ended under the finger", 300f, middle.start(from = "a", shift = -100f), 0f)
        assertEquals("back while the next one slides in", -150f, middle.start(from = "c", shift = 250f), 0f)
        assertEquals("quick taps leave no gap", 400f, middle.start(from = "a", shift = 250f), 0f)
    }

    @Test fun `a song from somewhere else is there at once`() {
        assertEquals(0f, middle.start(from = "x", shift = 100f), 0f)
        assertEquals("the first song", 0f, middle.start(from = null), 0f)
        assertEquals("no neighbors", 0f, NowPlaying(path = "b").start(from = null), 0f)
    }

    @Test fun `with two songs on repeat, the player knows the way`() {
        val two = NowPlaying(path = "b", previousPath = "a", nextPath = "a")
        assertEquals(400f, two.start(from = "a"), 0f)
        assertEquals(-400f, two.copy(wentBack = true).start(from = "a"), 0f)
        assertEquals("swiped back", 0f, two.copy(wentBack = true).start(from = "a", shift = 400f), 0f)
    }

    @Test fun `it takes less time when part of the way is done`() {
        assertEquals("all the way", 450, arriveMs(400f, width = 400))
        assertEquals("from the other side", 450, arriveMs(-400f, width = 400))
        assertEquals(338, arriveMs(300f, width = 400))
        assertEquals("not hectic", 220, arriveMs(-20f, width = 400))
    }
}
