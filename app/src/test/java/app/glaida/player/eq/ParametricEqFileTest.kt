package app.glaida.player.eq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ParametricEqFileTest {
    // The format of AutoEq with made-up numbers: its results have no license that allows including them.
    private val sample = """
        Preamp: -6.3 dB
        Filter 1: ON LSC Fc 105 Hz Gain 6.1 dB Q 0.70
        Filter 2: ON PK Fc 221 Hz Gain -2.9 dB Q 0.54
        Filter 3: ON PK Fc 5310 Hz Gain 3.4 dB Q 5.87
        Filter 4: ON HSC Fc 10000 Hz Gain -1.5 dB Q 0.70
    """.trimIndent()

    private val bands = listOf(
        EqBand(EqBandType.LOW_SHELF, 105.0, 6.1, 0.7),
        EqBand(EqBandType.PEAK, 221.0, -2.9, 0.54),
        EqBand(EqBandType.PEAK, 5310.0, 3.4, 5.87),
        EqBand(EqBandType.HIGH_SHELF, 10_000.0, -1.5, 0.7),
    )

    private fun one(line: String) = ParametricEqFile.parse(line)?.profile?.bands?.single()

    @Test fun `reads a file from AutoEq`() {
        val expected = ParametricEqFile.Result(EqProfile(bands, -6.3), 0)
        assertEquals(expected, ParametricEqFile.parse(sample))
        assertEquals(expected, ParametricEqFile.parse("\uFEFF" + sample.replace("\n", "\r\n")))
        assertEquals(expected, ParametricEqFile.read(sample.byteInputStream()))
    }

    @Test fun `filters that are off are left out`() {
        val result = ParametricEqFile.parse(sample.replace("Filter 2: ON", "Filter 2: OFF"))!!
        assertEquals(bands - bands[1], result.profile.bands)
        assertEquals(0, result.skipped)
    }

    @Test fun `reads decimal commas and thousands`() {
        assertEquals(EqBand(EqBandType.PEAK, 62.8, -2.5, 1.41), one("Filter 1: ON PK Fc 62,80 Hz Gain -2,5 dB Q 1,41"))
        assertEquals(10_000.0, one("Filter 1: ON PK Fc 10,000 Hz Gain 2 dB Q 1")!!.hz, 0.0)
        assertEquals(1234.5, one("Filter 1: ON PK Fc 1,234.5 Hz Gain 2 dB Q 1")!!.hz, 0.0)
        assertEquals(1500.0, one("filter: on pk fc 1.5 kHz gain +2 dB q 1")!!.hz, 0.0)
    }

    @Test fun `without a preamp it's automatic`() =
        assertNull(ParametricEqFile.parse("Filter 1: ON PK Fc 100 Hz Gain 2 dB Q 1")!!.profile.preamp)

    @Test fun `counts the filters it can't use`() {
        val result = ParametricEqFile.parse(
            """
            Filter 1: ON PK Fc 100 Hz Gain 2 dB Q 1
            Filter 2: ON HP Fc 20 Hz
            Filter 3: ON PK Fc 100 Hz Gain 2 dB
            Filter 4: ON PK Fc abc Hz Gain 2 dB Q 1
            Filter 5: ON PK Fc 0 Hz Gain 2 dB Q 1
            Channel: L
            Filter 6: ON PK Fc 300 Hz Gain 2 dB Q 1
            Channel: all
            Filter 7: ON PK Fc 400 Hz Gain 2 dB Q 1
            """.trimIndent(),
        )!!
        assertEquals(listOf(100.0, 400.0), result.profile.bands.map { it.hz })
        assertEquals(5, result.skipped)
    }

    @Test fun `other files give nothing`() {
        assertNull(ParametricEqFile.parse(""))
        assertNull(ParametricEqFile.parse("Preamp: -6 dB"))
        assertNull(ParametricEqFile.parse("GraphicEQ: 20 -1.2; 21 -1.3"))
        assertNull(ParametricEqFile.read(ByteArray(5000) { it.toByte() }.inputStream()))
    }

    @Test fun `a huge file is refused`() =
        assertNull(ParametricEqFile.read((sample + "\n" + "# comment\n".repeat(10_000)).byteInputStream()))
}
