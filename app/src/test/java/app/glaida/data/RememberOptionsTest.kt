package app.glaida.data

import androidx.datastore.preferences.core.mutablePreferencesOf
import app.glaida.download.DownloadOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RememberOptionsTest {
    private fun options(type: String) = DownloadOptions(
        type = type, destinationId = 1, destinationName = "Music", destinationPath = "/m", playlistSubfolder = false,
        saveThumbnail = true, embedThumbnail = false, sponsorBlock = true, subtitles = true, videoQuality = "720",
        audioFormat = "opus", audioConvert = "mp3", audioQuality = "320", downloadPlaylist = false,
        playlistItems = "1-3", clipStart = "0:30", clipEnd = "1:00", formatId = "251",
    )

    private fun after(type: String) = Settings(mutablePreferencesOf().apply { remember(options(type)) })

    @Test fun `an audio download leaves the video choices alone`() {
        val s = after("audio")
        assertEquals(listOf("opus", "mp3", "320"), listOf(s[P.audioFormat], s[P.audioConvert], s[P.audioQuality]))
        assertTrue(s[P.saveThumbnail]); assertFalse(s[P.embedThumbnail]); assertTrue(s[P.sponsorBlock])
        // The sheet doesn't show these for audio.
        assertFalse(P.subtitles.key in s.raw)
        assertFalse(P.videoQuality.key in s.raw)
    }

    @Test fun `a video download leaves the audio choices alone`() {
        val s = after("video")
        assertEquals("720", s[P.videoQuality])
        assertTrue(s[P.subtitles]); assertTrue(s[P.saveThumbnail])
        listOf(P.audioFormat, P.audioConvert, P.audioQuality).forEach { assertFalse(it.key in s.raw) }
    }

    @Test fun `a command remembers nothing`() = assertTrue(after("command").raw.asMap().isEmpty())

    @Test fun `a part of a playlist doesn't turn playlists off`() {
        listOf("audio", "video").forEach { assertTrue(after(it)[P.playlist]) }
    }
}
