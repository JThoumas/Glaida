package app.glaida.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ErrorLinesTest {
    private val brokenOff = "ERROR: \r[download] Got error: 4096 bytes read, 8192 more expected. Giving up after 10 retries"
    private val said = "[download] Got error: 4096 bytes read, 8192 more expected. Giving up after 10 retries"

    @Test fun `a download that breaks off says why`() {
        assertEquals(said, ErrorLines.reason(brokenOff))
        assertEquals(said, ErrorLines.reason("WARNING: slow\n$brokenOff\n\n"))
    }

    @Test fun `an error on one line stays as it is`() {
        assertEquals("[youtube] a: Private video", ErrorLines.reason("WARNING: x\nERROR: [youtube] a: Private video\nmore"))
        assertEquals("only this", ErrorLines.reason("first\nonly this\n"))
    }

    @Test fun `the last error counts`() = assertEquals("two", ErrorLines.reason("ERROR: one\nERROR: two"))

    @Test fun `nothing said is no reason`() {
        for (s in listOf("", "\n \n", "ERROR: ", "ERROR: \r\n")) assertNull("\"$s\"", ErrorLines.reason(s))
    }

    @Test fun `lines that come one by one are put together`() {
        val lines = ErrorLines()
        assertEquals(
            listOf("[download] 5%", null, "", "ERROR: $said", "[download] 6%"),
            listOf("[download] 5%", "ERROR: ", "", "$said\n", " [download] 6%").map(lines::next),
        )
    }

    @Test fun `a refused download is still known as refused`() {
        val lines = ErrorLines()
        lines.next("ERROR: ")
        val line = lines.next("[download] Got error: HTTP Error 403: Forbidden. Giving up after 10 retries")!!
        assertEquals(true, ShortRoute.isRefused(line))
        assertEquals("Got error: HTTP Error 403: Forbidden. Giving up after 10 retries", PlaylistSync.message(line))
    }
}
