package app.glaida.ui.sheet

import app.glaida.data.Storage
import app.glaida.download.FormatInfo
import app.glaida.download.Streams
import java.util.Locale

// How the streams of a song or video are called in the download options.

/** The file that a song is saved as, or what the sound of a video is. */
internal fun audioName(f: FormatInfo): String {
    val codec = f.acodec.orEmpty().lowercase()
    return when {
        codec.startsWith("mp4a") || codec.startsWith("aac") -> "M4A"
        codec.startsWith("opus") -> "Opus"
        codec.startsWith("vorbis") -> "Vorbis"
        codec.startsWith("ec-3") || codec.startsWith("eac3") -> "Dolby Digital Plus"
        codec.startsWith("ac-3") || codec.startsWith("ac3") -> "Dolby Digital"
        codec in setOf("mp3", "flac", "alac") -> codec.uppercase()
        else -> f.ext.uppercase()
    }
}

private val RESOLUTION = Regex("^\\d+p\\d*")

/** Such as "1080p60 · HDR · H.264". */
internal fun videoName(f: FormatInfo): String {
    val codec = f.vcodec.orEmpty().lowercase()
    return listOfNotNull(
        // YouTube calls a wide video 1080p even if it has fewer lines.
        RESOLUTION.find(f.note)?.value ?: if (f.lines > 0) "${f.lines}p${if (f.fps > 30) f.fps else ""}" else null,
        if (f.hdr) "HDR" else null,
        when {
            codec.startsWith("avc") || codec.startsWith("h264") -> "H.264"
            codec.startsWith("hev") || codec.startsWith("hvc") || codec.startsWith("h265") -> "H.265"
            codec.startsWith("vp9") || codec.startsWith("vp09") -> "VP9"
            codec.startsWith("vp8") || codec.startsWith("vp08") -> "VP8"
            codec.startsWith("av01") || codec.startsWith("av1") -> "AV1"
            else -> f.ext.uppercase()
        },
    ).joinToString(" · ")
}

private fun kbps(f: FormatInfo) = if (f.kbps > 0) "${f.kbps} kbps" else null

private fun size(all: List<FormatInfo>): String? =
    if (all.any { it.sizeBytes <= 0 }) null else (if (all.any { it.sizeGuessed }) "about " else "") + Storage.humanSize(all.sumOf { it.sizeBytes })

/** What the download will save, in one line. [kbps] is only for a song that is converted, and a [part] has another size. */
internal fun saved(pick: Streams.Pick, w: Streams.Wish, kbps: String, part: Boolean): String {
    val video = pick.video
    if (!w.audio && video != null) {
        val sound = when {
            pick.audio.size > 1 -> "${pick.audio.size} audio tracks"
            pick.audio.size == 1 -> audioName(pick.audio.single())
            // Which one the user's own format takes can't be told.
            !video.hasAudio && w.custom -> "sound"
            else -> null
        }
        return listOfNotNull(videoName(video) + sound?.let { " + $it" }.orEmpty(), if (part || sound == "sound") null else size(pick.all)).joinToString(" · ")
    }
    val song = pick.audio.first()
    val name = audioName(song)
    // One that has the format already isn't converted.
    if (w.audio && w.convert != "none" && !name.equals(w.convert, ignoreCase = true))
        return listOfNotNull(w.convert.uppercase(), if (kbps.isBlank()) null else "$kbps kbps", "from $name").joinToString(" · ")
    // Of a stream with a picture, only the sound is kept, and how large that is isn't known.
    return listOfNotNull(name, if (song.hasVideo) null else kbps(song), if (part || song.hasVideo) null else size(listOf(song))).joinToString(" · ")
}

internal fun streamTitle(f: FormatInfo): String = if (f.hasVideo) videoName(f) else listOfNotNull(audioName(f), kbps(f)).joinToString(" · ")

/** The rest of what's known about a stream. The language only matters if there are [several]. */
internal fun streamDetails(f: FormatInfo, several: Boolean): String = listOfNotNull(
    size(listOf(f)),
    if (f.hasVideo) kbps(f) else null,
    if (f.hasVideo && f.hasAudio && f.acodec != null) "with sound" else null,
    if (f.sampleRate > 0 && !f.hasVideo) "${(f.sampleRate / 100 / 10.0).toString().removeSuffix(".0")} kHz" else null,
    when (f.channels) { 0 -> null; 1 -> "Mono"; 2 -> "Stereo"; else -> "Surround" }.takeIf { !f.hasVideo },
    f.language?.takeIf { several && it.isNotBlank() }?.let { Locale.forLanguageTag(it).getDisplayName(Locale.ENGLISH).ifBlank { it } },
    // YouTube evens out the volume of these.
    if (f.id.endsWith("-drc")) "Stable volume" else null,
    "ID ${f.id}",
).joinToString(" · ")

/** The streams worth choosing from, best first. The same one in many small parts, or one that nothing is known about, only shows if there's no other. */
internal fun listed(formats: List<FormatInfo>, video: Boolean): List<FormatInfo> {
    val all = formats.filter { if (video) it.hasVideo else it.onlyAudio }
    val known = all.filter { if (video) it.vcodec != null || it.lines > 0 else it.acodec != null }.ifEmpty { all }
    fun kind(f: FormatInfo) = listOf(streamTitle(f.copy(kbps = 0, note = "", fps = 0)), f.hasAudio, f.language)
    val whole = known.filter { !it.inParts }.mapTo(hashSetOf(), ::kind)
    return known.filter { !it.inParts || kind(it) !in whole }.reversed()
}
