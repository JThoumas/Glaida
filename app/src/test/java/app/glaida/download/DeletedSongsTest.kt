package app.glaida.download

import android.app.Application
import app.glaida.data.UiText
import app.glaida.data.english
import app.glaida.download.ExistingSongs.SavedFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class DeletedSongsTest {
    @get:Rule val temp = TemporaryFolder()

    private fun song(id: String, title: String, sec: Long = 200, index: Int = 1) = PlaylistEntry(index, title, sec, "youtube $id")
    private fun file(name: String, sec: Long = 200, title: String? = null) = SavedFile(File("/Music/$name"), title, null, sec * 1000)

    private val red = song("red", "Red Car", 200, 1)
    private val blue = song("blue", "Blue Boat", 180, 2)
    private val new = song("new", "Green Plane", 220, 3)
    private val playlist = listOf(red, blue, new)
    private val archive = setOf("youtube red", "youtube blue")

    private fun deleted(files: List<SavedFile>, songs: List<PlaylistEntry> = playlist, keys: Set<String> = archive) =
        ExistingSongs.missing(PlaylistSync.saved(songs, keys), songs, files).map { it.title }

    // --- which songs count as deleted ---

    @Test fun `a song without a file is deleted, and one that was never downloaded isn't`() {
        assertEquals(listOf("Blue Boat"), deleted(listOf(file("Red Car.m4a"))))
        assertEquals(listOf("Red Car", "Blue Boat"), deleted(emptyList()))
        assertEquals(emptyList<String>(), deleted(listOf(file("Red Car.m4a"), file("Blue Boat.m4a", 180))))
    }

    @Test fun `a renamed file is still there if its tags or its id tell`() {
        assertEquals(emptyList<String>(), deleted(listOf(file("Red Car.m4a"), file("track 2.m4a", 180, title = "Blue Boat"))))
        val long = song("jNQXAC9IVRw", "Me at the zoo", 19)
        assertEquals(emptyList<String>(), deleted(listOf(file("Something [jNQXAC9IVRw].mp3", 300)), listOf(long), setOf("youtube jNQXAC9IVRw")))
    }

    @Test fun `a near match counts as there`() =
        assertEquals(emptyList<String>(), deleted(listOf(file("Red Car.m4a"), file("Blue Boat (Remix).m4a", 181))))

    @Test fun `the same name counts as there, however long the file is`() {
        // SponsorBlock can cut out minutes.
        assertEquals(emptyList<String>(), deleted(listOf(file("Red Car.m4a", 90), file("Blue Boat.m4a", 0))))
    }

    @Test fun `two songs with the same title share one file`() {
        val twice = listOf(red, song("red2", "Red Car", 260, 4))
        val keys = setOf("youtube red", "youtube red2")
        assertEquals(emptyList<String>(), deleted(listOf(file("Red Car.m4a")), twice, keys))
        // Also when only the id tells which file it is.
        assertEquals(emptyList<String>(), deleted(listOf(file("Old name [red].m4a")), twice, keys))
        assertEquals(2, deleted(emptyList(), twice, keys).size)
    }

    @Test fun `private, deleted and untitled videos are left out, and one listed twice counts once`() {
        val songs = listOf(red, red.copy(index = 5), song("p", "[Private video]"), song("d", "[Deleted video]"), song("u", PlaylistEntry.untitled(7), index = 7))
        assertEquals(listOf("Red Car"), deleted(emptyList(), songs, songs.mapNotNull { it.archiveKey }.toSet()))
    }

    // --- where it looks ---

    @Test fun `it looks in subfolders of earlier names, but not in other saved folders`() {
        val root = temp.root
        val dirs = listOf("Old name", "Podcasts", "youtube", "youtube/Older name").map { File(root, it).apply { mkdirs() } }
        val others = setOf(dirs[1].path, root.path)
        assertEquals(setOf(root, dirs[0], dirs[2], dirs[3]), ExistingSongs.dirsEver(root, "New name", setOf("youtube"), true, others).toSet())
        assertEquals(setOf(root, dirs[2]), ExistingSongs.dirsEver(root, "New name", setOf("youtube"), false, others).toSet())
        // From before the subfolder was turned off.
        assertEquals(setOf(root, dirs[0], dirs[2]), ExistingSongs.dirsEver(root, "Old Name", setOf("youtube"), false, others).toSet())
        assertEquals(setOf(root, dirs[2]), ExistingSongs.dirsEver(root, "Podcasts", setOf("youtube"), false, others).toSet())
    }

    // --- downloading them again ---

    @Test fun `the archive forgets only the chosen songs, and the next plan has them`() {
        val left = PlaylistSync.forget("youtube red\r\n\nyoutube blue\n", setOf("youtube blue", "youtube other"))
        assertEquals("youtube red\n", left)
        assertTrue(blue in PlaylistSync.plan(playlist, PlaylistSync.parseArchive(left)).new)
        assertEquals("", PlaylistSync.forget("youtube red\n", setOf("youtube red")))
    }

    @Test fun `the archive file changes completely or not at all`() {
        val file = temp.newFile("1.txt").apply { writeText("youtube red\nyoutube blue\n") }
        PlaylistSync.forget(file, setOf("youtube blue"))
        assertEquals("youtube red\n", file.readText())
        assertEquals(listOf("1.txt"), temp.root.list()?.toList())
        // Something in the way of the new file.
        File(temp.root, "1.txt.new/x").mkdirs()
        assertThrows(IOException::class.java) { PlaylistSync.forget(file, setOf("youtube red")) }
        assertEquals("youtube red\n", file.readText())
        // A playlist that was never synced has none, and gets none.
        val none = File(temp.root, "2.txt")
        PlaylistSync.forget(none, setOf("youtube red"))
        assertFalse(none.exists())
    }

    // --- what a sync says ---

    @Test fun `the result says how many are deleted`() {
        val done = PlaylistSync.Outcome.UpToDate(UiText.Plain("Up to date"))
        assertEquals("Up to date", PlaylistSync.line(done, 0, 0).english())
        assertEquals("Up to date · 5 deleted", PlaylistSync.line(done, 0, 5).english())
        assertEquals("Up to date · 5 deleted · new lyrics for 3", PlaylistSync.line(done, 0, 5, 3).english())
        assertEquals("2 new songs · 3 already in the folder · 1 deleted", PlaylistSync.line(PlaylistSync.Outcome.Synced(UiText.Plain("2 new songs")), 3, 1).english())
    }
}
