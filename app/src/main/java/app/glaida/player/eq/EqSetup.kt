package app.glaida.player.eq

import app.glaida.data.db.EqPreset
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** What's set on the two tabs of the equalizer. Each keeps its own profile, and the one of the open tab is heard. */
@Serializable
data class EqSetup(val advanced: Boolean = false, val simple: EqProfile = SimpleEq.FLAT, val own: EqProfile = EqProfile()) {
    /** The profile that's heard. */
    val profile get() = if (advanced) own else simple

    fun with(profile: EqProfile) = if (advanced) copy(own = profile) else copy(simple = profile)

    /** The sliders as filters that can be changed further. Those at zero would only be in the way. */
    fun copyToAdvanced() = copy(advanced = true, own = EqProfile(simple.bands.filter { it.db != 0.0 }))

    /** The name of the preset that sounds like this, or null when it isn't one. */
    fun presetName(saved: List<EqPreset>): String? = builtIn(advanced).firstOrNull { it.second == profile }?.first
        ?: saved.firstOrNull { it.advanced == advanced && it.profile == profile }?.name

    fun encode(): String = json.encodeToString(this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** The start values for text that isn't a setup, such as the empty default. */
        fun decode(text: String): EqSetup = runCatching { json.decodeFromString<EqSetup>(text) }.getOrNull()
            ?.let { it.copy(simple = SimpleEq.fit(it.simple), own = it.own.limited()) } ?: EqSetup()

        fun builtIn(advanced: Boolean): List<Pair<String, EqProfile>> = if (advanced) listOf("Flat" to EqProfile()) else SimpleEq.PRESETS
    }
}
