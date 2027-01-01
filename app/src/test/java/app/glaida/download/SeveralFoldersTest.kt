package app.glaida.download

import android.app.Application
import app.glaida.data.UiText
import app.glaida.data.english
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SeveralFoldersTest {
    private val music = Target(1, "Music", "/m", playlistSubfolder = false)
    private val podcasts = Target(2, "Podcasts", "/p", playlistSubfolder = false)
    private val mixes = Target(3, "Mixes", "/x", playlistSubfolder = true)
    private val all = listOf(music, podcasts, mixes)
    private val options = DownloadOptions(
        type = "audio", destinationId = 9, destinationName = "Old", destinationPath = "/old", playlistSubfolder = false,
        saveThumbnail = false, embedThumbnail = false, sponsorBlock = false, subtitles = false, videoQuality = "best",
        audioFormat = "m4a", audioConvert = "", audioQuality = "", downloadPlaylist = true,
    )

    private fun task(vararg files: String, status: TaskStatus = TaskStatus.Done, to: List<Target> = listOf(music, podcasts)) =
        TaskState(url = "u", title = "t", thumbnail = null, status = status, files = files.toList(), created = files.toList(), options = options.savedTo(to))

    @Test fun `options keep all folders as json, and those from before have one`() {
        val o = options.savedTo(listOf(music, podcasts))
        assertEquals(o, DownloadOptions.fromJson(o.toJson()))
        assertTrue("alsoTo" !in options.toJson())
        assertEquals(listOf("Old"), DownloadOptions.fromJson(options.toJson())!!.folders.map { it.name })
    }

    @Test fun `a folder with subfolders for playlists comes first`() {
        assertEquals(listOf(mixes, music, podcasts), options.savedTo(listOf(music, mixes, podcasts)).folders)
        assertEquals(listOf(podcasts, music), options.savedTo(listOf(podcasts, music)).folders)
    }

    @Test fun `each folder is linked with its own options`() {
        val each = options.savedTo(listOf(music, mixes)).perFolder()
        assertEquals(listOf(listOf(mixes), listOf(music)), each.map { it.folders })
        assertEquals(listOf(true, false), each.map { it.playlistSubfolder })
    }

    @Test fun `the card is in each folder that still has a file of it`() {
        val both = task("/m/A.m4a", "/p/A.m4a")
        assertTrue(both.isIn(music.id, all)); assertTrue(both.isIn(podcasts.id, all)); assertFalse(both.isIn(mixes.id, all))
        val one = listOf(both).without(setOf("/m/A.m4a")).single()
        assertFalse(one.isIn(music.id, all)); assertTrue(one.isIn(podcasts.id, all))
        assertEquals(emptyList<TaskState>(), listOf(one).without(setOf("/p/A.m4a")))
    }

    @Test fun `a copy in a folder inside the other is only in that one`() {
        val inner = Target(4, "Inner", "/m/Inner", playlistSubfolder = false)
        val both = task("/m/A.m4a", "/M/inner/A.m4a", to = listOf(music, inner))
        assertEquals("Music, Inner", both.savedTo.english())
        assertEquals("Music, Inner", both.deletesFrom(all + inner)?.english())
        assertTrue(both.isIn(1, all + inner)); assertTrue(both.isIn(4, all + inner))
        val one = listOf(both).without(setOf("/m/A.m4a")).single()
        assertFalse(one.isIn(1, all + inner)); assertTrue(one.isIn(4, all + inner))
    }

    @Test fun `a folder that was moved with its files keeps the card`() {
        val t = listOf(task("/m/A.m4a", "/p/A.m4a")).moved(mapOf("/p/A.m4a" to "/q/A.m4a")).single()
        assertTrue(t.isIn(2, listOf(music, podcasts.copy(path = "/q"))))
    }

    @Test fun `the question names the folders that the files to delete are in now`() {
        val both = task("/m/A.m4a", "/p/A.m4a")
        assertEquals("Music, Shows", both.deletesFrom(listOf(music, podcasts.copy(name = "Shows"), mixes))?.english())
        // It was in the first one already.
        assertEquals("Podcasts", both.copy(created = listOf("/p/A.m4a")).deletesFrom(all)?.english())
        // Moved to a folder that the download wasn't meant for.
        assertEquals("Music, Mixes", listOf(both).moved(mapOf("/p/A.m4a" to "/x/A.m4a")).single().deletesFrom(all)?.english())
        // Naming only one of them would hide that the other is deleted too.
        assertNull(both.deletesFrom(listOf(music)))
    }

    @Test fun `the card is in all folders while it's active or has no files`() {
        assertTrue(task("/m/A.m4a", status = TaskStatus.Running).isIn(podcasts.id, all))
        assertTrue(task(status = TaskStatus.Failed).isIn(podcasts.id, all))
    }

    @Test fun `with one folder the card stays there, also if the song was moved`() = assertTrue(task("/x/A.m4a", to = listOf(music)).isIn(music.id, all))

    @Test fun `the notification names the folders that got it`() {
        assertEquals("Saved to Music, Podcasts", summary(listOf(task("/m/A.m4a", "/p/A.m4a")))!!.title.english())
        val s = summary(listOf(task("/m/A.m4a").copy(line = UiText.Plain("Saved · couldn't copy to Podcasts"))))!!
        assertEquals("Saved to Music", s.title.english())
        assertEquals("t\nSaved · couldn't copy to Podcasts", s.details.english())
    }

    private val inPodcasts = listOf("/p/A.m4a", "/p/A.jpg").map(::File)

    @Test fun `the history gets an entry for each folder with the name of the folder`() {
        val t = task("/m/A.m4a", "/p/A.m4a").copy(thumbnail = "cover")
        val all = historyItems(t, t.options, music, listOf(File("/m/A.m4a")), 5) + historyItems(t, t.options, podcasts, inPodcasts, 6)
        assertEquals(listOf("/m/A.m4a", "/p/A.m4a"), all.map { it.filePath })
        assertEquals(listOf<Long?>(1, 2), all.map { it.destinationId })
        assertEquals(listOf("Music", "Podcasts"), all.map { it.destinationName })
        assertEquals(listOf(5L, 6L), all.map { it.createdAt })
        // One song has the title and cover of the download in every folder.
        assertEquals(listOf("t", "t"), all.map { it.title })
        assertEquals(listOf<String?>("cover", "cover"), all.map { it.thumbnail })
    }

    @Test fun `each song of a playlist has the name of its file in the history`() {
        val t = task().copy(thumbnail = "cover", isPlaylist = true)
        assertEquals(listOf("A", "B"), historyItems(t, t.options, podcasts, listOf(File("/p/A.m4a"), File("/p/B.m4a")), 5).map { it.title })
        // Also when only one of them is new in this folder.
        assertEquals(listOf("A" to null), historyItems(t, t.options, podcasts, inPodcasts, 5).map { it.title to it.thumbnail })
    }

    @Test fun `a file of several has its own name in the history even if it's added alone`() {
        val t = task().copy(thumbnail = "cover")
        assertEquals(listOf("A" to null), historyItems(t, t.options, podcasts, listOf(File("/p/A.m4a")), 5, several = true).map { it.title to it.thumbnail })
    }

    @Test fun `the history lists songs and not their covers`() {
        assertEquals(listOf(File("/p/A.m4a")), historyFiles(inPodcasts))
        assertEquals(listOf(File("/p/A.jpg")), historyFiles(listOf(File("/p/A.jpg"), File("/p/B.jpg"))))
    }

    @Test fun `a folder that isn't saved has no id in the history`() =
        assertNull(historyItems(task(), options, music.copy(id = 0), listOf(File("/m/A.m4a")), 5).single().destinationId)

    @Test fun `says what became of songs that the first folder had`() {
        val names = listOf("Music", "Podcasts", "Car")
        assertEquals("Already in Music", alreadyText(listOf("Music"), emptySet(), emptySet(), false).english())
        assertEquals("Already in Music, some items failed", alreadyText(listOf("Music"), emptySet(), emptySet(), true).english())
        assertEquals("Already in Music, Podcasts, Car", alreadyText(names, emptySet(), emptySet(), false).english())
        assertEquals("Already in Music, Car · copied to Podcasts", alreadyText(names, setOf("Podcasts"), emptySet(), false).english())
        assertEquals("Already in Music, Podcasts", alreadyText(names, emptySet(), setOf("Car"), false).english())
    }
}
