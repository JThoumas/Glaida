package app.glaida.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayQueueTest {
    private val folder = listOf("b1", "b2", "b3")
    private val all = listOf("a1", "a2", "b1", "b2", "b3", "c1")

    /** Does to a list what PlayerConnection does to the player, and returns it with the current song's new place. */
    private fun apply(current: List<String>, index: Int, target: List<String>): Pair<List<String>, Int> {
        val c = PlayQueue.change(current, index, target)
        assert(index in c.keep) { "the current song was removed" }
        return (c.before + current.slice(c.keep) + c.after) to (c.before.size + index - c.keep.first)
    }

    @Test fun `all folders follow each other in order, each file once`() {
        assertEquals(listOf("a1", "b1", "b2"), PlayQueue.allFolders(listOf(listOf("a1", "b1"), emptyList(), listOf("b1", "b2"))))
    }

    @Test fun `widening to all folders keeps the whole folder in place`() {
        val c = PlayQueue.change(folder, 1, all)
        assertEquals(PlayQueue.Change(0..2, listOf("a1", "a2"), listOf("c1")), c)
        assertEquals(all to 3, apply(folder, 1, all))
    }

    @Test fun `narrowing to the folder only removes`() {
        assertEquals(PlayQueue.Change(2..4, emptyList(), emptyList()), PlayQueue.change(all, 4, folder))
        assertEquals(folder to 2, apply(all, 4, folder))
    }

    @Test fun `the same queue isn't touched`() {
        assertEquals(PlayQueue.Change(0..2, emptyList(), emptyList()), PlayQueue.change(folder, 0, folder))
    }

    @Test fun `files added and removed since it was queued`() {
        val now = listOf("a1", "b0", "b2", "b3", "b4")
        for (i in 1..2) assertEquals(now to i + 1, apply(folder, i, now))
    }

    @Test fun `a new order, from every song including the first`() {
        val now = listOf("b3", "b1", "b2")
        assertEquals(now to 1, apply(folder, 0, now))
        assertEquals(now to 2, apply(folder, 1, now))
        assertEquals(now to 0, apply(folder, 2, now))
    }

    @Test fun `a song whose file is gone stays, in front`() {
        assertEquals(listOf("b1", "a1", "c1") to 0, apply(folder, 0, listOf("a1", "c1")))
        assertEquals(listOf("b1") to 0, apply(folder, 0, emptyList()))
    }
}
