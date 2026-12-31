package app.glaida.ui.settings

import android.app.Application
import app.glaida.data.P
import app.glaida.data.english
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SpeedLimitTest {
    @Test fun `without a limit the remembered number doesn't show`() {
        assertEquals("No limit", SpeedLimit.label(on = false, rate = "1000").english())
        assertEquals("No limit", SpeedLimit.label(on = true, rate = " ").english()) // downloads ignore it too
    }

    @Test fun `the fixed choices have a name`() {
        assertEquals("500 KB/s", SpeedLimit.label(true, "500").english())
        assertEquals("10 MB/s", SpeedLimit.label(true, "10000").english())
    }

    @Test fun `the default number is one of the fixed choices`() =
        assertEquals("1 MB/s", SpeedLimit.label(true, P.maxRate.default).english())

    @Test fun `a number from an older version stays as it was`() {
        assertEquals("750 KB/s", SpeedLimit.label(true, "750").english())
        assertEquals("1024 KB/s", SpeedLimit.label(true, " 1024 ").english())
    }

    @Test fun `only whole numbers above zero can be saved`() {
        assertEquals("750", SpeedLimit.parse(" 750 "))
        assertEquals("750", SpeedLimit.parse("0750"))
        for (bad in listOf("", "0", "-5", "1.5", "2M", "99999999999999999999")) assertNull(bad, SpeedLimit.parse(bad))
    }
}
