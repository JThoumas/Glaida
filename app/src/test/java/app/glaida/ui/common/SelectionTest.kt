package app.glaida.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionTest {
    @Test fun `it ends when the last item is deselected`() {
        val s = Selection<Long>()
        s.toggle(1); s.toggle(2); s.toggle(1)
        assertTrue(s.active)
        s.toggle(2)
        assertFalse(s.active)
    }

    @Test fun `select all selects what is shown and then nothing`() {
        val s = Selection(listOf(1L))
        s.toggleAll(listOf(1, 2, 3))
        assertEquals(setOf(1L, 2L, 3L), s.keys)
        s.toggleAll(listOf(1, 2, 3))
        assertFalse(s.active)
    }

    @Test fun `items that are no longer shown are dropped`() {
        val s = Selection(listOf(1L, 2L, 3L))
        s.keep(listOf(2, 4))
        assertEquals(setOf(2L), s.keys)
    }
}
