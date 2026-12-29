package app.glaida.data.db

import android.app.Application
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import app.glaida.data.Folders
import app.glaida.data.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class LinkedPlaylistDaoTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val dao = db.playlists()

    @After fun close() = db.close()

    @Test fun `linking the same playlist again updates it and keeps its id, sync time, songs and place`() = runTest {
        val songs = listOf(LinkedSong("youtube a", "It's \"A\".m4a"), LinkedSong("youtube b", "B [1].m4a"))
        val first = dao.save(1, "u", "Old", "{1}")
        dao.setSynced(first.id, "Old", 99, songs)
        val again = dao.save(1, "u", "New", "{2}")
        assertEquals(LinkedPlaylist(first.id, 1, "u", "New", "{2}", 99, 0, songs), again)
        assertEquals(listOf(again), dao.forDestination(1))
    }

    @Test fun `a sync that didn't get through only saves the songs`() = runTest {
        val link = dao.save(1, "u", "t", "{}")
        dao.setSynced(link.id, "t", 99, emptyList())
        val songs = listOf(LinkedSong("youtube a", "A.m4a"))
        dao.setSongs(link.id, songs)
        assertEquals(link.copy(lastSyncedAt = 99, songs = songs), dao.get(link.id))
    }

    @Test fun `changing the options keeps what a sync has saved meanwhile`() = runTest {
        val link = dao.save(1, "u", "t", "{1}")
        val songs = listOf(LinkedSong("youtube a", "A.m4a"))
        dao.setSynced(link.id, "New", 99, songs)
        dao.setOptions(link.id, "{2}")
        assertEquals(link.copy(title = "New", options = "{2}", lastSyncedAt = 99, songs = songs), dao.get(link.id))
    }

    @Test fun `playlists are put in order in one folder, and a new one goes last`() = runTest {
        val (a, b, c) = listOf("a", "b", "c").map { dao.save(1, it, it, "{}").id }
        val other = listOf("x", "y").map { dao.save(2, it, it, "{}").id }
        dao.reorder(1, listOf(c, a, b))
        assertEquals(listOf(c, a, b), dao.forDestination(1).map { it.id })
        assertEquals(listOf(c, a, b), dao.observeFor(1).first().map { it.id })
        assertEquals(other, dao.forDestination(2).map { it.id })

        val d = dao.save(1, "d", "d", "{}").id
        // One that was linked during the drag isn't in the list.
        dao.reorder(1, listOf(b, c, a))
        assertEquals(listOf(b, c, a, d), dao.forDestination(1).map { it.id })
        dao.delete(c)
        assertEquals(listOf(b, a, d), dao.getAll().filter { it.destinationId == 1L }.map { it.id })
    }

    @Test fun `one playlist can be linked to two folders, but once to each`() {
        runTest {
            assertTrue(dao.save(1, "u", "t", "{}").id != dao.save(2, "u", "t", "{}").id)
        }
        assertThrows(SQLiteConstraintException::class.java) {
            runTest { dao.insert(LinkedPlaylist(destinationId = 1, url = "u", title = "t", options = "{}")) }
        }
    }

    @Test fun `ids are not reused, so a new link never gets an old archive`() = runTest {
        val old = dao.save(1, "u", "t", "{}").id
        dao.delete(old)
        assertTrue(dao.save(1, "u", "t", "{}").id > old)
    }

    @Test fun `removing a folder removes its links and archives only`() = runTest {
        val folder = Destination(name = "A", path = "/a").let { it.copy(id = db.destinations().insert(it)) }
        val mine = dao.save(folder.id, "u", "t", "{}")
        val other = dao.save(folder.id + 1, "u", "t", "{}")
        fun archive(id: Long) = File(tmp.root, "$id.txt")
        listOf(mine, other).forEach { archive(it.id).writeText("youtube a") }

        Folders.remove(db, SettingsRepository(context), folder, ::archive)

        assertNull(dao.get(mine.id))
        assertFalse(archive(mine.id).exists())
        assertEquals(other, dao.get(other.id))
        assertTrue(archive(other.id).exists())
    }
}
