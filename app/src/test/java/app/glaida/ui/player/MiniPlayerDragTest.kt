package app.glaida.ui.player

import androidx.compose.runtime.BroadcastFrameClock
import app.glaida.ui.player.MiniPlayerDrag.End
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MiniPlayerDragTest {
    private val clock = BroadcastFrameClock()
    private var now = 0L

    private fun overlay(open: Boolean = false) = PlayerOverlayState(open).apply { height = 1000f }
    private fun drag(full: PlayerOverlayState?) = MiniPlayerDrag(full).apply { height = 100f }

    /** Lets go of the bar and runs the animation to its end. */
    private fun MiniPlayerDrag.letGo(velocity: Float = 0f): End = runBlocking(clock) {
        val end = async { stop(velocity, flick = 400f, far = 48f) }
        repeat(300) { yield(); now += 16_000_000L; clock.sendFrame(now); yield() }
        end.await()
    }

    @Test fun `pulling it down more than half way closes it`() {
        val d = drag(overlay())
        d.dragBy(60f)
        assertEquals(End.CLOSE, d.letGo())
        assertEquals(100f, d.down, 0f)
    }

    @Test fun `a short pull goes back`() {
        val d = drag(overlay())
        d.dragBy(40f)
        assertEquals(End.NONE, d.letGo())
        assertEquals(0f, d.down, 0f)
    }

    @Test fun `a flick decides by its direction`() {
        assertEquals(End.CLOSE, drag(overlay()).apply { dragBy(5f) }.letGo(velocity = 900f))
        assertEquals(End.NONE, drag(overlay()).apply { dragBy(80f) }.letGo(velocity = -900f))
    }

    @Test fun `pulling up moves the full player and not the bar`() {
        val full = overlay()
        val d = drag(full)
        d.dragBy(-300f)
        assertEquals(0.3f, full.progress, 0.001f)
        assertEquals(0f, d.down, 0f)
        assertEquals(End.NONE, d.letGo())
        assertTrue(full.open)
    }

    @Test fun `turning around takes back the first direction before the other starts`() {
        val full = overlay()
        val d = drag(full)
        d.dragBy(-50f)
        d.dragBy(80f)
        assertEquals(0f, full.progress, 0.001f)
        assertEquals(30f, d.down, 0.1f)
        d.dragBy(-130f)
        assertEquals(0f, d.down, 0f)
        assertEquals(0.1f, full.progress, 0.001f)
    }

    @Test fun `closing it also closes a full player that was caught while opening`() {
        val full = overlay(open = true)
        val d = drag(full)
        d.dragBy(1080f)
        assertEquals(End.CLOSE, d.letGo())
        assertFalse(full.open)
        assertEquals(0f, full.progress, 0f)
    }

    @Test fun `the sheet opens after a swipe up, but not after coming back down`() {
        assertEquals(End.OPEN, drag(null).apply { dragBy(-60f) }.letGo())
        assertEquals(End.OPEN, drag(null).apply { dragBy(-10f) }.letGo(velocity = -900f))
        assertEquals(End.NONE, drag(null).apply { dragBy(-60f); dragBy(40f) }.letGo())
        assertEquals(End.CLOSE, drag(null).apply { dragBy(-60f); dragBy(140f) }.letGo())
    }
}
