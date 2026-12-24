package app.glaida.ui.player

import androidx.compose.runtime.mutableIntStateOf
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
}
