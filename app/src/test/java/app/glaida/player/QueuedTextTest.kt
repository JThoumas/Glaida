package app.glaida.player

import org.junit.Assert.assertEquals
import org.junit.Test

class QueuedTextTest {
    @Test fun `says what happens to one song or several`() {
        assertEquals("Plays next", queuedText(1, next = true))
        assertEquals("Added to queue", queuedText(1, next = false))
        assertEquals("2 songs play next", queuedText(2, next = true))
        assertEquals("Added 2 songs to queue", queuedText(2, next = false))
    }
}
