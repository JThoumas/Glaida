package app.glaida.data

import java.util.Locale

/** What's known about a file's format. A null field couldn't be read, and is left out of the labels. */
data class Quality(
    val format: String,
    val codec: String? = null,
    val kbps: Int? = null,
    val sampleRateHz: Int? = null,
    /** The shorter side in pixels, so a portrait 1080x1920 clip is 1080p too. Only set for video. */
    val height: Int? = null,
)

/** Turns what `MediaExtractor` reports into a [Quality], and a [Quality] into the player's labels. */
object MediaQuality {
    /** An audio-only file's size without its cover art, over its duration. */
    class FileSize(val bytes: Long, val artBytes: Long, val durationMs: Long)

    /**
     * [fileSize] is only asked for when an audio-only file's track has no usable bitrate. That includes MP3,
     * where the reported value is the first frame's, which is wrong for variable bitrate files.
     */
    fun of(
        fileName: String,
        audioMime: String? = null,
        videoMime: String? = null,
        trackBitRate: Int? = null,
        sampleRateHz: Int? = null,
        width: Int? = null,
        height: Int? = null,
        fileSize: () -> FileSize? = { null },
    ): Quality? {
        if (audioMime == null && videoMime == null) return null
        val isVideo = videoMime != null
        val bps = when {
            isVideo -> null
            audioMime != "audio/mpeg" && trackBitRate != null && trackBitRate > 0 -> trackBitRate.toLong()
            else -> fileSize()?.let(::average)
        }
        return Quality(
            format = fileName.substringAfterLast('.', "").uppercase(Locale.ROOT),
            codec = codecName(videoMime ?: audioMime),
            kbps = bps?.let { ((it + 500) / 1000).toInt() }?.takeIf { it > 0 },
            sampleRateHz = sampleRateHz?.takeIf { it > 0 },
            height = if (isVideo && width != null && height != null) minOf(width, height).takeIf { it > 0 } else null,
        )
    }

    private fun average(s: FileSize): Long? {
        val audio = s.bytes - s.artBytes
        return if (audio > 0 && s.durationMs > 0) audio * 8000 / s.durationMs else null
    }

    /** One line for the mini player: "M4A · 129 kbps", or "MP4 · 1080p" for video. */
    fun short(q: Quality): String =
        listOfNotNull(q.format.ifEmpty { null }, q.height?.let { "${it}p" } ?: kbps(q)).joinToString(" · ")

    /** One label per chip in the classic player. The codec is dropped when it only repeats the format. */
    fun chips(q: Quality): List<String> = listOfNotNull(
        q.format.ifEmpty { null },
        q.codec?.takeIf { !it.equals(q.format, ignoreCase = true) },
        q.height?.let { "${it}p" },
        kbps(q),
        q.sampleRateHz?.let(::kHz),
    )

    /** The modern player's label: "48 kHz  166 kbps  opus", or "48 kHz  1080p  h.264" for video. */
    fun full(q: Quality): String = listOfNotNull(
        q.sampleRateHz?.let(::kHz),
        q.height?.let { "${it}p" } ?: kbps(q),
        (q.codec ?: q.format).lowercase(Locale.ROOT).ifEmpty { null },
    ).joinToString("  ")

    private fun kbps(q: Quality) = q.kbps?.let { "$it kbps" }

    /** 44100 is "44.1 kHz", 48000 is "48 kHz". */
    internal fun kHz(hz: Int): String =
        String.format(Locale.ROOT, "%.2f", hz / 1000.0).trimEnd('0').trimEnd('.') + " kHz"

    internal fun codecName(mime: String?): String? = when (mime) {
        "audio/mp4a-latm" -> "AAC"
        "audio/mpeg" -> "MP3"
        "audio/opus" -> "Opus"
        "audio/vorbis" -> "Vorbis"
        "audio/flac" -> "FLAC"
        "audio/alac" -> "ALAC"
        "audio/raw" -> "PCM"
        "audio/ac3" -> "AC-3"
        "audio/eac3" -> "E-AC-3"
        "audio/3gpp", "audio/amr-wb" -> "AMR"
        "video/avc" -> "H.264"
        "video/hevc" -> "H.265"
        "video/av01" -> "AV1"
        "video/x-vnd.on2.vp9" -> "VP9"
        "video/x-vnd.on2.vp8" -> "VP8"
        "video/mp4v-es" -> "MPEG-4"
        "video/3gpp" -> "H.263"
        else -> null
    }
}
