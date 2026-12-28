package app.glaida.player.eq

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class EqBandType { PEAK, LOW_SHELF, HIGH_SHELF }

/** One filter: its frequency (the middle of the slope for a shelf), its gain, and its width, where a higher [q] is narrower. */
@Serializable
data class EqBand(val type: EqBandType, val hz: Double, val db: Double, val q: Double)

/** What the equalizer does to the sound. Without a [preamp] the volume is lowered just enough for the boosts not to clip. */
@Serializable
data class EqProfile(val bands: List<EqBand> = emptyList(), val preamp: Double? = null) {
    fun encode(): String = json.encodeToString(this)

    /** The same profile with every number inside the range that the filters can handle. */
    fun limited() = EqProfile(
        bands.take(MAX_BANDS).map {
            EqBand(it.type, it.hz.coerceIn(MIN_HZ, MAX_HZ), it.db.coerceIn(-MAX_DB, MAX_DB), it.q.coerceIn(MIN_Q, MAX_Q))
        },
        preamp?.coerceIn(-MAX_DB, MAX_DB),
    )

    companion object {
        const val MAX_BANDS = 64
        const val MIN_HZ = 10.0
        const val MAX_HZ = 24_000.0
        const val MAX_DB = 30.0
        const val MIN_Q = 0.1
        const val MAX_Q = 30.0

        private val json = Json { ignoreUnknownKeys = true }

        /** Null for text that isn't a profile, such as the empty default. */
        fun decode(text: String): EqProfile? = runCatching { json.decodeFromString<EqProfile>(text).limited() }.getOrNull()
    }
}
