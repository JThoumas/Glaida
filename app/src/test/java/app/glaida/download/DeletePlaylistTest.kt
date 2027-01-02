package app.glaida.download

import android.app.Application
import androidx.room.Room
import app.glaida.data.MediaDelete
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

    private suspend fun history(link: LinkedPlaylist, vararg files: File) = db.history().insertAll(
        files.map {
            HistoryItem(title = "", url = link.url, thumbnail = null, filePath = it.path, destinationName = "", isAudio = true, sizeBytes = 0, createdAt = 0)
        },
    )

    /** What is left in the folder. */
    private fun left() = tmp.root.walkTopDown().filter { it.isFile }.map { it.relativeTo(tmp.root).path }.sorted().toList()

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
        history(link, moved, File(tmp.root, "gone.m4a"))
        assertEquals(listOf("a.m4a"), paths(link))
    }

    @Test fun `songs inside a folder of another saved folder stay too`() = runBlocking(Dispatchers.IO) {
        val folder = folder()
        folder("Best")
        file("a.m4a")
        val link = link(folder, "One", false, "a", "b")
        history(link, file("Best/Album/b.m4a"), file("Sorted/c.m4a"))
        assertEquals("one in a folder that isn't saved on its own goes", listOf("Sorted/c.m4a", "a.m4a"), paths(link))
    }

    @Test fun `its songs are deleted, and then the link`() = runBlocking(Dispatchers.IO) {
        val folder = folder()
        listOf("a.m4a", "b.m4a", "shared.m4a", "own.m4a").forEach(::file)
        val link = link(folder, "One", false, "a", "b", "shared")
        link(folder, "Two", false, "shared")
        var linked = false
        manager.deleteWith(link) { files ->
            linked = db.playlists().get(link.id) != null
            MediaDelete.run(files)
        }
        assertEquals(listOf("own.m4a", "shared.m4a"), left())
        assertTrue("if it's interrupted, it can be done again", linked)
        assertEquals(listOf("Two"), db.playlists().forDestination(folder).map { it.title })
    }

    @Test fun `what a canceled sync made goes, unless another playlist has it too`() = runBlocking(Dispatchers.IO) {
        val folder = folder()
        val made = listOf("new.m4a", "shared.m4a").map(::file)
        val link = link(folder, "One", false)
        link(folder, "Two", false, "shared")
        assertEquals(listOf("new.m4a"), manager.filesOf(link, made).files.map { it.name })
    }

    @Test fun `a song that another playlist's sync has just found stays`() = runBlocking(Dispatchers.IO) {
        val folder = folder()
        listOf("a.m4a", "b.m4a").forEach(::file)
        val (one, two) = link(folder, "One", false, "a", "b") to link(folder, "Two", false)
        manager.syncNames[two.id] = mapOf("youtube b" to "b.m4a")
        assertEquals(listOf("a.m4a"), paths(one))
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
        // It reads the settings on a thread of their own.
        while (manager.tasks.value.single().status == TaskStatus.Queued) {
            testScheduler.runCurrent()
            Thread.sleep(1)
        }
        assertEquals(TaskStatus.Running, manager.tasks.value.single().status)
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
