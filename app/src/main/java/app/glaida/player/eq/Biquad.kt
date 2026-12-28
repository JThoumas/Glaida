package app.glaida.player.eq

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The numbers of one filter, from the formulas of the W3C Audio EQ Cookbook (https://www.w3.org/TR/audio-eq-cookbook/),
 * already divided by a0.
 */
internal class Biquad(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {
    /** How much louder (or quieter) this makes a tone of [hz]. */
    fun db(hz: Double, sampleRate: Int): Double {
        val w = 2 * PI * hz / sampleRate
        val (c1, s1) = cos(w) to sin(w)
        val (c2, s2) = cos(2 * w) to sin(2 * w)
        fun power(x0: Double, x1: Double, x2: Double) = (x0 + x1 * c1 + x2 * c2).pow(2) + (x1 * s1 + x2 * s2).pow(2)
        return 10 * log10(power(b0, b1, b2) / power(1.0, a1, a2))
    }

    companion object {
        /** Null when the band changes nothing, or can't exist at this sample rate. */
        fun of(band: EqBand, sampleRate: Int): Biquad? {
            if (band.db == 0.0 || band.hz >= sampleRate / 2.0) return null
            val a = 10.0.pow(band.db / 40)
            val w = 2 * PI * band.hz / sampleRate
            val cos = cos(w)
            val alpha = sin(w) / (2 * band.q)
            val slope = 2 * sqrt(a) * alpha
            return when (band.type) {
                EqBandType.PEAK -> of(
                    1 + alpha * a, -2 * cos, 1 - alpha * a,
                    1 + alpha / a, -2 * cos, 1 - alpha / a,
                )
                EqBandType.LOW_SHELF -> of(
                    a * ((a + 1) - (a - 1) * cos + slope), 2 * a * ((a - 1) - (a + 1) * cos), a * ((a + 1) - (a - 1) * cos - slope),
                    (a + 1) + (a - 1) * cos + slope, -2 * ((a - 1) + (a + 1) * cos), (a + 1) + (a - 1) * cos - slope,
                )
                EqBandType.HIGH_SHELF -> of(
                    a * ((a + 1) + (a - 1) * cos + slope), -2 * a * ((a - 1) + (a + 1) * cos), a * ((a + 1) + (a - 1) * cos - slope),
                    (a + 1) - (a - 1) * cos + slope, 2 * ((a - 1) - (a + 1) * cos), (a + 1) - (a - 1) * cos - slope,
                )
            }
        }

        private fun of(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) =
            Biquad(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
    }
}
