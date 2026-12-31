package app.glaida.player.eq

import app.glaida.R
import kotlin.math.pow
import kotlin.math.roundToInt

/** The ten sliders of the Graphic tab. They're filters like any others, only with a fixed frequency and width. */
object SimpleEq {
    const val MAX_DB = 12.0
    private const val Q = 1.41

    /** Each is one octave above the one before. */
    val HZ = List(10) { 31.25 * (1 shl it) }
    val LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    val FLAT = profile(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)

    /** With the ids of their names. */
    val PRESETS = listOf(
        R.string.preset_flat to FLAT,
        R.string.preset_bass to profile(6.0, 5.5, 4.0, 2.0, 0.5, 0.0, 0.0, 0.0, 0.0, 0.0),
        R.string.preset_treble to profile(0.0, 0.0, 0.0, 0.0, 0.0, 0.5, 2.0, 4.0, 5.5, 6.0),
        R.string.preset_vocal to profile(-3.0, -2.5, -1.5, 0.5, 2.5, 3.5, 3.5, 2.5, 0.5, -1.0),
        R.string.preset_loudness to profile(5.5, 4.5, 2.5, 0.0, -1.0, -1.0, 0.0, 2.0, 4.0, 5.0),
    )

    fun profile(vararg db: Double) = EqProfile(HZ.mapIndexed { i, hz -> EqBand(EqBandType.PEAK, hz, db[i], Q) })

    /** [profile] if it fits the sliders, and otherwise the flat one. A preamp set by hand stays. */
    fun fit(profile: EqProfile): EqProfile =
        if (profile.bands.map { it.hz } == HZ) profile(*DoubleArray(HZ.size) { snap(profile.bands[it].db) }).copy(preamp = profile.preamp).limited() else FLAT

    /** The sliders that sound most like [profile]. They're too coarse for the same sound, mainly with narrow filters. */
    fun closest(profile: EqProfile): EqProfile {
        // Not above the last slider, or it would be set too far to make up for its slope there.
        val points = List(91) { 20 * (HZ.last() / 20).pow(it / 90.0) }
        // How far off each point still is.
        val rest = EqCurve(profile).let { curve -> DoubleArray(points.size) { curve.db(points[it]) } }
        val steps = (-MAX_DB * 2).toInt()..(MAX_DB * 2).toInt()
        val curves = HZ.map { hz ->
            steps.map { step -> EqCurve(EqProfile(listOf(EqBand(EqBandType.PEAK, hz, step / 2.0, Q)))).let { curve -> DoubleArray(points.size) { curve.db(points[it]) } } }
        }
        val chosen = IntArray(HZ.size) { steps.indexOf(0) }
        // Neighbors overlap, so each slider is set again until none gets better.
        do {
            var better = false
            for ((i, options) in curves.withIndex()) {
                val now = options[chosen[i]]
                val errors = options.map { option -> rest.indices.sumOf { (rest[it] + now[it] - option[it]).pow(2) } }
                val best = errors.indices.minBy { errors[it] }
                if (errors[best] > errors[chosen[i]] - 1e-6) continue
                for (p in rest.indices) rest[p] += now[p] - options[best][p]
                chosen[i] = best
                better = true
            }
        } while (better)
        return profile(*DoubleArray(HZ.size) { steps.elementAt(chosen[it]) / 2.0 })
    }

    /** The nearest value that a slider can have. */
    fun snap(db: Double): Double = (db.coerceIn(-MAX_DB, MAX_DB) * 2).roundToInt() / 2.0
}
