package app.glaida.player.eq

import kotlin.math.roundToInt

/** The ten sliders of the Simple tab. They're filters like any others, only with a fixed frequency and width. */
object SimpleEq {
    const val MAX_DB = 12.0
    private const val Q = 1.41

    /** Each is one octave above the one before. */
    val HZ = List(10) { 31.25 * (1 shl it) }
    val LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    val FLAT = profile(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)

    val PRESETS = listOf(
        "Flat" to FLAT,
        "Bass" to profile(6.0, 5.5, 4.0, 2.0, 0.5, 0.0, 0.0, 0.0, 0.0, 0.0),
        "Treble" to profile(0.0, 0.0, 0.0, 0.0, 0.0, 0.5, 2.0, 4.0, 5.5, 6.0),
        "Vocal" to profile(-3.0, -2.5, -1.5, 0.5, 2.5, 3.5, 3.5, 2.5, 0.5, -1.0),
        "Loudness" to profile(5.5, 4.5, 2.5, 0.0, -1.0, -1.0, 0.0, 2.0, 4.0, 5.0),
    )

    fun profile(vararg db: Double) = EqProfile(HZ.mapIndexed { i, hz -> EqBand(EqBandType.PEAK, hz, db[i], Q) })

    /** [profile] if it fits the sliders, and otherwise the flat one. */
    fun fit(profile: EqProfile): EqProfile =
        if (profile.bands.map { it.hz } == HZ) profile(*DoubleArray(HZ.size) { snap(profile.bands[it].db) }) else FLAT

    /** The nearest value that a slider can have. */
    fun snap(db: Double): Double = (db.coerceIn(-MAX_DB, MAX_DB) * 2).roundToInt() / 2.0
}
