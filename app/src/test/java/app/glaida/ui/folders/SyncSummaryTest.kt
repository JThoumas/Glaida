package app.glaida.ui.folders

import android.app.Application
import app.glaida.data.english
import app.glaida.download.DownloadOptions
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SyncSummaryTest {
    private val audio = DownloadOptions(
        type = "audio", destinationId = 1, destinationName = "Music", destinationPath = "/m", playlistSubfolder = false, saveThumbnail = false,
        embedThumbnail = true, sponsorBlock = false, subtitles = true, videoQuality = "1080", audioFormat = "m4a", audioConvert = "none",
        audioQuality = "256", downloadPlaylist = true,
    )
    private val video = audio.copy(type = "video", getLyrics = true)

    private fun summary(o: DownloadOptions, customFormat: Boolean = false) = syncSummary(o, customFormat).english()

    @Test fun `songs have their format and lyrics, but no subtitles or bitrate`() {
        assertEquals("Audio · M4A", summary(audio))
        assertEquals("Audio · Opus · lyrics", summary(audio.copy(audioFormat = "opus", audioQuality = "128", getLyrics = true)))
        assertEquals("Audio · Best available", summary(audio.copy(audioFormat = "best")))
        assertEquals("Audio · M4A · no sponsors", summary(audio.copy(audioQuality = "", sponsorBlock = true)))
    }

    @Test fun `sponsors are as the next sync treats them`() {
        fun summary(choice: Boolean?, setting: Boolean) = summary(audio.copy(syncSponsors = choice).forSync(setting))
        assertEquals("Audio · M4A · no sponsors", summary(null, setting = true))
        assertEquals("Audio · M4A", summary(null, setting = false))
        assertEquals("Audio · M4A · no sponsors", summary(true, setting = false))
        assertEquals("Audio · M4A", summary(false, setting = true))
    }

    @Test fun `converting decides about the format, and has a bitrate`() {
        val mp3 = audio.copy(audioFormat = "opus", audioConvert = "mp3")
        assertEquals("Audio · MP3 · 256 kbps", summary(mp3))
        assertEquals("Audio · MP3 · 256 kbps", summary(mp3, customFormat = true))
        assertEquals("Audio · MP3 · Original", summary(mp3.copy(audioQuality = "")))
    }

    @Test fun `videos have their resolution and subtitles, but no lyrics`() {
        assertEquals("Video · Up to 1080p · subtitles", summary(video))
        assertEquals("Video · Up to 4K", summary(video.copy(videoQuality = "2160", subtitles = false)))
        assertEquals("Video · Best quality", summary(video.copy(videoQuality = "best", subtitles = false)))
        assertEquals("Video · Lowest quality", summary(video.copy(videoQuality = "worst", subtitles = false)))
    }

    @Test fun `what the settings decide isn't mentioned`() {
        assertEquals("Audio · lyrics", summary(audio.copy(getLyrics = true), customFormat = true))
        assertEquals("Video · subtitles", summary(video, customFormat = true))
    }
}
