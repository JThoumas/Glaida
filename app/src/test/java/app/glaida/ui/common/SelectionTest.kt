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

    @Test fun `a drag selects the items on its way and lets go of them on the way back`() {
        val s = Selection(listOf(7L))
        s.hold(3)
        s.dragTo(5, all)
        assertEquals(setOf(3L, 4L, 5L, 7L), s.keys)
        s.dragTo(4, all)
        assertEquals(setOf(3L, 4L, 7L), s.keys)
        s.dragTo(1, all)
        assertEquals(setOf(1L, 2L, 3L, 7L), s.keys)
    }

    @Test fun `a drag keeps what was selected before when it passes it`() {
        val s = Selection(listOf(4L))
        s.hold(3)
        s.dragTo(6, all)
        s.dragTo(3, all)
        assertEquals(setOf(3L, 4L), s.keys)
    }

    @Test fun `a drag from a selected item deselects`() {
        val s = Selection(listOf(2L, 3L, 4L, 6L))
        s.hold(3)
        s.dragTo(5, all)
        assertEquals(setOf(2L, 6L), s.keys)
        s.dragTo(3, all)
        assertEquals(setOf(2L, 4L, 6L), s.keys)
    }

    @Test fun `a drag does nothing without a long press, or once it is over`() {
        val s = Selection(listOf(1L))
        s.dragTo(3, all)
        assertEquals(setOf(1L), s.keys)
        s.hold(2)
        s.release()
        s.dragTo(5, all)
        assertEquals(setOf(1L, 2L), s.keys)
        s.hold(3)
        s.clear()
        s.dragTo(5, all)
        assertFalse(s.active)
    }

    @Test fun `a drag does not bring back an item that is gone`() {
        val s = Selection(listOf(1L, 2L))
        s.hold(4)
        s.keep(all - 2)
        s.dragTo(5, all - 2)
        assertEquals(setOf(1L, 4L, 5L), s.keys)
    }

    private val all = (1L..8L).toList()
}
