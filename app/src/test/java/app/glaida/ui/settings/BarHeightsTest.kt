package app.glaida.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class BarHeightsTest {
    @Test fun `parts share the height by size`() = assertEquals(listOf(75f, 25f), barHeights(listOf(300, 100), 100f, 4f))

    @Test fun `a small part can still be seen, and the bar stays as high`() {
        val heights = barHeights(listOf(50_000_000_000, 1, 2_000_000_000), 100f, 4f)
        assertEquals(4f, heights[1])
        assertEquals(4f, heights[2])
        assertEquals(100f, heights.sum(), 0.01f)
    }

    @Test fun `there's no part or no room`() {
        assertEquals(emptyList<Float>(), barHeights(emptyList(), 100f, 4f))
        assertEquals(listOf(3f, 3f), barHeights(listOf(1, 100), 6f, 4f))
    }
}
