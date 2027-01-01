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

    @Test fun `the tapped song starts, also if others are gone`() {
        val there = listOf(true, false, false, true, true, false)
        assertEquals(listOf(0, 1, 1, 1, 2, 2), there.indices.map { PlayQueue.startAmong(there, it) })
        assertEquals(0, PlayQueue.startAmong(listOf(false, false), 1))
        assertEquals(0, PlayQueue.startAmong(emptyList(), 0))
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

    @Test fun `songs added by hand stay behind the song they follow`() {
        val now = listOf("b1", "x", "b2", "b3", "y")
        assertEquals(listOf("a1", "a2", "b1", "x", "b2", "b3", "y", "c1"), PlayQueue.withAdded(now, setOf("x", "y"), all))
        assertEquals(now, PlayQueue.withAdded(listOf("a1", "a2", "b1", "x", "b2", "b3", "y", "c1"), setOf("x", "y"), folder))
    }

    @Test fun `songs added by hand behind another folder's stay too`() =
        assertEquals(listOf("b1", "b2", "b3", "x"), PlayQueue.withAdded(listOf("b1", "b2", "b3", "c1", "x"), setOf("x"), folder))

    @Test fun `a song of the folder that was added by hand isn't there twice`() {
        assertEquals(listOf("b1", "b3", "b2"), PlayQueue.withAdded(listOf("b1", "b3", "b2"), setOf("b3"), folder))
        assertEquals(folder, PlayQueue.withAdded(folder, emptySet(), folder))
    }

    @Test fun `a song added by hand keeps playing when the mode changes`() {
        val now = listOf("b1", "x", "b2", "b3")
        assertEquals(listOf("a1", "a2", "b1", "x", "b2", "b3", "c1") to 3, apply(now, 1, PlayQueue.withAdded(now, setOf("x"), all)))
    }

    @Test fun `the queue's folder is that of the closest song that wasn't added`() {
        assertEquals("b1", PlayQueue.folderSong(listOf("a1", "b1", "x", "c1"), setOf("x"), 2))
        assertEquals("c1", PlayQueue.folderSong(listOf("x", "y", "c1"), setOf("x", "y"), 0))
        assertEquals(null, PlayQueue.folderSong(listOf("x", "y"), setOf("x", "y"), 1))
    }

    @Test fun `with shuffle, songs keep their turn and new ones are still to come`() = repeat(20) {
        val order = PlayQueue.reshuffle(listOf("b3", "b1", "gone", "b2", "b4"), "b1", listOf("b1", "b2", "new", "b3", "b4"))
        assertEquals(listOf("b3", "b1"), order.take(2))
        assertEquals(listOf("b2", "b4"), order.drop(2) - "new")
        assertEquals(5, order.size)
    }

    @Test fun `next and last hold in a shuffled order`() {
        val order = listOf("b3", "b1", "x", "b2")
        assertEquals(listOf("b3", "x", "y", "b1", "b2"), PlayQueue.arrange(order, "b3", listOf("x", "y"), emptyList()))
        assertEquals(listOf("b3", "b1", "b2", "x"), PlayQueue.arrange(order, "b1", emptyList(), listOf("x")))
        assertEquals(listOf("x", "y") to listOf("z"), PlayQueue.handPlaced(listOf("b1", "x", "y", "b2", "z"), "b1", setOf("x", "y", "z")))
        assertEquals(listOf("x") to emptyList<String>(), PlayQueue.handPlaced(listOf("b1", "x"), "b1", setOf("x")))
    }
}
