package app.glaida.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerPartsTest {
    @Test fun `the slider moves in steps that can't be seen, and gets to both ends`() {
        assertEquals(0f, inSteps(0f))
        assertEquals(1f, inSteps(1f))
        assertEquals(1f, inSteps(0.9999f))
        for (i in 0..10_000) assertEquals(i / 10_000f, inSteps(i / 10_000f), 0.00026f)
        // A frame of a three-minute song is a tenth of a step.
        val song = 180_000f
        assertEquals(2001, (0..180_000 step 16).map { inSteps(it / song) }.distinct().size)
    }
}
