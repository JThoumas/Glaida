package app.glaida.data.db

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class DestinationDaoTest {
    private lateinit var db: AppDatabase
    private val dao get() = db.destinations()

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After fun close() = db.close()

    private suspend fun add(name: String, order: Int? = null) =
        dao.insert(Destination(name = name, path = "/s/$name", sortOrder = order ?: dao.nextOrder()))

    private suspend fun names() = dao.getAll().map { it.name }

    private fun item(title: String, destinationId: Long?) = HistoryItem(
        title = title, url = "u", thumbnail = null, filePath = "/s/$title", destinationName = "n",
        isAudio = true, sizeBytes = 0, createdAt = 0, destinationId = destinationId,
    )

    @Test fun `a duplicate path is ignored and keeps the original row`() = runTest {
        val id = add("Music")
        assertEquals(-1L, dao.insert(Destination(name = "Other name", path = "/s/Music")))
        assertEquals(listOf("Music"), names())
        assertEquals(id, dao.findByPath("/s/Music")?.id)
    }

    @Test fun `move reorders and renumbers`() = runTest {
        val a = add("a"); add("b"); val c = add("c")
        dao.move(c, -2)
        assertEquals(listOf("c", "a", "b"), names())
        assertEquals(listOf(0, 1, 2), dao.getAll().map { it.sortOrder })
        dao.move(a, 1)
        assertEquals(listOf("c", "b", "a"), names())
    }

    @Test fun `move past either end does nothing`() = runTest {
        val a = add("a"); val b = add("b")
        dao.move(a, -1)
        dao.move(b, 1)
        dao.move(999, 1)
        assertEquals(listOf("a", "b"), names())
    }

    @Test fun `move fixes tied sort orders`() = runTest {
        add("a", 0); add("b", 0); val c = add("c", 0)
        dao.move(c, -1)
        assertEquals(listOf("a", "c", "b"), names())
        assertEquals(listOf(0, 1, 2), dao.getAll().map { it.sortOrder })
    }

    @Test fun `remove keeps history but unlinks it`() = runTest {
        val keep = add("keep"); val gone = add("gone")
        db.history().insert(item("x", gone))
        db.history().insert(item("y", keep))
        dao.remove(dao.get(gone)!!)

        assertNull(dao.get(gone))
        assertEquals(emptyList<HistoryItem>(), db.history().forDestination(gone))
        assertEquals(listOf("y"), db.history().forDestination(keep).map { it.title })
        assertEquals(2, db.history().observeAll().first().size)
    }

    @Test fun `updateDir rewrites only paths inside the moved folder`() = runTest {
        val h = db.history()
        listOf("/s/M_x/List/1.m4a", "/s/M_x/a.m4a", "/s/M_xy/b.m4a", "/s/M_x", "/s/Mzx/c.m4a").forEach {
            h.insert(item("t", null).copy(filePath = it))
        }
        h.updateDir("/s/M_x", "/t/New")
        assertEquals(
            listOf("/s/M_x", "/s/M_xy/b.m4a", "/s/Mzx/c.m4a", "/t/New/List/1.m4a", "/t/New/a.m4a"),
            h.observeAll().first().map { it.filePath }.sortedBy { it },
        )
    }

    @Test fun `nextOrder starts at 0 and follows the max`() = runTest {
        assertEquals(0, dao.nextOrder())
        add("a", 5)
        assertEquals(6, dao.nextOrder())
    }

    @Test fun `reorder puts folders in the given order and unknown ones last`() = runTest {
        val a = add("a"); val b = add("b"); val c = add("c"); add("new")
        dao.reorder(listOf(c, 999, a, b))
        assertEquals(listOf("c", "a", "b", "new"), names())
        assertEquals(listOf(0, 1, 2, 3), dao.getAll().map { it.sortOrder })
    }

    @Test fun `rename changes only the names`() = runTest {
        val a = add("a"); add("b"); val c = add("c")
        dao.rename(mapOf(a to "Car 1", c to "Car 2"))
        assertEquals(listOf("Car 1" to "/s/a", "b" to "/s/b", "Car 2" to "/s/c"), dao.getAll().map { it.name to it.path })
    }

    @Test fun `history is deleted by id and by file`() = runTest {
        val history = db.history()
        val ids = List(2000) { history.insert(item("$it", null)) }
        history.insert(item("keep", null))
        history.deleteAll(ids.take(1000))
        history.deleteFiles(List(1999) { "/s/$it" })
        assertEquals(listOf("1999", "keep"), history.observeAll().first().map { it.title }.sorted())
    }

    @Test fun `a folder's own order starts as it is on the screen, and is kept for the next time`() = runTest {
        val orders = db.orders()
        val a = add("a"); val b = add("b")
        val names = listOf("It's \"b\", 1.mp3", "ä, [c].m4a")
        orders.activate(a, names)
        orders.activate(b, listOf("x"))
        assertEquals(listOf(FolderOrder(a, true, names), FolderOrder(b, true, listOf("x"))), orders.getAll())

        orders.update(FolderOrder(a, true, names.reversed()))
        orders.setActive(a, false)
        assertEquals(FolderOrder(a, false, names.reversed()), orders.getAll().first())
        orders.activate(a, listOf("another", "order"))
        assertEquals(FolderOrder(a, true, names.reversed()), orders.getAll().first())
    }

    @Test fun `removing a folder removes its own order, and a late change doesn't bring it back`() = runTest {
        val orders = db.orders()
        val a = add("a"); val b = add("b")
        orders.activate(a, listOf("1")); orders.activate(b, listOf("2"))
        dao.remove(dao.get(a)!!)
        orders.update(FolderOrder(a, true, listOf("3")))
        assertEquals(listOf(b), orders.getAll().map { it.destinationId })
    }
}
