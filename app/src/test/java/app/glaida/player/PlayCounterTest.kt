package app.glaida.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayCounterTest {
    @Test fun `only a song that plays for a while counts`() = runTest {
        val played = mutableListOf<String>()
        val counter = PlayCounter(backgroundScope) { played += it }
        counter.update("skipped", true); advanceTimeBy(PlayCounter.AFTER_MS - 1)
        counter.update("paused", true); advanceTimeBy(1000)
        counter.update("paused", false); advanceTimeBy(60_000)
        counter.update(null, false); advanceTimeBy(60_000)
        assertEquals(emptyList<String>(), played)
        counter.update("heard", true); advanceTimeBy(PlayCounter.AFTER_MS + 1)
        assertEquals(listOf("heard"), played)
        // Playing on isn't a second time. Starting again is.
        advanceTimeBy(60_000)
        assertEquals(listOf("heard"), played)
        counter.update("heard", true); advanceTimeBy(PlayCounter.AFTER_MS + 1)
        assertEquals(listOf("heard", "heard"), played)
    }
}
