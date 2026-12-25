package app.glaida.ui.common

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class KeepLeftoversTest {
    private val left = Offset(0f, -40f)
    private val flick = Velocity(0f, -900f)

    @Test fun `a list that scrolls keeps what is left of a drag and a flick`() = runBlocking {
        val list = keepLeftovers { true }
        assertEquals(left, list.onPostScroll(Offset.Zero, left, NestedScrollSource.UserInput))
        assertEquals(left, list.onPostScroll(Offset.Zero, left, NestedScrollSource.SideEffect))
        assertEquals(flick, list.onPostFling(Velocity.Zero, flick))
    }

    @Test fun `a list that fits lets the page scroll`() = runBlocking {
        val list = keepLeftovers { false }
        assertEquals(Offset.Zero, list.onPostScroll(Offset.Zero, left, NestedScrollSource.UserInput))
        assertEquals(Velocity.Zero, list.onPostFling(Velocity.Zero, flick))
    }
}
