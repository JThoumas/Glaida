package app.glaida.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadOptionsTest {
    private val options = DownloadOptions(
        type = "video", destinationId = 7, destinationName = "Müsic \"x\"", destinationPath = "/s/Music", playlistSubfolder = true,
        saveThumbnail = true, embedThumbnail = false, sponsorBlock = true, subtitles = true, videoQuality = "1080",
        audioFormat = "opus", audioConvert = "mp3", audioQuality = "192", downloadPlaylist = true, playlistItems = "1,3",
    )

    @Test fun `json round trip`() = assertEquals(options, DownloadOptions.fromJson(options.toJson()))

    @Test fun `unknown keys are ignored`() =
        assertEquals(options, DownloadOptions.fromJson(options.toJson().replaceFirst("{", "{\"later\":[1],")))

    @Test fun `optional keys may be missing`() {
        val plain = options.copy(playlistItems = null)
        assert("playlistItems" !in plain.toJson())
        assertEquals(plain, DownloadOptions.fromJson(plain.toJson()))
    }

    @Test fun `links from before there were lyrics don't get any`() {
        assertEquals(false, DownloadOptions.fromJson(options.toJson())!!.getLyrics)
        assertEquals(true, DownloadOptions.fromJson(options.copy(getLyrics = true).toJson())!!.getLyrics)
    }

    @Test fun `links from before syncs followed the setting follow it`() {
        val old = options.toJson()
        assert("syncSponsors" !in old)
        assertNull(DownloadOptions.fromJson(old)!!.syncSponsors)
    }

    @Test fun `syncs cut out sponsors as in the settings, unless the playlist has its own choice`() {
        for (saved in listOf(true, false)) for (setting in listOf(true, false)) {
            val link = options.copy(sponsorBlock = saved)
            assertEquals(setting, link.forSync(setting).sponsorBlock)
            assertEquals(true, link.copy(syncSponsors = true).forSync(setting).sponsorBlock)
            assertEquals(false, link.copy(syncSponsors = false).forSync(setting).sponsorBlock)
        }
    }

    @Test fun `unreadable options are null`() {
        assertNull(DownloadOptions.fromJson("{\"type\":\"audio\"}"))
        assertNull(DownloadOptions.fromJson("not json"))
    }
}
