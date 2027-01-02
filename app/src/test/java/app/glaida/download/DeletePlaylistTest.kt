package app.glaida.download

import android.app.Application
import androidx.room.Room
import app.glaida.data.SettingsRepository
import app.glaida.data.db.AppDatabase
import app.glaida.data.db.Destination
import app.glaida.data.db.HistoryItem
import app.glaida.data.db.LinkedPlaylist
import app.glaida.data.db.LinkedSong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Which files a linked playlist is deleted with, from real folders and a database. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class DeletePlaylistTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val manager = DownloadManager(context, SettingsRepository(context), db)

    @After fun close() = db.close()

    private fun file(path: String) = File(tmp.root, path).apply { parentFile!!.mkdirs(); writeText("x") }

    private suspend fun folder(path: String = ""): Long =
        db.destinations().insert(Destination(name = "Music", path = File(tmp.root, path).path.removeSuffix("/")))

    private suspend fun link(folder: Long, title: String, subfolder: Boolean, vararg songs: String): LinkedPlaylist {
        val options = DownloadOptions(
            type = "audio", destinationId = folder, destinationName = "Music", destinationPath = tmp.root.path, playlistSubfolder = subfolder,
            saveThumbnail = false, embedThumbnail = false, sponsorBlock = false, subtitles = false, videoQuality = "",
            audioFormat = "", audioConvert = "", audioQuality = "", downloadPlaylist = true,
        )
        val link = db.playlists().save(folder, "url of $title", title, options.toJson())
        db.playlists().setSongs(link.id, songs.map { LinkedSong("youtube $it", "$it.m4a") })
        return db.playlists().get(link.id)!!
    }

    private suspend fun paths(link: LinkedPlaylist) = manager.filesOf(link).files.map { it.relativeTo(tmp.root).path }.sorted()

    @Test fun `each playlist has the files of its own subfolder`() = runBlocking(Dispatchers.IO) {
        val folder = folder()
        listOf("One/a.m4a", "Two/a.m4a", "a.m4a", "One/own.m4a").forEach(::file)
        val one = link(folder, "One", true, "a")
        val two = link(folder, "Two", true, "a")
        assertEquals(listOf("One/a.m4a"), paths(one))
        assertEquals(listOf("Two/a.m4a"), paths(two))
    }

    @Test fun `songs that were moved to another saved folder stay`() = runBlocking(Dispatchers.IO) {
        val folder = folder()
        folder("Best")
        val moved = file("Best/b.m4a")
        listOf("a.m4a", "gone.m4a").forEach(::file)
        File(tmp.root, "gone.m4a").delete()
        val link = link(folder, "One", false, "a", "b")
        db.history().insertAll(
            listOf(moved.path, File(tmp.root, "gone.m4a").path).map {
                HistoryItem(title = "", url = link.url, thumbnail = null, filePath = it, destinationName = "", isAudio = true, sizeBytes = 0, createdAt = 0)
            },
        )
        assertEquals(listOf("a.m4a"), paths(link))
    }

    @Test fun `what the folder had when it was linked stays`() = runBlocking(Dispatchers.IO) {
        listOf("a.m4a", "b.m4a").forEach(::file)
        val link = link(folder(), "One", false, "a", "b")
        Files.playlistArchive(context, link.id).writeText("youtube a\n" + PlaylistSync.linesForExisting(listOf("youtube b")))
        assertEquals(listOf("a.m4a"), paths(link))
        assertEquals(1, manager.filesOf(link).staying)
    }

    @Test fun `a running sync has stopped before anything is deleted`() = runTest {
        // Its downloads only go on while this test waits for something.
        val manager = DownloadManager(context, SettingsRepository(context), db, StandardTestDispatcher(testScheduler))
        val link = link(folder(), "One", false, "a")
        manager.sync(link)
        assertTrue(manager.tasks.value.single().active)
        manager.stopSync(link)
        assertTrue(manager.tasks.value.isEmpty())
        assertTrue("nothing of it runs any more", manager.whenIdle {})
        assertFalse("the link is only removed afterwards", db.playlists().get(link.id) == null)
    }

    @Test fun `unlinking drops what its sync didn't finish`() = runBlocking(Dispatchers.IO) {
        val folder = folder()
        val (one, two) = listOf("One", "Two").map { link(folder, it, false) }
        val (gone, kept) = listOf(one, two).map { l ->
            File(Files.playlistTemp(context, l.id), "x/a.mp3.part").apply { parentFile!!.mkdirs(); writeText("x") }
        }
        manager.unlink(one)
        assertFalse(gone.exists())
        assertTrue(kept.exists())
        manager.removeFolder(db.destinations().getAll().single())
        assertFalse(kept.exists())
    }
}
