package app.glaida.update

import android.app.Application
import app.glaida.data.UiText
import app.glaida.data.english
import com.yausername.youtubedl_android.YoutubeDLException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.coroutines.cancellation.CancellationException

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class UpdateResultTest {
    @Test fun `unknown host is no network`() =
        assertEquals(UpdateResult.NoNetwork, UpdateResult.classify(UnknownHostException("github.com")))

    @Test fun `library exception wrapping an IOException is no network`() =
        assertEquals(UpdateResult.NoNetwork, UpdateResult.classify(YoutubeDLException("failed to update youtube-dl", SocketTimeoutException())))

    @Test fun `connection refused is no network`() =
        assertEquals(UpdateResult.NoNetwork, UpdateResult.classify(YoutubeDLException(java.net.ConnectException("refused"))))

    @Test fun `other IO errors are real failures`() {
        assertEquals(UpdateResult.Failed(UiText.Plain("No space left on device")), UpdateResult.classify(IOException("No space left on device")))
        assertEquals(
            UpdateResult.Failed(UiText.Plain("failed to update youtube-dl")),
            UpdateResult.classify(YoutubeDLException("failed to update youtube-dl", java.io.FileNotFoundException("yt-dlp"))),
        )
    }

    @Test fun `engine init failure is engine not ready`() =
        assertEquals(UpdateResult.EngineNotReady, UpdateResult.classify(EngineNotReadyException(UiText.Plain("unpack failed"))))

    @Test fun `exception without a message falls back to its class name`() {
        val r = UpdateResult.classify(RuntimeException())
        assertEquals(UpdateResult.Failed(UiText.Plain("RuntimeException")), r)
        assertEquals("Update failed: RuntimeException", r.message.english())
    }

    @Test fun `exception message is kept and capped`() {
        val r = UpdateResult.classify(IllegalStateException("x".repeat(500))) as UpdateResult.Failed
        assertEquals(120, r.detail.english().length)
    }

    @Test(expected = CancellationException::class)
    fun `cancellation is rethrown`() {
        UpdateResult.classify(CancellationException("left the page"))
    }

    @Test fun messages() {
        assertEquals("Updated to 2026.12.01.", UpdateResult.Updated("2026.12.01").message.english())
        assertEquals("Already up to date (2026.12.01).", UpdateResult.UpToDate("2026.12.01").message.english())
        assertEquals("No internet connection.", UpdateResult.NoNetwork.message.english())
    }

    @Test fun `only no network is retried in the background`() {
        assertTrue(UpdateResult.NoNetwork.retryable)
        assertFalse(UpdateResult.EngineNotReady.retryable)
        assertFalse(UpdateResult.Failed(UiText.Plain("x")).retryable)
    }
}
