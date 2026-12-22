package app.glaida

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class ExtractUrlTest {
    private val link = "https://youtu.be/dQw4w9WgXcQ?si=abc"
    private fun send(text: String?) = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)

    @Test fun `shared link`() = assertEquals(link, extractUrl(send(link)))

    @Test fun `link inside other text`() = assertEquals(link, extractUrl(send("Watch this!\n$link\nSent from my phone")))

    @Test fun `opened link`() = assertEquals(link, extractUrl(Intent(Intent.ACTION_VIEW, Uri.parse(link))))

    @Test fun `nothing to find`() {
        assertNull(extractUrl(null))
        assertNull(extractUrl(Intent(Intent.ACTION_MAIN)))
        assertNull(extractUrl(send(null)))
        assertNull(extractUrl(send("no link here")))
    }

    @Test fun `a share is not replayed when reopened from Recents`() =
        assertNull(extractUrl(send(link).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)))
}
