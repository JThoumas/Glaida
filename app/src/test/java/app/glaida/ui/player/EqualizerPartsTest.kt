package app.glaida.ui.player

import app.glaida.data.db.EqPreset
import app.glaida.player.eq.EqProfile
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerPartsTest {
    @Test fun `numbers are short and gains have a sign`() {
        assertEquals("105", plainNumber(105.0))
        assertEquals("0.7", plainNumber(0.70))
        assertEquals("20000", plainNumber(20_000.0))
        assertEquals("0", plainNumber(-0.001))
        assertEquals("+3", signedNumber(3.0))
        assertEquals("\u22122.5", signedNumber(-2.5))
        assertEquals("0", signedNumber(0.0))
        assertEquals("+6 dB", EqNumber.Gain.text(6.0))
        assertEquals("1000 Hz", EqNumber.Frequency.text(1000.0))
    }

    @Test fun `typed numbers take a comma, a point and both kinds of minus`() {
        assertEquals(-2.5, typedNumber(" -2,5 ", EqNumber.Gain.typed)!!, 0.0)
        assertEquals(-2.5, typedNumber("\u22122.5", EqNumber.Gain.typed)!!, 0.0)
        for (text in listOf("", "-", "a", "31", "NaN", "1.2.3")) assertNull(text, typedNumber(text, EqNumber.Gain.typed))
        assertNull("too low", typedNumber("5", EqNumber.Frequency.typed))
    }

    @Test fun `a place on a slider and its value belong together`() {
        for (kind in EqNumber.entries) {
            assertEquals(kind.slider.start, kind.at(0f), 0.0)
            assertEquals(kind.slider.endInclusive, kind.at(1f), 0.0)
            for (i in 0..100) {
                val value = kind.at(i / 100f)
                assertEquals("$kind $i", value, kind.at(kind.place(value)), 0.0)
                assertTrue("$kind $value", plainNumber(value).toDouble() == value)
            }
        }
        assertEquals("imported values can be outside of it", 1f, EqNumber.Gain.place(30.0), 0f)
    }

    @Test fun `half way is no gain, and the middle of what's heard`() {
        assertEquals(0.0.toBits(), EqNumber.Gain.at(0.5f).toBits())
        assertEquals(630.0, EqNumber.Frequency.at(0.5f), 0.0)
        assertEquals(1.0, EqNumber.Q.at(0.5f), 0.0)
    }

    @Test fun `a name is new, replaces an own preset or is taken`() {
        val mine = EqPreset(1, "Mine", advanced = false, profile = EqProfile())
        val other = EqPreset(2, "Other", advanced = false, profile = EqProfile())
        val saved = listOf(mine, other)
        assertEquals(PresetName.New, checkPresetName("New", listOf("Flat", "Bass"), false, saved))
        assertEquals(PresetName.Replaces(mine), checkPresetName(" mine ", listOf("Flat", "Bass"), false, saved))
        assertEquals("the other tab has its own names", PresetName.New, checkPresetName("Mine", listOf("Flat", "Bass"), true, saved))
        assertEquals(PresetName.Taken, checkPresetName("bass", listOf("Flat", "Bass"), false, saved))
        assertEquals("renaming never replaces", PresetName.Taken, checkPresetName("Other", listOf("Flat", "Bass"), false, saved, renaming = mine))
        assertEquals("other capitals", PresetName.New, checkPresetName("MINE", listOf("Flat", "Bass"), false, saved, renaming = mine))
    }

    @Test fun `a knob turns with the finger, on every side and past the seam`() {
        assertEquals(90f, turned(Offset(0f, -50f), Offset(50f, 0f)), 0.01f)
        assertEquals(-90f, turned(Offset(0f, 50f), Offset(50f, 0f)), 0.01f)
        // On the left, the angle jumps from 180 to -180.
        assertEquals(20f, turned(Offset(-50f, 8.816f), Offset(-50f, -8.816f)), 0.01f)
        assertEquals(-20f, turned(Offset(-50f, -8.816f), Offset(-50f, 8.816f)), 0.01f)
        assertEquals("next to the middle", 0f, turned(Offset(0.2f, 0f), Offset(0f, 50f)), 0f)
    }
}
