package app.glaida.ui.common

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DragSelectTest {
    // Two rows of two, with space around each, and one more below.
    private val grid = listOf(
        Place("a", 10f, 100f, 50f), Place("b", 110f, 200f, 50f), Place("c", 10f, 100f, 150f), Place("d", 110f, 200f, 150f), Place("e", 10f, 100f, 250f),
    )

    @Test fun `the item under the finger is found`() {
        assertEquals("a", grid.nearest(Offset(50f, 60f)))
        assertEquals("d", grid.nearest(Offset(150f, 200f)))
    }

    @Test fun `next to the items it is the closest one`() {
        assertEquals("b", grid.nearest(Offset(107f, 60f)))
        assertEquals("c", grid.nearest(Offset(0f, 240f)))
        assertEquals("e", grid.nearest(Offset(190f, 900f)))
        assertEquals("b", grid.nearest(Offset(190f, 0f)))
        assertNull(emptyList<Place<String>>().nearest(Offset.Zero))
    }

    @Test fun `the list scrolls near its ends, faster closer to them`() {
        assertEquals(0f, edgeSpeed(500f, 1000f, 100f), 0f)
        assertEquals(-0.5f, edgeSpeed(50f, 1000f, 100f), 0.001f)
        assertEquals(0.5f, edgeSpeed(950f, 1000f, 100f), 0.001f)
        assertEquals(1f, edgeSpeed(1200f, 1000f, 100f), 0f)
        assertEquals(-1f, edgeSpeed(-20f, 1000f, 100f), 0f)
    }

    @Test fun `a low list still has a middle that does not scroll`() {
        assertEquals(0f, edgeSpeed(100f, 200f, 150f), 0f)
        assertEquals(0f, edgeSpeed(0f, 0f, 100f), 0f)
    }
}
