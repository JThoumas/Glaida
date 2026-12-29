package app.glaida.ui.player

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerOverlayStateTest {
    private val clock = BroadcastFrameClock()
    private var now = 0L

    private suspend fun frames(n: Int) = repeat(n) {
        yield()
        now += 16_000_000L
        clock.sendFrame(now)
        yield()
    }

    @Test fun `a drag takes over from the opening animation`() = runBlocking(clock) {
        val state = PlayerOverlayState(false).apply { height = 1000f }
        val opening = launch { state.go(true) }
        frames(5)
        assertTrue("still on its way: ${state.progress}", state.progress > 0f && state.progress < 1f)

        val before = state.progress
        state.dragBy(10f)
        frames(5)
        assertEquals(before - 0.01f, state.progress, 0.0001f)
        opening.join()
    }

    @Test fun `it still settles after a drag`() = runBlocking(clock) {
        val state = PlayerOverlayState(true).apply { height = 1000f }
        state.dragBy(400f)
        val closing = launch { state.settle(0f, flick = 400f) }
        frames(200)
        closing.join()
        assertEquals(0f, state.progress, 0f)
    }

    @Test fun `a list that pulls a closing player all the way up leaves it open`() = runBlocking(clock) {
        val state = PlayerOverlayState(true).apply { height = 1000f }
        val closing = launch { state.go(false) }
        frames(5)
        val scroll = playerScroll(state, flick = 400f)
        scroll.onPreScroll(Offset(0f, -1000f), NestedScrollSource.UserInput)
        assertTrue(state.settled)

        val fling = launch { assertEquals("the list keeps its flick", Velocity.Zero, scroll.onPreFling(Velocity(0f, 900f))) }
        frames(200)
        fling.join()
        closing.join()
        assertTrue(state.open)
        assertEquals(1f, state.progress, 0f)
    }

    @Test fun `the list gets the part of a drag that the player has no room for`() {
        val state = PlayerOverlayState(true).apply { height = 1000f }
        val scroll = playerScroll(state, flick = 400f)
        val down = scroll.onPostScroll(Offset.Zero, Offset(0f, 100f), NestedScrollSource.UserInput)
        assertEquals(100f, down.y, 0.01f)
        val up = scroll.onPreScroll(Offset(0f, -250f), NestedScrollSource.UserInput)
        assertEquals(-100f, up.y, 0.01f)
        assertTrue(state.settled)
    }

    @Test fun `a list in the open player hands its swipe up to the lyrics, and takes it back`() = runBlocking(clock) {
        val lyrics = PlayerOverlayState(false).apply { height = 1000f }
        val scroll = lyricsScroll(lyrics, flick = 400f) { true }
        assertEquals("the list goes first", Offset.Zero, scroll.onPreScroll(Offset(0f, -300f), NestedScrollSource.UserInput))
        scroll.onPostScroll(Offset.Zero, Offset(0f, -300f), NestedScrollSource.UserInput)
        assertEquals(0.3f, lyrics.progress, 0.001f)
        assertEquals("nothing is left for the player", 500f, scroll.onPreScroll(Offset(0f, 500f), NestedScrollSource.UserInput).y, 0f)
        assertEquals(0f, lyrics.progress, 0f)
        assertEquals("still the same swipe", 100f, scroll.onPreScroll(Offset(0f, 100f), NestedScrollSource.UserInput).y, 0f)
        val fling = launch { assertEquals(Velocity(0f, 900f), scroll.onPreFling(Velocity(0f, 900f))) }
        frames(200)
        fling.join()
        assertEquals("the next one is the list's again", Offset.Zero, scroll.onPreScroll(Offset(0f, 100f), NestedScrollSource.UserInput))
    }

    @Test fun `a list doesn't open lyrics that are turned off, or by a swipe down`() {
        val lyrics = PlayerOverlayState(false).apply { height = 1000f }
        lyricsScroll(lyrics, flick = 400f) { false }.onPostScroll(Offset.Zero, Offset(0f, -300f), NestedScrollSource.UserInput)
        lyricsScroll(lyrics, flick = 400f) { true }.onPostScroll(Offset.Zero, Offset(0f, 300f), NestedScrollSource.UserInput)
        assertEquals(0f, lyrics.progress, 0f)
    }
}
