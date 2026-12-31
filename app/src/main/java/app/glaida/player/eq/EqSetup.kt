package app.glaida.player.eq

import app.glaida.R
import app.glaida.data.UiText
import app.glaida.data.db.EqPreset
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** What's set on the two tabs of the equalizer: Graphic ([simple]) and Parametric ([own], heard when it's [advanced]). Each keeps its own profile, and the one of the open tab is heard. */
@Serializable
data class EqSetup(
    val advanced: Boolean = false, val simple: EqProfile = SimpleEq.FLAT, val own: EqProfile = EqProfile(),
    val simpleHeadphone: EqHeadphone? = null, val ownHeadphone: EqHeadphone? = null,
) {
    /** The profile that's heard. */
    val profile get() = if (advanced) own else simple

    fun with(profile: EqProfile) = if (advanced) copy(own = profile) else copy(simple = profile)

    /** The headphone that was chosen last on the open tab, also when something else is set by now. */
    val headphone get() = if (advanced) ownHeadphone else simpleHeadphone

    /** The headphone whose preset is heard. */
    val heardHeadphone get() = headphone?.takeIf { it.profile == profile }

    /** The [headphone], unless the user has saved the same preset as their own. */
    fun unsavedHeadphone(saved: List<EqPreset>) = headphone?.takeIf { h -> saved.none { it.advanced == advanced && it.profile == h.profile } }

    /** On the Graphic tab, with the sliders that come closest to the preset. */
    fun with(headphone: Headphone, preset: Headphone.Preset): EqSetup {
        val profile = if (advanced) preset.profile else SimpleEq.closest(preset.profile)
        val new = EqHeadphone(headphone.name, preset.author, preset.details, profile, preset.filters)
        return with(profile).let { if (advanced) it.copy(ownHeadphone = new) else it.copy(simpleHeadphone = new) }
    }

    /** The sliders as filters that can be changed further. Those at zero would only be in the way. */
    fun copyToAdvanced() = copy(advanced = true, own = EqProfile(simple.bands.filter { it.db != 0.0 }, simple.preamp))

    /** The name of the preset that sounds like this, or null when it isn't one. */
    fun presetName(saved: List<EqPreset>): UiText? = builtIn(advanced).firstOrNull { it.second == profile }?.let { UiText(it.first) }
        ?: (saved.firstOrNull { it.advanced == advanced && it.profile == profile }?.name ?: heardHeadphone?.name)?.let(UiText::Plain)

    fun encode(): String = json.encodeToString(this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** The start values for text that isn't a setup, such as the empty default. */
        fun decode(text: String): EqSetup = runCatching { json.decodeFromString<EqSetup>(text) }.getOrNull()
            ?.let { it.copy(simple = SimpleEq.fit(it.simple), own = it.own.limited()) } ?: EqSetup()

        fun builtIn(advanced: Boolean): List<Pair<Int, EqProfile>> = if (advanced) listOf(R.string.preset_flat to EqProfile()) else SimpleEq.PRESETS
    }
}
