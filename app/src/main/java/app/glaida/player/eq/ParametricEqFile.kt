package app.glaida.player.eq

import java.io.InputStream

/**
 * Reads the `ParametricEQ.txt` files that AutoEq makes, which are settings for Equalizer APO:
 *
 *     Preamp: -6.1 dB
 *     Filter 1: ON LSC Fc 105 Hz Gain 6.4 dB Q 0.70
 */
object ParametricEqFile {
    /** [skipped] counts the filters that are on but can't be used, such as other types or filters for one side only. */
    data class Result(val profile: EqProfile, val skipped: Int)

    private const val MAX_BYTES = 64 * 1024
    private const val NUMBER = """([-+]?\d[\d.,]*)"""
    private val ignoreCase = RegexOption.IGNORE_CASE
    private val preampLine = Regex("""^\s*Preamp\s*:\s*$NUMBER\s*dB""", ignoreCase)
    private val channelLine = Regex("""^\s*Channel\s*:\s*(.*?)\s*$""", ignoreCase)
    private val filterLine = Regex("""^\s*Filter\s*\d*\s*:\s*ON\s+(\w+)(.*)$""", ignoreCase)
    private val frequency = Regex("""\bFc\s+$NUMBER\s*(k?)Hz""", ignoreCase)
    private val gain = Regex("""\bGain\s+$NUMBER\s*dB""", ignoreCase)
    private val width = Regex("""\bQ\s+$NUMBER""", ignoreCase)
    private val thousands = Regex("""\d{1,2},\d{3}""")

    /** Null when the file is too large or has no filter that can be used. */
    fun read(input: InputStream): Result? {
        val bytes = ByteArray(MAX_BYTES + 1)
        var size = 0
        while (size < bytes.size) {
            val read = input.read(bytes, size, bytes.size - size)
            if (read < 0) break
            size += read
        }
        return if (size > MAX_BYTES) null else parse(String(bytes, 0, size, Charsets.UTF_8))
    }

    fun parse(text: String): Result? {
        var preamp: Double? = null
        var skipped = 0
        var bothSides = true
        val bands = mutableListOf<EqBand>()
        for (line in text.removePrefix("\uFEFF").lineSequence()) {
            preampLine.find(line)?.let { preamp = number(it.groupValues[1]) ?: preamp }
            channelLine.find(line)?.let { bothSides = it.groupValues[1].equals("all", ignoreCase = true) }
            val filter = filterLine.find(line) ?: continue
            val band = if (bothSides) band(filter.groupValues[1], filter.groupValues[2]) else null
            if (band == null || bands.size == EqProfile.MAX_BANDS) skipped++ else bands += band
        }
        return if (bands.isEmpty()) null else Result(EqProfile(bands, preamp).limited(), skipped)
    }

    private fun band(type: String, values: String): EqBand? {
        val shape = when (type.uppercase()) {
            "PK", "PEQ" -> EqBandType.PEAK
            "LSC", "LSQ", "LS" -> EqBandType.LOW_SHELF
            "HSC", "HSQ", "HS" -> EqBandType.HIGH_SHELF
            else -> return null
        }
        val fc = frequency.find(values) ?: return null
        val written = fc.groupValues[1]
        // "10,000 Hz" is 10 kHz, while "62,80 Hz" is a decimal comma.
        val hz = number(if (thousands.matches(written)) written.replace(",", "") else written) ?: return null
        val db = number(gain.find(values)?.groupValues?.get(1)) ?: return null
        val q = number(width.find(values)?.groupValues?.get(1)) ?: return null
        if (hz <= 0 || q <= 0) return null
        return EqBand(shape, if (fc.groupValues[2].isEmpty()) hz else hz * 1000, db, q)
    }

    private fun number(text: String?): Double? = text?.trimEnd('.', ',')?.let {
        if ('.' in it) it.replace(",", "") else it.replace(',', '.')
    }?.toDoubleOrNull()
}
