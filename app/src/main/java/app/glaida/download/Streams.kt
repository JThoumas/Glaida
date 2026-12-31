package app.glaida.download

import app.glaida.data.P
import app.glaida.data.Settings

/**
 * Works out which streams of a song or video yt-dlp will take, so the options can say it before the download. It has to follow
 * the same rules as RequestBuilder. The streams are always in the order of yt-dlp, from worst to best.
 */
internal object Streams {
    /**
     * The only one of YouTube that has video and sound in one, in 360p. "Compatible" would prefer it to separate ones, though its sound
     * is worse and the quick lookup doesn't list it. So it's only for a video that has nothing else.
     */
    const val YOUTUBE_WHOLE = "18"

    /** What the options and settings ask for. [custom] is a format or sorting of the user's own, which can't be worked out. */
    data class Wish(
        val audio: Boolean, val resolution: String, val format: String, val convert: String,
        val compat: Boolean, val av1: Boolean, val allAudio: Boolean, val custom: Boolean, val youtube: Boolean = false,
    ) {
        constructor(url: String, audio: Boolean, resolution: String, format: String, convert: String, s: Settings) : this(
            audio, resolution, format, convert, compat = s[P.videoPreference] == "compat", av1 = s[P.av1Hardware], allAudio = s[P.mergeMultiAudio],
            custom = (s[P.customFormat] && s[P.customFormatValue].isNotBlank()) || (s[P.formatSorting] && s[P.formatSortingValue].isNotBlank()),
            youtube = ShortRoute.isYouTube(url),
        )
    }

    /** What is saved. [video] can have sound of its own, and then there's usually no other [audio]. For a song it's null. */
    data class Pick(val video: FormatInfo?, val audio: List<FormatInfo>) {
        val all get() = listOfNotNull(video) + audio
    }

    /** What yt-dlp takes if the user doesn't choose a stream. Null if that can't be told. */
    fun suggest(formats: List<FormatInfo>, w: Wish): Pick? = when {
        w.custom -> null
        w.audio -> {
            val sound = formats.filter { it.onlyAudio }
            val wanted = if (w.convert != "none" || w.format == "best") null else sound.lastOrNull { if (w.format == "opus") it.acodec == "opus" else it.ext == "m4a" }
            (wanted ?: sound.lastOrNull() ?: whole(formats).lastOrNull())?.let { Pick(null, listOf(it)) }
        }
        else -> {
            val sorted = if (w.compat) formats.sortedWith(COMPATIBLE) else formats
            val worst = w.resolution == "worst"
            val max = w.resolution.toIntOrNull()
            fun fits(f: FormatInfo) = max == null || f.height == 0 || f.height <= max
            val videos = sorted.filter { it.hasVideo && fits(it) && (worst || !w.youtube || it.id != YOUTUBE_WHOLE) && (worst || w.av1 || w.compat || it.vcodec?.contains("av01") == false) }
            val sound = sorted.filter { it.onlyAudio }
            val video = if (worst) videos.firstOrNull() else videos.lastOrNull()
            if (video == null || sound.isEmpty()) {
                whole(sorted).filter(::fits).let { if (worst) it.firstOrNull() else it.lastOrNull() }?.let { if (it.hasVideo) Pick(it, emptyList()) else Pick(null, listOf(it)) }
            } else Pick(
                video,
                when {
                    worst -> sound.take(1)
                    w.allAudio -> sound.reversed()
                    else -> sound.takeLast(1)
                }.takeIf { w.allAudio || !video.hasAudio }.orEmpty(),
            )
        }
    }

