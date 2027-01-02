package app.glaida.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Speeds are in dp per second, distances in dp. */
class SheetTest {
    @Test fun `a hard flick of the sheet closes it`() {
        assertTrue(flickCloses(velocity = 4000f, pulled = 60f, scrolled = 0f))
    }

    @Test fun `a small swipe doesn't`() {
        assertFalse(flickCloses(velocity = 130f, pulled = 60f, scrolled = 0f))
        assertFalse(flickCloses(velocity = 1500f, pulled = 60f, scrolled = 0f))
    }

    @Test fun `scrolling back to the top never does, however fast`() {
        assertFalse(flickCloses(velocity = 9000f, pulled = 0f, scrolled = 300f))
        assertFalse("the finger went on after the top", flickCloses(velocity = 9000f, pulled = 80f, scrolled = 300f))
    }

    @Test fun `neither does a flick that hasn't moved the sheet, or one upwards`() {
        assertFalse(flickCloses(velocity = 9000f, pulled = 0f, scrolled = 0f))
        assertFalse(flickCloses(velocity = -9000f, pulled = 60f, scrolled = 0f))
    }

    @Test fun `any other swipe leaves the sheet a little speed, because without any Material ignores the distance`() {
        assertEquals(1f, speedLeft(velocity = 1500f, pulled = 60f, scrolled = 0f))
        assertEquals("the finger stopped before letting go", 1f, speedLeft(velocity = 0f, pulled = 60f, scrolled = 0f))
        assertEquals("it trembled", 1f, speedLeft(velocity = -20f, pulled = 60f, scrolled = 0f))
    }

    @Test fun `a hard flick keeps its speed, and so does a swipe back up`() {
        assertEquals(4000f, speedLeft(velocity = 4000f, pulled = 60f, scrolled = 0f))
        assertEquals(-500f, speedLeft(velocity = -500f, pulled = 60f, scrolled = 0f))
    }

    @Test fun `scrolling back to the top opens the sheet again, however far it was pulled, unless the finger stopped`() {
        assertTrue(speedLeft(velocity = 9000f, pulled = 290f, scrolled = 110f) < -125f)
        assertTrue(speedLeft(velocity = 400f, pulled = 290f, scrolled = 110f) < -125f)
        assertEquals(1f, speedLeft(velocity = 0f, pulled = 290f, scrolled = 110f))
    }

    @Test fun `a tall sheet closes after a quarter of the screen, a small one after half of itself`() {
        assertEquals(200f, closingDistance(screen = 800, sheet = 700))
        assertEquals(100f, closingDistance(screen = 800, sheet = 200))
    }
}
