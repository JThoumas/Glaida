package app.glaida.ui.folders

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS")
class AgoTest {
    private fun noon(day: Int) =
        LocalDateTime.of(2026, 12, day, 12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val now = noon(21)

    @Test fun `phrases fit after Last synced`() {
        assertEquals("just now", ago(now - 5_000, now))
        assertEquals("5 minutes ago", ago(now - 5 * 60_000, now))
        assertEquals("yesterday", ago(noon(20), now))
    }

    @Test fun `a date keeps its capital`() = assertEquals('D', ago(noon(3), now).first())
}
