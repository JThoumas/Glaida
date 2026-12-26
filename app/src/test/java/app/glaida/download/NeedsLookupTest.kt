package app.glaida.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NeedsLookupTest {
    private val o = DownloadOptions(
        type = "audio", destinationId = 1, destinationName = "Music", destinationPath = "/none", playlistSubfolder = true,
        saveThumbnail = false, embedThumbnail = false, sponsorBlock = false, subtitles = false, videoQuality = "",
        audioFormat = "", audioConvert = "", audioQuality = "", downloadPlaylist = true,
    )
    private val list = "https://www.youtube.com/playlist?list=PLx"
    private fun task(url: String = list, isPlaylist: Boolean = false, lookedUp: Boolean = false) =
        TaskState(url = url, title = "", thumbnail = null, options = o, isPlaylist = isPlaylist, lookedUp = lookedUp)

    @Test fun `only when a playlist would be saved in another way`() {
        assertTrue(needsLookup(task(), o, indexPrefix = false))
        assertTrue(needsLookup(task(), o.copy(playlistSubfolder = false), indexPrefix = true))
        assertFalse(needsLookup(task(), o.copy(playlistSubfolder = false), indexPrefix = false))
        assertFalse(needsLookup(task(), o.copy(downloadPlaylist = false), indexPrefix = true))
        assertFalse(needsLookup(task(), o.copy(type = "command"), indexPrefix = true))
    }

    @Test fun `not when it's known already`() {
        assertFalse(needsLookup(task(lookedUp = true), o, indexPrefix = true))
        assertFalse(needsLookup(task(isPlaylist = true), o, indexPrefix = true))
        assertFalse(needsLookup(task("https://youtu.be/jNQXAC9IVRw"), o, indexPrefix = true))
    }

    @Test fun `a link that may bring several files`() {
        fun may(url: String = list, o: DownloadOptions = this.o, isPlaylist: Boolean = false, lookedUp: Boolean = false) =
            mayBePlaylist(url, o, isPlaylist, lookedUp)
        val video = "https://www.youtube.com/watch?v=jNQXAC9IVRw"
        assertTrue(may())
        assertTrue(may("$video&list=PLx"))
        assertTrue(may("https://soundcloud.com/a/b"))
        assertTrue(may(isPlaylist = true, lookedUp = true))
        assertTrue(may(o = o.copy(playlistSubfolder = false)))
        assertFalse(may(video))
        assertFalse(may(lookedUp = true))
        assertFalse(may(o = o.copy(downloadPlaylist = false)))
        assertFalse(may(o = o.copy(type = "command")))
        assertFalse(may(o = o.copy(type = "command"), isPlaylist = true))
    }

    @Test fun `links of a single video`() {
        listOf(
            "https://www.youtube.com/watch?v=jNQXAC9IVRw", "https://m.youtube.com/watch?app=desktop&v=jNQXAC9IVRw&t=3s", "http://youtube.com/watch?v=jNQXAC9IVRw",
            "https://music.youtube.com/watch?v=jNQXAC9IVRw&si=abc", "https://youtu.be/jNQXAC9IVRw?si=abc", "https://www.youtube.com/shorts/jNQXAC9IVRw",
            "https://www.youtube.com/live/jNQXAC9IVRw?feature=share", "https://www.youtube.com/embed/jNQXAC9IVRw",
            " https://WWW.YouTube.com/watch?v=jNQXAC9IVRw ",
        ).forEach { assertEquals(it, true, isSingleVideo(it)) }
    }

    @Test fun `links that may be a playlist`() {
        listOf(
            list, "https://www.youtube.com/watch?v=jNQXAC9IVRw&list=PLx", "https://youtu.be/jNQXAC9IVRw?list=PLx", "https://www.youtube.com/watch?v=jNQXAC9IVRw&%6Cist=PLx",
            "https://www.youtube.com/embed/videoseries?list=PLx", "https://www.youtube.com/embed/videoseries", "https://www.youtube.com/@jawed",
            "https://www.youtube.com/watch", "https://youtu.be/", "https://www.youtube.com/watch_videos?video_ids=a,b", "https://soundcloud.com/a/b",
            "https://notyoutube.com/watch?v=jNQXAC9IVRw", "https://example.com/?u=https://youtu.be/jNQXAC9IVRw", "ytsearch5:some words", "",
        ).forEach { assertEquals(it, false, isSingleVideo(it)) }
    }
}
