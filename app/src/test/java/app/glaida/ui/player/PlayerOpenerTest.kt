package app.glaida.ui.player

import app.glaida.player.NowPlaying
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerOpenerTest {
    private val now = MutableStateFlow(NowPlaying(connected = true))
    private var opened = 0
    private val started = mutableListOf<String>()

    private fun TestScope.opener() = PlayerOpener(now, backgroundScope) { opened++ }

    @Test fun `with nothing playing, it waits for the song`() = runTest {
        opener().open("/a") { started += "/a" }
        runCurrent()
        assertEquals(listOf("/a"), started)
        assertEquals("an empty player would close again", 0, opened)
        now.value = NowPlaying("/a", connected = true)
        runCurrent()
        assertEquals(1, opened)
    }

    @Test fun `the current song doesn't start over, also when it's paused`() = runTest {
        now.value = NowPlaying("/a", isPlaying = false, connected = true)
        opener().open("/a") { started += "/a" }
        runCurrent()
        assertEquals(emptyList<String>(), started)
        assertEquals(1, opened)
    }

    @Test fun `a song that never plays doesn't open it, not even later`() = runTest {
        now.value = NowPlaying("/b", connected = true)
        opener().open("/a") {}
        testScheduler.advanceTimeBy(10_000)
        now.value = NowPlaying("/a", connected = true)
        runCurrent()
        assertEquals(0, opened)
    }

    @Test fun `it opens all the way, also when the next song that's tapped doesn't play`() = runTest {
        now.value = NowPlaying("/a", connected = true)
        val opener = PlayerOpener(now, backgroundScope) { delay(300); opened++ }
        opener.open("/a") {}
        testScheduler.advanceTimeBy(100)
        opener.open("/b") {}
        testScheduler.advanceTimeBy(5000)
        assertEquals(1, opened)
    }

    @Test fun `only the last tap counts`() = runTest {
        val opener = opener()
        opener.open("/a") { started += "/a" }
        opener.open("/b") { started += "/b" }
        now.value = NowPlaying("/a", connected = true)
        runCurrent()
        assertEquals(0, opened)
        now.value = NowPlaying("/b", connected = true)
        runCurrent()
        assertEquals(1, opened)
        assertEquals(listOf("/a", "/b"), started)
    }
}
