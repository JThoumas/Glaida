package app.glaida.player.eq

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EqCurveTest {
    private fun curve(vararg bands: EqBand, preamp: Double? = null, rate: Int = 48_000) = EqCurve(EqProfile(bands.toList(), preamp), rate)

    // The expected numbers come from a separate calculation with the cookbook's formulas.
    @Test fun `the filters match the cookbook`() {
        fun check(band: EqBand, rate: Int, vararg expected: Double) {
            val f = Biquad.of(band, rate)!!
            assertArrayEquals(expected, doubleArrayOf(f.b0, f.b1, f.b2, f.a1, f.a2), 1e-12)
        }
        check(
            EqBand(EqBandType.PEAK, 1000.0, 6.0, 1.41), 48_000,
            1.0315779106167673, -1.9199761435975966, 0.9049656314387664, -1.9199761435975966, 0.9365435420555338,
        )
        check(
            EqBand(EqBandType.LOW_SHELF, 105.0, 6.4, 0.7), 44_100,
            1.0039658920014898, -1.9821439580173703, 0.9784987059996835, -1.982227544036747, 0.9823810119817973,
        )
        check(
            EqBand(EqBandType.HIGH_SHELF, 10_000.0, -4.0, 0.7), 48_000,
            0.7668481478633554, -0.13356775588298042, 0.1319662665886257, -0.4354844076065548, 0.2007310661755554,
        )
    }

    @Test fun `a peak has its full gain at its frequency and none far away`() {
        val c = curve(EqBand(EqBandType.PEAK, 1000.0, 6.0, 1.41))
        assertEquals(6.0, c.db(1000.0), 1e-9)
        assertEquals(0.0, c.db(20.0), 0.01)
        assertEquals(0.0, c.db(20_000.0), 0.05)
    }

    @Test fun `a shelf has half its gain at its frequency and all of it at its end`() {
        val low = curve(EqBand(EqBandType.LOW_SHELF, 105.0, 6.4, 0.7))
        assertEquals(6.4, low.db(1.0), 0.01)
        assertEquals(3.2, low.db(105.0), 1e-6)
        assertEquals(0.0, low.db(20_000.0), 0.01)
        val high = curve(EqBand(EqBandType.HIGH_SHELF, 8000.0, -4.0, 0.7))
        assertEquals(0.0, high.db(20.0), 0.01)
        assertEquals(-2.0, high.db(8000.0), 1e-6)
        assertEquals(-4.0, high.db(23_999.0), 0.01)
    }

    @Test fun `the automatic preamp is minus the highest point`() {
        // So narrow that it falls between the steps of the search.
        assertEquals(-9.0, curve(EqBand(EqBandType.PEAK, 3333.0, 9.0, 30.0)).preamp, 1e-9)
        val both = curve(EqBand(EqBandType.PEAK, 1000.0, 6.0, 1.0), EqBand(EqBandType.PEAK, 1000.0, 4.0, 1.0))
        assertEquals(-10.0, both.preamp, 1e-9)
    }

    @Test fun `the automatic preamp never makes the sound louder`() {
        assertEquals(0.0, curve(EqBand(EqBandType.PEAK, 1000.0, -6.0, 1.0)).preamp, 1e-9)
        assertEquals(0.0, curve().preamp, 0.0)
    }

    @Test fun `a preamp set by hand is used as it is`() =
        assertEquals(3.0, curve(EqBand(EqBandType.PEAK, 1000.0, 6.0, 1.0), preamp = 3.0).preamp, 0.0)

    @Test fun `bands that the sample rate can't hold are left out`() {
        val band = EqBand(EqBandType.PEAK, 12_000.0, 6.0, 1.0)
        assertNull(Biquad.of(band, 24_000))
        val c = curve(band, rate = 22_050)
        assertEquals(0.0, c.db(5000.0), 0.0)
        assertEquals(0.0, c.preamp, 0.0)
    }

    @Test fun `a profile survives being saved, and broken text is none`() {
        val profile = EqProfile(listOf(EqBand(EqBandType.LOW_SHELF, 105.0, 6.4, 0.7)), -6.5)
        assertEquals(profile, EqProfile.decode(profile.encode()))
        assertNull(EqProfile.decode(""))
        assertNull(EqProfile.decode("{\"bands\":3}"))
    }

    @Test fun `numbers outside the range are brought back into it`() {
        val wild = EqProfile(List(100) { EqBand(EqBandType.PEAK, 1e9, 500.0, 0.0) }, -500.0).limited()
        assertEquals(EqProfile.MAX_BANDS, wild.bands.size)
        assertEquals(EqBand(EqBandType.PEAK, EqProfile.MAX_HZ, EqProfile.MAX_DB, EqProfile.MIN_Q), wild.bands[0])
        assertEquals(-EqProfile.MAX_DB, wild.preamp!!, 0.0)
    }
}