    /** The same after the user chose a stream by its ID: a [video], a [sound], both or none. */
    fun choose(formats: List<FormatInfo>, w: Wish, video: String?, sound: String?): Pick? {
        val ownSound = formats.find { it.id == sound }
        if (w.audio) return if (ownSound == null) suggest(formats, w) else Pick(null, listOf(ownSound))
        val ownVideo = formats.find { it.id == video }
        return when {
            ownVideo == null && ownSound == null -> suggest(formats, w)
            ownVideo == null -> suggest(formats.filter { !it.hasAudio || it == ownSound }, w)?.copy(audio = listOf(ownSound!!))
            ownVideo.hasAudio -> Pick(ownVideo, emptyList())
            ownSound != null -> Pick(ownVideo, listOf(ownSound))
            // Not the worst sound either, because a video was chosen.
            else -> Pick(ownVideo, suggest(formats.filter { it.onlyAudio || it == ownVideo }, w.copy(resolution = "best", av1 = true))?.audio.orEmpty())
        }
    }

    /** What to ask yt-dlp for after that. Null leaves it to the preferences. [formats] is empty if they aren't known. */
    fun request(formats: List<FormatInfo>, w: Wish, video: String?, sound: String?): String? = when {
        w.audio -> sound
        video == null && sound == null -> null
        // One with sound can't be combined with another, so there may be no video to add.
        video == null && formats.isNotEmpty() && formats.none { it.hasVideo && !it.hasAudio } -> sound
        video == null -> "${choose(formats, w, null, sound)?.video?.id ?: "bv"}+$sound"
        formats.find { it.id == video }?.hasAudio == true -> video
        sound != null -> "$video+$sound"
        else -> "$video+${if (w.allAudio) "mergeall[vcodec=none]" else "ba"}/$video"
    }

    /** What yt-dlp calls "b": video and sound in one. If a site has only one of the two, that counts. */
    private fun whole(formats: List<FormatInfo>) = formats.filter { it.hasVideo && it.hasAudio }
        .ifEmpty { formats.takeIf { all -> all.none { it.hasVideo } || all.none { it.hasAudio } }.orEmpty() }

    // From best to worst, as in yt-dlp's FormatSorter. An empty one is for everything that isn't in the list, null for what isn't known.
    private val VIDEO_CODECS = order("av0?1", "vp0?9\\.0?2", "vp0?9", "[hx]265|he?vc?", "[hx]264|avc", "vp0?8", "mp4v|h263", "theora", "", null, "none")
    private val AUDIO_CODECS =
        order("[af]lac", "wav|aiff", "opus", "vorbis|ogg", "aac", "mp?4a?", "mp3", "ac-?4", "e-?a?c-?3", "ac-?3", "dts", "", null, "none")
    private val VIDEO_FILES = order("mp4$", "mov$", "webm$", "flv$", "", "none")
    private val AUDIO_FILES = order("m4a", "aac", "mp3", "ogg", "opus", "web[am]", "", "none")

    private fun order(vararg patterns: String?) = patterns.map { it?.let(::Regex) }

    private fun List<Regex?>.rank(value: String?): Int {
        val at = if (value == null) indexOf(null) else indexOfFirst { it != null && it.pattern.isNotEmpty() && it.matchesAt(value.lowercase(), 0) }
        return size - if (at >= 0) at else indexOfFirst { it?.pattern == "" }
    }

    /** Those that are better than [limit] come after everything else, and the best of them last. */
    private fun List<Regex?>.rank(value: String?, limit: String): Int = rank(value).let { if (it <= rank(limit)) it else -it }

    /** "vcodec:h264,res,acodec:aac,ext:mp4:m4a". Whatever is equal stays in the order it had. */
    private val COMPATIBLE = compareBy<FormatInfo>(
        { it.preference?.takeIf { p -> p < -1000 } ?: -1 },
        { it.hasVideo },
        { it.preference ?: -1 },
        { VIDEO_CODECS.rank(it.vcodec, "h264") },
        { it.lines },
        { AUDIO_CODECS.rank(it.acodec, "aac") },
        { VIDEO_FILES.rank(if (it.hasVideo) it.ext else "none") },
        { AUDIO_FILES.rank(if (it.onlyAudio) it.ext else "none") },
    )
}
