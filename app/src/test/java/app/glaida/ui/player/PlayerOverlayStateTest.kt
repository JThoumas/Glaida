package app.glaida.ui.player

import androidx.compose.runtime.BroadcastFrameClock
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
}
