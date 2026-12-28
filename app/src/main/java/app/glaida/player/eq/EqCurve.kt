package app.glaida.player.eq

import kotlin.math.max
import kotlin.math.pow

/** What a profile does to each frequency, for the drawing on the screen and for the automatic preamp. */
class EqCurve(profile: EqProfile, private val sampleRate: Int = 48_000) {
    private val bands = profile.bands.filter { it.hz < sampleRate / 2.0 }
    internal val filters = bands.mapNotNull { Biquad.of(it, sampleRate) }

    /** The preamp in dB: the profile's own, or else minus the highest point of the curve. */
    val preamp: Double by lazy { profile.preamp ?: -highest() }

    /** The gain of all bands together, without the preamp. */
    fun db(hz: Double): Double = filters.sumOf { it.db(hz, sampleRate) }

    private fun highest(): Double {
        val top = minOf(HIGHEST_HZ, sampleRate / 2.0)
        val steps = (0..STEPS).map { LOWEST_HZ * (top / LOWEST_HZ).pow(it.toDouble() / STEPS) }
        // A narrow peak can fall between two steps.
        return (steps + bands.map { it.hz }).fold(0.0) { highest, hz -> max(highest, db(hz)) }
    }

    private companion object {
        const val LOWEST_HZ = 10.0
        const val HIGHEST_HZ = 24_000.0
        const val STEPS = 400
    }
}
