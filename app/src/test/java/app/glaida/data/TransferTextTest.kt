package app.glaida.data

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class TransferTextTest {
    @Test fun `says how many files arrived`() {
        assertEquals("Moved 1 file to Podcasts", transferText(false, "Podcasts", 1, 0, 0).english())
        assertEquals("Copied 3 files to Podcasts", transferText(true, "Podcasts", 3, 0, 0).english())
    }

    @Test fun `says what went wrong`() {
        assertEquals("Moved 2 of 3 files to Podcasts", transferText(false, "Podcasts", 2, 1, 0).english())
        assertEquals("Couldn't copy 1 file", transferText(true, "Podcasts", 0, 1, 0).english())
        assertEquals("Moved 1 file to Podcasts. 1 file couldn't be deleted from the old folder.", transferText(false, "Podcasts", 1, 0, 1).english())
    }
}
