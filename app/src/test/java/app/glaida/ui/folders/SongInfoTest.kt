package app.glaida.ui.folders

import app.glaida.data.MediaInfo
import app.glaida.data.Quality
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class SongInfoTest {
    private val file = File("/other/Music/One.m4a")

    @Test fun `lists everything that's known`() {
        Locale.setDefault(Locale.ROOT)
        val info = MediaInfo.Info("One", "Someone", 61_000, null, Quality("M4A", "AAC", 129, 44100))
        assertEquals(
            listOf(
                "Title" to "One", "Artist" to "Someone", "Length" to "1:01", "Format" to "M4A  ·  AAC  ·  129 kbps  ·  44.1 kHz",
                "Size" to "2.0 KB", "Folder" to "/other/Music", "File" to "One.m4a",
            ),
            songInfo(file, info, 2048),
        )
    }

    @Test fun `leaves out what isn't known`() =
        assertEquals(listOf("Title" to "One", "Folder" to "/other/Music", "File" to "One.m4a"), songInfo(file, null, 0))
}
