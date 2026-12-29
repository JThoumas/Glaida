package app.glaida.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeveralFoldersTest {
    private val music = Target(1, "Music", "/m", playlistSubfolder = false)
    private val podcasts = Target(2, "Podcasts", "/p", playlistSubfolder = false)
    private val mixes = Target(3, "Mixes", "/x", playlistSubfolder = true)
    private val options = DownloadOptions(
        type = "audio", destinationId = 9, destinationName = "Old", destinationPath = "/old", playlistSubfolder = false,
        saveThumbnail = false, embedThumbnail = false, sponsorBlock = false, subtitles = false, videoQuality = "best",
        audioFormat = "m4a", audioConvert = "", audioQuality = "", downloadPlaylist = true,
    )

    private fun task(vararg files: String, status: TaskStatus = TaskStatus.Done, to: List<Target> = listOf(music, podcasts)) =
        TaskState(url = "u", title = "t", thumbnail = null, status = status, files = files.toList(), options = options.savedTo(to))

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
        assertTrue(both.isIn(music)); assertTrue(both.isIn(podcasts)); assertFalse(both.isIn(mixes))
        val one = listOf(both).without(setOf("/m/A.m4a")).single()
        assertFalse(one.isIn(music)); assertTrue(one.isIn(podcasts))
        assertEquals(emptyList<TaskState>(), listOf(one).without(setOf("/p/A.m4a")))
    }

    @Test fun `the card is in all folders while it's active or has no files`() {
        assertTrue(task("/m/A.m4a", status = TaskStatus.Running).isIn(podcasts))
        assertTrue(task(status = TaskStatus.Failed).isIn(podcasts))
    }

    @Test fun `with one folder the card stays there, also if the song was moved`() = assertTrue(task("/x/A.m4a", to = listOf(music)).isIn(music))

    @Test fun `the notification names the folders that got it`() {
        assertEquals("Saved to Music, Podcasts", summary(listOf(task("/m/A.m4a", "/p/A.m4a")))!!.title)
        val s = summary(listOf(task("/m/A.m4a").copy(line = "Saved · couldn't copy to Podcasts")))!!
        assertEquals("Saved to Music", s.title)
        assertEquals("t\nSaved · couldn't copy to Podcasts", s.details)
    }

    @Test fun `says what became of songs that the first folder had`() {
        val all = listOf("Music", "Podcasts", "Car")
        assertEquals("Already in Music", alreadyText(listOf("Music"), emptySet(), emptySet(), false))
        assertEquals("Already in Music, some items failed", alreadyText(listOf("Music"), emptySet(), emptySet(), true))
        assertEquals("Already in Music, Podcasts, Car", alreadyText(all, emptySet(), emptySet(), false))
        assertEquals("Already in Music, Car · copied to Podcasts", alreadyText(all, setOf("Podcasts"), emptySet(), false))
        assertEquals("Already in Music, Podcasts", alreadyText(all, emptySet(), setOf("Car"), false))
    }
}
