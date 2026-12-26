package app.glaida.data.db

import android.app.Application
import androidx.room.Room
import app.glaida.data.FolderMove
import app.glaida.data.Folders
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PlayDaoTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java).allowMainThreadQueries().build()
    private val dao = db.plays()

    @After fun close() = db.close()

    private suspend fun all() = dao.observeAll().first()

    @Test fun `a file played again has one entry with the last time and how often`() = runTest {
        dao.save("/m/a.mp3", 1); dao.save("/m/b.mp3", 2); dao.save("/m/a.mp3", 3)
        assertEquals(listOf(Play("/m/a.mp3", 3, 2), Play("/m/b.mp3", 2, 1)), all())
        assertEquals(Play("/m/a.mp3", 3, 2), dao.observe("/m/a.mp3").first())
        assertEquals(null, dao.observe("/m/c.mp3").first())
    }

    @Test fun `a moved file keeps its count, one in a moved folder too`() = runTest {
        repeat(3) { dao.save("/m/a.mp3", it.toLong()) }; repeat(2) { dao.save("/m/Sub/b.mp3", it.toLong()) }
        Folders.relinkHistory(db, listOf(FolderMove.Move("/m/a.mp3", "/n/a.mp3", false), FolderMove.Move("/m/Sub", "/n/Sub", true)))
        assertEquals(mapOf("/n/a.mp3" to 3, "/n/Sub/b.mp3" to 2), all().associate { it.path to it.count })
    }

    @Test fun `entries follow their files, also onto one that was played before`() = runTest {
        listOf("/m/a.mp3", "/m/Sub/b.mp3", "/m/Subway/c.mp3", "/n/a.mp3").forEachIndexed { i, p -> dao.save(p, i.toLong()) }
        Folders.relinkHistory(db, listOf(FolderMove.Move("/m/a.mp3", "/n/a.mp3", false), FolderMove.Move("/m/Sub", "/n/Sub", true)))
        assertEquals(setOf("/n/a.mp3", "/n/Sub/b.mp3", "/m/Subway/c.mp3"), all().map { it.path }.toSet())
    }

    @Test fun `many can be deleted at once`() = runTest {
        val paths = (1..2000).map { "/m/$it.mp3" }
        paths.forEach { dao.save(it, 1) }
        dao.deleteFiles(paths.drop(1))
        assertEquals(listOf("/m/1.mp3"), all().map { it.path })
    }
}
