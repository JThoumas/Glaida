package app.glaida.download

import android.app.Application
import androidx.datastore.preferences.core.emptyPreferences
import app.glaida.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AudioQualityTest {
    /** What comes after `-S` and `--audio-quality`. */
    private fun options(quality: String, convert: String): List<String?> {
        val o = DownloadOptions(
            type = "audio", destinationId = 1, destinationName = "Music", destinationPath = "/m", playlistSubfolder = false,
            saveThumbnail = false, embedThumbnail = false, sponsorBlock = false, subtitles = false, videoQuality = "best",
            audioFormat = "m4a", audioConvert = convert, audioQuality = quality, downloadPlaylist = false,
        )
        val command = RequestBuilder.build(RuntimeEnvironment.getApplication(), "u", o, Settings(emptyPreferences()), false).buildCommand()
        return listOf("-S", "--audio-quality").map { name -> command.indexOf(name).takeIf { it >= 0 }?.let { command[it + 1] } }
    }

    @Test fun `the original quality takes the best audio, and converts it with the best quality`() {
        assertEquals(listOf(null, null), options("", "none"))
        assertEquals(listOf(null, "0"), options("", "mp3"))
    }

    @Test fun `a bitrate picks the closest audio, or is what it's converted to`() {
        assertEquals(listOf("abr~192", null), options("192", "none"))
        assertEquals(listOf(null, "192K"), options("192", "mp3"))
    }
}
