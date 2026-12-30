package app.glaida.download

import app.glaida.data.P
import app.glaida.data.Settings
import java.net.URI

/**
 * A faster way to download from YouTube. yt-dlp takes the streams of the client "tv_samsung" first, which may only be loaded
 * once an ad would have been over, and needs YouTube's player script. The same streams of "visionos" need neither, but
 * YouTube sometimes refuses them, so a download that [isRefused] is tried again the normal way.
 */
internal object ShortRoute {
    /**
     * Not with cookies, which "visionos" can't use, or a format of the user's own, because it may not have that. A stream from the
     * list is fine, because the quick lookup shows those of "visionos", and one that it doesn't have is tried again.
     */
    fun fits(url: String, o: DownloadOptions, s: Settings): Boolean =
        o.type != "command" && isYouTube(url) && !s[P.cookies] &&
            !(s[P.customFormat] && s[P.customFormatValue].isNotBlank()) && !(s[P.formatSorting] && s[P.formatSortingValue].isNotBlank())

    /** Only "tv_samsung" has surround sound. A video keeps it, and a song is saved in stereo, because asking both takes longer. */
    fun clients(o: DownloadOptions): String = if (o.isAudio) "visionos" else "visionos,tv_samsung"

    /** Whether the normal way may work after this [error] line. Not when the video is gone, or for errors that have nothing to do with YouTube. */
    fun isRefused(error: String): Boolean =
        error.startsWith("ERROR:") && !PlaylistSync.isGone(error) && !isOffline(error) && ("[youtube]" in error || "HTTP Error 403" in error)

    private fun isOffline(error: String) = "No address associated with hostname" in error || "Network is unreachable" in error

    fun isYouTube(url: String): Boolean {
        val host = runCatching { URI(url.trim()).host }.getOrNull()?.lowercase()
        return host == "youtu.be" || host in YOUTUBE_HOSTS
    }
}
