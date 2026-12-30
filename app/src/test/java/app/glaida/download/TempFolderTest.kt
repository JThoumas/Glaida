package app.glaida.download

import android.app.Application
import androidx.datastore.preferences.core.emptyPreferences
import app.glaida.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** yt-dlp goes on with a partial file of the same name, even if it's from another stream, and then the song is broken. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class TempFolderTest {
    private val ctx = RuntimeEnvironment.getApplication()

    private fun folder(stream: String?, format: String = "opus", type: String = "audio"): String {
        val o = DownloadOptions(
            type = type, destinationId = 1, destinationName = "Music", destinationPath = "/m", playlistSubfolder = false,
            saveThumbnail = false, embedThumbnail = false, sponsorBlock = false, subtitles = false, videoQuality = "best",
            audioFormat = format, audioConvert = "none", audioQuality = "", downloadPlaylist = false, formatId = stream, commandTemplate = "-x",
        )
        return RequestBuilder.build(ctx, "u", o, Settings(emptyPreferences()), false).buildCommand().single { it.startsWith("temp:") }
    }

    @Test fun `each stream has its own folder for partial files`() {
        assertNotEquals(folder("251"), folder("249"))
        assertNotEquals(folder(null), folder("249"))
        assertNotEquals(folder(null, "opus"), folder(null, "m4a"))
    }

    @Test fun `the same download finds its partial files again`() {
        assertEquals(folder("251"), folder("251"))
        assertEquals(folder(null), folder(null))
    }

    @Test fun `all are in the app's own folder`() {
        val root = "temp:${Files.tempDir(ctx).absolutePath}"
        assertTrue(folder("251").startsWith("$root/"))
        assertEquals(root, folder(null, type = "command"))
    }
}
