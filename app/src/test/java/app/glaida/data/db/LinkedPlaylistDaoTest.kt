package app.glaida.data.db

import android.app.Application
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import app.glaida.data.Folders
import app.glaida.data.SettingsRepository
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

    @Test fun `linking the same playlist again updates it and keeps its id and sync time`() = runTest {
        val first = dao.save(1, "u", "Old", "{1}")
        dao.setSynced(first.id, "Old", 99)
        val again = dao.save(1, "u", "New", "{2}")
        assertEquals(LinkedPlaylist(first.id, 1, "u", "New", "{2}", 99), again)
        assertEquals(listOf(again), dao.forDestination(1))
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
