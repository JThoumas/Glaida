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
        playlistItems = "1-3", clipStart = "0:30", clipEnd = "1:00", formatId = "251", getLyrics = true,
    )

    /** Everything was chosen before, and differently. */
    private fun before() = mutablePreferencesOf().apply {
        this[P.saveThumbnail.key] = false; this[P.embedThumbnail.key] = true; this[P.sponsorBlock.key] = false
        this[P.subtitles.key] = false; this[P.videoQuality.key] = "1080"; this[P.playlist.key] = true
        this[P.audioFormat.key] = "m4a"; this[P.audioConvert.key] = "m4a"; this[P.audioQuality.key] = "256"
    }

    private fun after(type: String) = Settings(before().apply { remember(options(type)) })

    @Test fun `an audio download leaves the video choices alone`() {
        val s = after("audio")
        assertEquals(listOf("opus", "mp3", "320"), listOf(s[P.audioFormat], s[P.audioConvert], s[P.audioQuality]))
        assertTrue(s[P.saveThumbnail]); assertFalse(s[P.embedThumbnail]); assertTrue(s[P.sponsorBlock])
        assertTrue(s[P.getLyrics])
        // The sheet doesn't show these for audio.
        assertFalse(s[P.subtitles])
        assertEquals("1080", s[P.videoQuality])
    }

    @Test fun `a video download leaves the audio choices alone`() {
        val s = after("video")
        assertEquals("720", s[P.videoQuality])
        assertTrue(s[P.subtitles]); assertTrue(s[P.saveThumbnail]); assertFalse(s[P.getLyrics])
        assertEquals(listOf("m4a", "m4a", "256"), listOf(s[P.audioFormat], s[P.audioConvert], s[P.audioQuality]))
    }

    @Test fun `the original quality is the default, and replaces a bitrate`() {
        assertEquals("", Settings(mutablePreferencesOf())[P.audioQuality])
        assertEquals("", Settings(before().apply { remember(options("audio").copy(audioQuality = "")) })[P.audioQuality])
    }

    @Test fun `a command remembers nothing`() = assertEquals(before().asMap(), after("command").raw.asMap())

    @Test fun `a part of a playlist doesn't turn playlists off`() {
        listOf("audio", "video").forEach { assertTrue(after(it)[P.playlist]) }
    }
}
