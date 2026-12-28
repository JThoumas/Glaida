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

    private val bar = Rect(16f, 8f, 60f, 52f)
    private val inPlayer = Rect(100f, 300f, 900f, 1100f)
    private val onPage = Rect(24f, 84f, 72f, 132f)

    private fun assertRect(expected: Rect, actual: Rect) {
        listOf(expected.left to actual.left, expected.top to actual.top, expected.right to actual.right, expected.bottom to actual.bottom)
            .forEach { (e, a) -> assertEquals("$expected and $actual", e, a, 0.01f) }
    }

    @Test fun `the cover goes from the bar to the player, and from there to the lyrics`() {
        fun at(panel: Float, lyrics: Float) = coverAt(bar, inPlayer, onPage, panel, lyrics)
        assertRect(bar, at(0f, 0f))
        assertRect(Rect(58f, 154f, 480f, 576f), at(0.5f, 0f))
        assertRect(inPlayer, at(1f, 0f))
        assertRect(Rect(62f, 192f, 486f, 616f), at(1f, 0.5f))
        assertRect(onPage, at(1f, 1f))
    }

    @Test fun `closing the player with its lyrics open brings the cover from there to the bar`() {
        assertRect(Rect(20f, 46f, 66f, 92f), coverAt(bar, inPlayer, onPage, 0.5f, 1f))
        assertRect(bar, coverAt(bar, inPlayer, onPage, 0f, 1f))
        // The player isn't placed yet after a rotation.
        assertRect(onPage, coverAt(bar, Rect.Zero, onPage, 1f, 0.9f))
        assertRect(inPlayer, coverAt(bar, inPlayer, Rect.Zero, 1f, 0.1f))
    }

    @Test fun `the cover flies only between its places`() {
        fun flying(panel: Float, lyrics: Float, loaded: Boolean = true, bare: Boolean = false): Boolean {
            fun state(progress: Float) = PlayerOverlayState(false).apply { height = 1000f; dragBy(-1000f * progress) }
            return CoverFlight(state(panel), state(lyrics)).also { it.loaded = loaded; it.bare = bare }.flying
        }
        assertEquals(listOf(false, true, false), listOf(0f, 0.5f, 1f).map { flying(it, 0f) })
        assertEquals(listOf(true, false), listOf(0.5f, 1f).map { flying(1f, it) })
        assertEquals("closing with the lyrics open", true, flying(0.5f, 1f))
        assertEquals("still loading", false, flying(1f, 0.5f, loaded = false))
        // Without a cover there's nothing in the bar to grow, but the player and its lyrics both have a place for it.
        assertEquals(listOf(false, true, false), listOf(0f, 0.5f, 1f).map { flying(1f, it, loaded = false, bare = true) })
        assertEquals(false, flying(0.5f, 0f, loaded = false, bare = true))
    }

    @Test fun `the title of the player and the one of the lyrics are in the same place all the way`() {
        val player = NamePlace(Rect(24f, 1200f, 1000f, 1260f), 24f)
        val page = NamePlace(Rect(84f, 88f, 900f, 128f), 16f)
        for (p in listOf(0f, 0.3f, 0.5f, 1f)) {
            val a = player.towards(page, p)
            val b = page.towards(player, 1f - p)
            assertEquals("$p", player.at.left + a.dx, page.at.left + b.dx, 0.01f)
            assertEquals("$p", player.at.top + a.dy, page.at.top + b.dy, 0.01f)
            assertEquals("$p", player.size * a.scale, page.size * b.scale, 0.01f)
        }
        assertEquals(NameShift(0f, 0f, 1f), player.towards(page, 0f))
        assertEquals("nowhere to go yet", NameShift(0f, 0f, 1f), player.towards(NamePlace.None, 0.5f))
    }

    @Test fun `the title stays below a high cover, and is beside it at the end`() {
        val cover = Rect(24f, 100f, 1056f, 1132f)
        val small = Rect(24f, 80f, 200f, 256f)
        val from = Rect(24f, 1200f, 1056f, 1300f)
        val to = Rect(240f, 100f, 900f, 200f)
        fun top(p: Float) = from.top + (to.top - from.top) * p + nameDrop(from, to, cover, coverAt(cover, cover, small, 1f, p), p, gap = 30f)
        assertEquals(1200f, top(0f), 0.01f)
        assertEquals(100f, top(1f), 0.01f)
        for (p in listOf(0.2f, 0.5f, 0.8f)) assertTrue("$p", top(p) >= coverAt(cover, cover, small, 1f, p).bottom + 29.9f)
        val way = (0..100).map { top(it / 100f) }
        assertTrue("always upwards", way.zipWithNext().all { (a, b) -> b <= a })
    }
}
