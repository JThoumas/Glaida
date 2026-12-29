package app.glaida.data.db

import android.app.Application
import androidx.room.Room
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
@Config(sdk = [34], application = Application::class)
class HistoryDaoTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java).allowMainThreadQueries().build()
    private val dao = db.history()

    @After fun close() = db.close()

    @Test fun `each file was saved when it was downloaded last`() = runTest {
        listOf("/m/a.mp3" to 1L, "/m/a.mp3" to 5L, "/m/b.mp3" to 3L, null to 9L)
            .forEach { (path, at) -> dao.insert(HistoryItem(title = "t", url = "u", thumbnail = null, filePath = path, destinationName = "", isAudio = true, sizeBytes = 1, createdAt = at)) }
        assertEquals(setOf(SavedAt("/m/a.mp3", 5), SavedAt("/m/b.mp3", 3)), dao.savedAt().toSet())
    }

    @Test fun `the latest are the first of all`() = runTest {
        // Songs of a playlist can have been saved in the same moment.
        listOf(1L, 5L, 5L, 2L, 5L, 9L, 5L, 5L, 3L).forEachIndexed { i, at ->
            dao.insert(HistoryItem(title = "$i", url = "u", thumbnail = null, filePath = "/m/$i.mp3", destinationName = "", isAudio = true, sizeBytes = 1, createdAt = at))
        }
        assertEquals(dao.observeAll().first().take(5), dao.observeLatest(5).first())
        assertEquals(9, dao.observeLatest(20).first().size)
    }
}
