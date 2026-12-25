package app.glaida.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TransferTextTest {
    @Test fun `says how many files arrived`() {
        assertEquals("Moved 1 file to Podcasts", transferText(false, "Podcasts", 1, 0, 0))
        assertEquals("Copied 3 files to Podcasts", transferText(true, "Podcasts", 3, 0, 0))
    }

    @Test fun `says what went wrong`() {
        assertEquals("Moved 2 of 3 files to Podcasts", transferText(false, "Podcasts", 2, 1, 0))
        assertEquals("Couldn't copy 1 file", transferText(true, "Podcasts", 0, 1, 0))
        assertEquals("Moved 1 file to Podcasts. 1 file couldn't be deleted from the old folder.", transferText(false, "Podcasts", 1, 0, 1))
    }
}
