package app.glaida.download

import android.app.Application
import androidx.datastore.preferences.core.emptyPreferences
import app.glaida.data.P
import app.glaida.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AudioFormatTest {
    private val settings = Settings(emptyPreferences())

    /** What comes after `-f`. */
    private fun asked(format: String): String {
        val o = DownloadOptions(
            type = "audio", destinationId = 1, destinationName = "Music", destinationPath = "/m", playlistSubfolder = false,
            saveThumbnail = false, embedThumbnail = false, sponsorBlock = false, subtitles = false, videoQuality = "best",
            audioFormat = format, audioConvert = "none", audioQuality = "", downloadPlaylist = false,
        )
        val command = RequestBuilder.build(RuntimeEnvironment.getApplication(), "u", o, settings, false).buildCommand()
        return command[command.indexOf("-f") + 1]
    }

    @Test fun `a preferred format goes first, and the best available has none`() {
        assertEquals("ba[ext=m4a]/ba/b", asked("m4a"))
        assertEquals("ba[acodec=opus]/ba/b", asked("opus"))
        assertEquals("ba/b", asked("best"))
    }

    @Test fun `it's M4A until the user chooses another`() = assertEquals("m4a", settings[P.audioFormat])
}
