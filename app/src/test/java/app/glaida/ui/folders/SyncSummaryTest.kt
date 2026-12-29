package app.glaida.ui.folders

import app.glaida.download.DownloadOptions
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncSummaryTest {
    private val audio = DownloadOptions(
        type = "audio", destinationId = 1, destinationName = "Music", destinationPath = "/m", playlistSubfolder = false, saveThumbnail = false,
        embedThumbnail = true, sponsorBlock = false, subtitles = true, videoQuality = "1080", audioFormat = "m4a", audioConvert = "none",
        audioQuality = "256", downloadPlaylist = true,
    )
    private val video = audio.copy(type = "video", getLyrics = true)

    private fun summary(o: DownloadOptions, customFormat: Boolean = false, customSorting: Boolean = false) =
        syncSummary(o, customFormat, customSorting)

    @Test fun `songs have their format, quality and lyrics, but no subtitles`() {
        assertEquals("Audio · M4A · 256 kbps", summary(audio))
        assertEquals("Audio · Opus · 128 kbps · lyrics", summary(audio.copy(audioFormat = "opus", audioQuality = "128", getLyrics = true)))
        assertEquals("Audio · M4A · Original · no sponsors", summary(audio.copy(audioQuality = "", sponsorBlock = true)))
    }

    @Test fun `converting decides about the format`() {
        val mp3 = audio.copy(audioFormat = "opus", audioConvert = "mp3")
        assertEquals("Audio · MP3 · 256 kbps", summary(mp3))
        assertEquals("Audio · MP3 · 256 kbps", summary(mp3, customFormat = true, customSorting = true))
        assertEquals("Audio · MP3 · Original", summary(mp3.copy(audioQuality = ""), customSorting = true))
    }

    @Test fun `videos have their resolution and subtitles, but no lyrics`() {
        assertEquals("Video · Up to 1080p · subtitles", summary(video))
        assertEquals("Video · Up to 4K", summary(video.copy(videoQuality = "2160", subtitles = false)))
        assertEquals("Video · Best quality", summary(video.copy(videoQuality = "best", subtitles = false)))
        assertEquals("Video · Lowest quality", summary(video.copy(videoQuality = "worst", subtitles = false)))
    }

    @Test fun `what the settings decide isn't mentioned`() {
        assertEquals("Audio · 256 kbps · lyrics", summary(audio.copy(getLyrics = true), customFormat = true))
        assertEquals("Audio · M4A", summary(audio, customSorting = true))
        assertEquals("Audio · M4A", summary(audio.copy(audioQuality = ""), customSorting = true))
        assertEquals("Audio", summary(audio.copy(audioQuality = ""), customFormat = true))
        assertEquals("Video · subtitles", summary(video, customFormat = true))
    }
}
