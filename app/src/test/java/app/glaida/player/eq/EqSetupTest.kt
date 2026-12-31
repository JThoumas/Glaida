package app.glaida.player.eq

import app.glaida.R
import app.glaida.data.UiText
import app.glaida.data.db.EqPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EqSetupTest {
    private val filter = EqBand(EqBandType.LOW_SHELF, 105.0, 6.4, 0.7)
    private val bass = SimpleEq.PRESETS.first { it.first == R.string.preset_bass }.second

    @Test fun `a setup comes back as it was saved`() {
        val setup = EqSetup(advanced = true, simple = bass, own = EqProfile(listOf(filter), -6.1))
        assertEquals(setup, EqSetup.decode(setup.encode()))
    }

    @Test fun `text that isn't a setup gives the start values`() {
        for (text in listOf("", "{", "[]", "null")) assertEquals(text, EqSetup(), EqSetup.decode(text))
        assertEquals(UiText(R.string.preset_flat), EqSetup().presetName(emptyList()))
    }

    @Test fun `a saved profile that doesn't fit the sliders becomes flat, and others stay in range`() {
        val setup = EqSetup.decode(EqSetup(simple = EqProfile(listOf(filter)), own = EqProfile(listOf(filter.copy(db = 99.0)))).encode())
        assertEquals(SimpleEq.FLAT, setup.simple)
        assertEquals(EqProfile.MAX_DB, setup.own.bands.single().db, 0.0)
    }

    @Test fun `only the open tab is heard and changed`() {
        val setup = EqSetup(simple = bass, own = EqProfile(listOf(filter)))
        assertEquals(bass, setup.profile)
        val other = setup.copy(advanced = true)
        assertEquals(EqProfile(listOf(filter)), other.profile)
        assertEquals(bass, other.with(EqProfile()).simple)
        assertEquals(EqProfile(), other.with(EqProfile()).own)
    }

    @Test fun `copied sliders sound the same as filters`() {
        val setup = EqSetup(simple = bass)
        val copy = setup.copyToAdvanced()
        assertTrue(copy.advanced)
        assertTrue(copy.own.bands.none { it.db == 0.0 })
        val (before, after) = EqCurve(setup.profile) to EqCurve(copy.profile)
        for (hz in listOf(20.0, 100.0, 1000.0, 10_000.0)) assertEquals(before.db(hz), after.db(hz), 1e-9)
        assertEquals(before.preamp, after.preamp, 1e-9)
    }

    @Test fun `a preset is recognized by its sound, on its own tab only`() {
        val mine = EqProfile(listOf(filter))
        val saved = listOf(EqPreset(1, "Sliders", advanced = false, profile = mine), EqPreset(2, "Mine", advanced = true, profile = mine))
        assertEquals(UiText(R.string.preset_bass), EqSetup(simple = bass).presetName(saved))
        assertEquals(UiText.Plain("Mine"), EqSetup(advanced = true, own = mine).presetName(saved))
        assertNull(EqSetup(advanced = true, own = mine.copy(preamp = -3.0)).presetName(saved))
        assertEquals(UiText(R.string.preset_flat), EqSetup(advanced = true).presetName(saved))
    }

    @Test fun `every built-in preset fits the sliders`() {
        for ((_, profile) in SimpleEq.PRESETS) assertEquals(profile, SimpleEq.fit(profile))
        assertEquals(SimpleEq.HZ.size, SimpleEq.LABELS.size)
        assertEquals(16_000.0, SimpleEq.HZ.last(), 0.0)
    }

    @Test fun `sliders move in half steps and have only one zero`() {
        assertEquals(3.5, SimpleEq.snap(3.3), 0.0)
        assertEquals(-12.0, SimpleEq.snap(-40.0), 0.0)
        // -0.0 would be another value than 0.0 in a comparison of profiles.
        assertEquals(0.0.toBits(), SimpleEq.snap(-0.1).toBits())
    }

    @Test fun `a preamp set by hand is kept with the sliders`() {
        val setup = EqSetup(simple = SimpleEq.PRESETS[1].second.copy(preamp = -3.0))
        assertEquals(setup, EqSetup.decode(setup.encode()))
        assertEquals(-3.0, setup.copyToAdvanced().own.preamp!!, 0.0)
        assertEquals("not the preset anymore", null, setup.presetName(emptyList()))
    }
}
