package app.glaida.ui.player

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSimple
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerPanelTest {
    @Test fun `full screen goes to the top, a sheet leaves a tenth or at least the status bar`() {
        assertEquals(0, panelTop(1080, 2400, statusBar = 80, sheet = false))
        assertEquals(240, panelTop(1080, 2400, statusBar = 80, sheet = true))
        assertEquals(300, panelTop(1080, 2400, statusBar = 300, sheet = true))
        assertEquals("on its side", 60, panelTop(2400, 1080, statusBar = 60, sheet = true))
    }

    @Test fun `the bar is gone before the player shows`() {
        assertEquals(0f, part(0f, 0.3f, 0.8f), 0f)
        assertEquals(1f, part(1f, 0.3f, 0.8f), 0f)
        assertEquals(1f, part(CoverFlight.BAR_GONE, 0f, CoverFlight.BAR_GONE), 0f)
        assertEquals(0f, part(CoverFlight.BAR_GONE, 0.3f, 0.8f), 0f)
        assertEquals(0.5f, part(0.55f, 0.3f, 0.8f), 0.001f)
    }

    @Test fun `a cover fills its place in its own proportions`() {
        assertEquals(Rect(0f, 100f, 400f, 300f), fit(Rect(0f, 0f, 400f, 400f), 2f))
        assertEquals(Rect(100f, 0f, 300f, 400f), fit(Rect(0f, 0f, 400f, 400f), 0.5f))
        assertEquals(Rect(50f, 20f, 150f, 120f), fit(Rect(0f, 20f, 200f, 120f), 1f))
    }

    @Test fun `the picture never leaves its place`() {
        val slot = Rect(24f, 60f, 1056f, 900f)
        for (aspect in listOf(0.3f, 0.56f, 1f, 1.78f, 4f)) fit(slot, aspect).let {
            assertTrue("$aspect: $it", it.left >= slot.left - 0.01f && it.right <= slot.right + 0.01f && it.top >= slot.top - 0.01f && it.bottom <= slot.bottom + 0.01f)
        }
    }

    @Test fun `a sheet has four equal corners, which Android can clip itself, and the lower two are below its edge`() {
        val outline = SheetShape(28.dp).createOutline(Size(1080f, 2160f), LayoutDirection.Ltr, Density(2f)) as Outline.Rounded
        assertTrue(outline.roundRect.isSimple)
        assertEquals(56f, outline.roundRect.topLeftCornerRadius.x, 0f)
        assertEquals(2160f + 56f, outline.roundRect.bottom, 0f)
    }
}
