package app.glaida.player.eq

import kotlinx.serialization.Serializable
import java.io.InputStream
import java.text.Normalizer

/**
 * A preset for a headphone that was chosen: which one, who made it, and the [profile] that it set. Its [filters] are the ones in the
 * list, because some presets only differ in them, and the sliders can be the same for both.
 */
@Serializable
data class EqHeadphone(val name: String, val author: String, val details: String, val profile: EqProfile, val filters: String = "") {
    fun isFrom(headphone: Headphone, preset: Headphone.Preset) =
        name == headphone.name && author == preset.author && details == preset.details && filters == preset.filters
}

/** A headphone in the list, with the presets that people made for it. */
class Headphone(val name: String, val presets: List<Preset>) {
    internal val key = searchKey(name)

    /** [details] says what it was made for or whose measurements it uses. */
    class Preset(val author: String, val details: String, internal val filters: String) {
        internal val key = searchKey(author + details)
        val profile by lazy(LazyThreadSafetyMode.NONE) { EqProfile(filters.split(' ').map(::band)).limited() }

        val source get() = "$author · $details"
    }
}

/** The headphone presets that come with the app, from app/src/main/assets/headphones.tsv. */
class HeadphoneList(val all: List<Headphone>) {
    /** The headphones with every word of [query] in their name, or in the source of a preset. The closest names come first. */
    fun search(query: String): List<Headphone> {
        val words = query.split(' ').map(::searchKey).filter { it.isNotEmpty() }
        if (words.isEmpty()) return all
        val phrase = words.joinToString("")
        return all.mapNotNull { headphone ->
            val rest = words.filter { it !in headphone.key }
            if (rest.isEmpty()) return@mapNotNull headphone
            val presets = headphone.presets.filter { p -> rest.all { it in p.key } }
            if (presets.isEmpty()) null else Headphone(headphone.name, presets)
        }.sortedWith(compareBy({ phrase !in it.key }, { it.key.length }))
    }

    companion object {
        const val FILE = "headphones.tsv"

        /** tools/headphones.py writes this format: a line with ">" and the name, and below it one line for each preset. */
        fun read(input: InputStream): HeadphoneList {
            val all = mutableListOf<Headphone>()
            var name: String? = null
            var presets = mutableListOf<Headphone.Preset>()
            fun finish() { name?.let { all += Headphone(it, presets) }; presets = mutableListOf() }
            input.bufferedReader().forEachLine { line ->
                if (line.startsWith(">")) { finish(); name = line.drop(1) }
                else if (!line.startsWith("#")) line.split('\t').let { (author, details, filters) -> presets += Headphone.Preset(author, details, filters) }
            }
            finish()
            return HeadphoneList(all)
        }
    }
}

private val accents = Regex("\\p{Mn}+")

/** Only small letters and digits, so "buds 2", "Buds2" and "BUDS-2" are the same. */
private fun searchKey(text: String): String {
    val plain = if (text.all { it.code < 128 }) text else Normalizer.normalize(text, Normalizer.Form.NFD).replace(accents, "").replace('ø', 'o').replace('Ø', 'o')
    return plain.filter { it.isLetterOrDigit() }.lowercase()
}

/** A filter such as "P8691,3,2.17": its type, frequency, gain and Q. */
private fun band(text: String): EqBand {
    val (hz, db, q) = text.drop(1).split(',').map { it.toDouble() }
    val type = when (text[0]) {
        'P' -> EqBandType.PEAK
        'L' -> EqBandType.LOW_SHELF
        'H' -> EqBandType.HIGH_SHELF
        else -> error("Unknown filter: $text")
    }
    return EqBand(type, hz, db, q)
}
