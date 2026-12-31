package app.glaida.ui.folders

import android.app.Application
import app.glaida.data.MediaDelete
import app.glaida.data.english
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class FilesTextTest {
    @Test fun `one song without extras`() =
        assertEquals("1 song or video, 3.0 MB", filesText(MediaDelete.Size(1, 0, 3L shl 20)).english())

    @Test fun `several songs with covers and subtitles`() =
        assertEquals("12 songs and videos with 2 cover or subtitle files, 40.0 MB", filesText(MediaDelete.Size(12, 2, 40L shl 20)).english())
}
