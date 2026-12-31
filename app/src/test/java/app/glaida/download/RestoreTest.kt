package app.glaida.download

import android.app.Application
import androidx.room.Room
import app.glaida.data.SettingsRepository
import app.glaida.data.db.AppDatabase
import app.glaida.data.db.LinkedPlaylist
import app.glaida.data.english
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * Downloading deleted songs again, up to the point where yt-dlp would start. Without storage access it stops there. In newer versions
 * of Android, Robolectric has no storage whose access could be checked.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class RestoreTest {
    private val context = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val manager = DownloadManager(context, SettingsRepository(context), db)

    @After fun close() = db.close()

    private suspend fun link(): LinkedPlaylist {
        val options = DownloadOptions(
            type = "audio", destinationId = 1, destinationName = "Music", destinationPath = "/none", playlistSubfolder = false,
            saveThumbnail = false, embedThumbnail = false, sponsorBlock = false, subtitles = false, videoQuality = "",
            audioFormat = "", audioConvert = "", audioQuality = "", downloadPlaylist = true,
        )
        return db.playlists().save(1, "u", "Songs", options.toJson())
    }

    private fun archive(link: LinkedPlaylist) = Files.playlistArchive(context, link.id)

    private suspend fun ended() = withTimeout(10_000) { manager.tasks.first { l -> l.isNotEmpty() && l.none { it.active } }.single() }

    @Test fun `the songs leave the archive before the sync starts`() = runBlocking(Dispatchers.IO) {
        val link = link()
        archive(link).writeText("youtube red\nyoutube blue\n")
        assertTrue(manager.restore(link, setOf("youtube red")))
        val task = ended()
        assertTrue("${task.error}", task.error?.english().orEmpty().contains("storage access"))
        assertEquals("youtube blue\n", archive(link).readText())
        assertEquals("a retry must not forget them again", emptySet<String>(), task.again)
    }

    @Test fun `if the archive can't be changed the download fails, and a retry tries again`() = runBlocking(Dispatchers.IO) {
        val link = link()
        archive(link).writeText("youtube red\n")
        val inTheWay = File(archive(link).path + ".new/x").apply { mkdirs() }
        assertTrue(manager.restore(link, setOf("youtube red")))
        val task = ended()
        assertEquals(TaskStatus.Failed, task.status)
        assertTrue("${task.error}", task.error?.english().orEmpty().startsWith("Couldn't prepare"))
        assertEquals("youtube red\n", archive(link).readText())

        inTheWay.parentFile!!.deleteRecursively()
        manager.retry(task.id)
        assertTrue(ended().error?.english().orEmpty().contains("storage access"))
        assertEquals("", archive(link).readText())
    }

    @Test fun `it starts only once at a time, and unlinking leaves no archive`() = runTest {
        // Its downloads only go on while this test waits for something.
        val manager = DownloadManager(context, SettingsRepository(context), db, StandardTestDispatcher(testScheduler))
        val link = link()
        archive(link).writeText("youtube red\n")
        assertTrue(manager.restore(link, setOf("youtube red")))
        assertFalse(manager.restore(link, setOf("youtube red")))
        assertEquals(1, manager.tasks.value.size)

        manager.unlink(link)
        assertTrue(manager.tasks.value.isEmpty())
        testScheduler.advanceUntilIdle()
        assertFalse(archive(link).exists())
        assertFalse(File(archive(link).path + ".new").exists())
    }

    @Test fun `unfinished downloads are only cleared while nothing downloads`() = runTest {
        val manager = DownloadManager(context, SettingsRepository(context), db, StandardTestDispatcher(testScheduler))
        var cleared = 0
        assertTrue(manager.whenIdle { cleared++ })
        assertTrue(manager.restore(link(), emptySet()))
        assertFalse(manager.whenIdle { cleared++ })

        manager.cancelAll()
        assertTrue(manager.tasks.value.none { it.active })
        assertFalse("it's still stopping", manager.whenIdle { cleared++ })
        testScheduler.advanceUntilIdle()
        assertTrue(manager.whenIdle { cleared++ })
        assertEquals(2, cleared)
    }
}
