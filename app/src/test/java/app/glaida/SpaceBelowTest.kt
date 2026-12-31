package app.glaida

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class SpaceBelowTest {
    @Test fun `the open page follows the bar`() {
        assertEquals(80.dp, spaceBelow(open = true, now = 80.dp, last = Dp.Unspecified))
        assertEquals(144.dp, spaceBelow(open = true, now = 144.dp, last = 80.dp))
        assertEquals(0.dp, spaceBelow(open = true, now = 0.dp, last = 80.dp))
    }

    @Test fun `a page that was left keeps its space when the bar goes away`() {
        assertEquals(80.dp, spaceBelow(open = false, now = 0.dp, last = 80.dp))
        assertEquals(0.dp, spaceBelow(open = false, now = 80.dp, last = 0.dp))
    }

    @Test fun `a page that was never open follows the bar`() {
        assertEquals(24.dp, spaceBelow(open = false, now = 24.dp, last = Dp.Unspecified))
    }
}
