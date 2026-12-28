package app.glaida.ui.player

import androidx.compose.runtime.BroadcastFrameClock
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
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
    /** A finger that has just started to drag. */
    private fun drag(full: PlayerOverlayState) = MiniPlayerDrag(full).apply { height = 100f; bar = 100f; grab() }

    /** Lets go of the bar and runs the animation to its end. */
    private fun MiniPlayerDrag.letGo(velocity: Float = 0f): Boolean = runBlocking(clock) {
        val end = async { stop(velocity, flick = 400f) }
        repeat(300) { yield(); now += 16_000_000L; clock.sendFrame(now); yield() }
        end.await()
    }

    @Test fun `pulling it down more than half way closes it`() {
        val d = drag(overlay())
        d.dragBy(60f)
        assertTrue(d.letGo())
        assertEquals(100f, d.down, 0f)
    }

    @Test fun `half the bar is enough, also with the phone's buttons below it`() {
        val d = drag(overlay()).apply { height = 299f; bar = 168f }
        d.dragBy(90f)
        assertTrue(d.letGo())
        assertEquals("all of it is gone", 299f, d.down, 0f)
    }

    @Test fun `a short pull goes back`() {
        val d = drag(overlay())
        d.dragBy(40f)
        assertFalse(d.letGo())
        assertEquals(0f, d.down, 0f)
    }

    @Test fun `a flick decides by its direction`() {
        assertTrue(drag(overlay()).apply { dragBy(5f) }.letGo(velocity = 900f))
        assertFalse(drag(overlay()).apply { dragBy(80f) }.letGo(velocity = -900f))
    }

    @Test fun `pulling up moves the full player and not the bar`() {
        val full = overlay()
        val d = drag(full)
        d.dragBy(-300f)
        assertEquals(0.3f, full.progress, 0.001f)
        assertEquals(0f, d.down, 0f)
        assertFalse(d.letGo())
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

    @Test fun `closing it also closes a player that was caught as it started to open`() = runBlocking(clock) {
        val full = overlay()
        val opening = launch { full.go(true) }
        while (full.progress == 0f) { yield(); now += 4_000_000L; clock.sendFrame(now); yield() }
        assertTrue("only just started: ${full.progress}", full.progress < 0.1f)
        val d = drag(full)
        d.dragBy(180f)
        opening.join()
        assertTrue(d.letGo())
        assertFalse(full.open)
        assertEquals(0f, full.progress, 0f)
    }

    @Test fun `pulling it up and flicking it back down in one go doesn't close the player`() {
        val full = overlay()
        val d = drag(full)
        d.dragBy(-500f)
        d.dragBy(525f)
        assertEquals(0f, d.down, 0f)
        assertFalse(d.letGo(velocity = 3000f))
        assertEquals(0f, full.progress, 0f)
    }

    @Test fun `a short pull up and a flick back down doesn't close the player either`() {
        val full = overlay().apply { height = 2197f }
        val d = drag(full).apply { bar = 168f }
        d.dragBy(-90f)
        d.dragBy(120f)
        assertEquals(0f, d.down, 0f)
        assertFalse(d.letGo(velocity = 3000f))
        assertEquals(0f, full.progress, 0f)
    }

    @Test fun `a few pixels up before the flick down still close it`() {
        val full = overlay().apply { height = 2197f }
        val d = drag(full).apply { bar = 168f }
        d.dragBy(-20f)
        d.dragBy(60f)
        assertTrue(d.letGo(velocity = 3000f))
    }

    @Test fun `catching the player on its way back down doesn't close it`() {
        val full = overlay()
        val d = drag(full)
        d.dragBy(-80f)
        d.grab()
        d.dragBy(120f)
        assertEquals(0f, d.down, 0f)
        assertFalse(d.letGo(velocity = 3000f))
    }

    @Test fun `pulling the open player down stops at the bar`() {
        val full = overlay(open = true)
        val d = drag(full)
        d.dragBy(1500f)
        assertEquals(0f, d.down, 0f)
        assertFalse(d.letGo(velocity = 900f))
        assertFalse(full.open)
    }

    @Test fun `it also stops at the bar in a window that's hardly taller than the bar`() {
        val full = overlay(open = true).apply { height = 40f }
        val d = MiniPlayerDrag(full).apply { height = 100f; bar = 100f; grab() }
        d.dragBy(150f)
        assertEquals(0f, d.down, 0f)
        assertFalse(d.letGo(velocity = 900f))
        assertFalse(full.open)
    }

    @Test fun `a finger that jerks back as it lets go still opens it`() {
        for (i in 1..200) {
            val full = overlay().apply { height = 2197f }
            val d = drag(full)
            for (dy in listOf(-300f - i * 1.37f, -400f - i * 0.31f, i * 0.073f)) d.dragBy(dy)
            assertEquals("$i: the bar stays where it is", 0f, d.down, 0f)
            assertFalse("$i", d.letGo(velocity = -806f))
            assertEquals("$i", 1f, full.progress, 0f)
        }
    }

    @Test fun `a finger that wavers on its way down leaves the player closed`() {
        for (i in 1..200) {
            val full = overlay().apply { height = 2197f }
            val d = drag(full)
            for (dy in listOf(60f + i * 0.13f, -i * 0.07f, 5f)) d.dragBy(dy)
            assertEquals("$i: the player stays closed", 0f, full.progress, 0f)
            assertTrue("$i", d.letGo())
        }
    }

    @Test fun `opening it while the bar slides back leaves nothing half way`() = runBlocking(clock) {
        val full = overlay()
        val d = drag(full)
        d.dragBy(40f)
        val back = launch { d.stop(0f, flick = 400f) }
        val opening = launch { full.go(true) }
        while (full.progress < 0.1f) { yield(); now += 4_000_000L; clock.sendFrame(now); yield() }
        assertTrue("still sliding: ${d.down}", d.down > 0f)
        d.grab()
        d.dragBy(5f)
        back.join()
        opening.join()
        assertFalse(d.letGo(velocity = -900f))
        assertEquals(1f, full.progress, 0f)
        assertEquals(0f, d.down, 0f)
    }

    /** The open player with its lyrics page, and a finger that has just started to drag. */
    private fun page(lyrics: PlayerOverlayState, full: PlayerOverlayState = overlay(open = true), on: Boolean = true) =
        MiniPlayerDrag(full, lyrics).apply { height = 100f; bar = 100f; hasLyrics = on; grab() }

    @Test fun `swiping up in the open player opens the lyrics`() {
        val full = overlay(open = true)
        val lyrics = overlay()
        val d = page(lyrics, full)
        d.dragBy(-300f)
        assertEquals(0.3f, lyrics.progress, 0.001f)
        assertFalse(d.letGo())
        assertTrue(lyrics.open)
        assertEquals(1f, lyrics.progress, 0f)
        assertEquals(1f, full.progress, 0f)
    }

    @Test fun `swiping down closes only the lyrics, however far it goes`() {
        val full = overlay(open = true)
        val lyrics = overlay(open = true)
        val d = page(lyrics, full)
        d.dragBy(1500f)
        d.dragBy(200f)
        assertFalse(d.letGo(velocity = 3000f))
        assertEquals(0f, lyrics.progress, 0f)
        assertEquals(1f, full.progress, 0f)
        assertTrue(full.open)
        d.grab()
        d.dragBy(600f)
        assertFalse(d.letGo())
        assertFalse("the next one closes the player", full.open)
    }

    @Test fun `a swipe up that turns around doesn't pull the player down`() {
        val full = overlay(open = true)
        val lyrics = overlay()
        val d = page(lyrics, full)
        d.dragBy(-100f)
        d.dragBy(600f)
        assertFalse(d.letGo(velocity = 900f))
        assertEquals(1f, full.progress, 0f)
        assertFalse(lyrics.open)
    }

    @Test fun `a swipe down that turns around doesn't open the lyrics`() {
        val full = overlay(open = true)
        val lyrics = overlay()
        val d = page(lyrics, full)
        d.dragBy(100f)
        d.dragBy(-600f)
        assertFalse(d.letGo(velocity = -900f))
        assertEquals(1f, full.progress, 0f)
        assertEquals(0f, lyrics.progress, 0f)
    }

    @Test fun `opening the player in one long swipe stops at the player`() {
        val full = overlay()
        val lyrics = overlay()
        val d = page(lyrics, full)
        d.dragBy(-900f)
        d.dragBy(-900f)
        assertFalse(d.letGo(velocity = -900f))
        assertTrue(full.open)
        assertEquals(0f, lyrics.progress, 0f)
    }

    @Test fun `nothing happens with the lyrics turned off`() {
        val full = overlay(open = true)
        val lyrics = overlay()
        val d = page(lyrics, full, on = false)
        d.dragBy(-600f)
        assertFalse(d.letGo(velocity = -900f))
        assertEquals(0f, lyrics.progress, 0f)
        assertEquals(1f, full.progress, 0f)
    }

    @Test fun `catching the player while it closes with its lyrics moves the player`() {
        val full = overlay(open = true).apply { dragBy(200f) }
        val lyrics = overlay(open = true)
        val d = page(lyrics, full)
        d.dragBy(-100f)
        assertEquals(0.9f, full.progress, 0.001f)
        assertEquals(1f, lyrics.progress, 0f)
    }

    @Test fun `the speed is the finger's, and nothing once it rests`() {
        val speed = DragSpeed(100)
        for (i in 1..20) speed.add(-50f, 100L + i * 10)
        assertEquals(-5000f, speed.at(305), 1f)
        assertEquals(0f, speed.at(400), 0f)
    }

    @Test fun `the speed is right when the events come in uneven bunches`() {
        assertEquals("all at once", -6250f, DragSpeed(0).apply { add(-750f, 120) }.at(120), 1f)
        assertEquals(-6250f, DragSpeed(0).apply { add(-100f, 16); add(-25f, 20); add(-625f, 120) }.at(120), 1f)
        assertEquals("no time at all", 0f, DragSpeed(0).apply { add(-750f, 0) }.at(0), 0f)
    }

    @Test fun `only the last part of a drag counts for the speed`() {
        val speed = DragSpeed(0)
        for (i in 1..50) speed.add(-20f, i * 10L)
        for (i in 51..61) speed.add(5f, i * 10L)
        assertEquals(500f, speed.at(612), 1f)
    }
}
