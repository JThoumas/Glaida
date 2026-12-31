package app.glaida.player

import android.app.Application
import app.glaida.data.english
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class QueuedTextTest {
    @Test fun `says what happens to one song or several`() {
        assertEquals("Plays next", queuedText(1, next = true).english())
        assertEquals("Added to queue", queuedText(1, next = false).english())
        assertEquals("2 songs play next", queuedText(2, next = true).english())
        assertEquals("Added 2 songs to queue", queuedText(2, next = false).english())
    }
}
