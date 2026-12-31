package app.glaida.download

import java.net.URI

/** Which songs of a playlist are downloaded, by their [PlaylistEntry.index]. */
internal object PlaylistChoice {
    /** Whether songs can be chosen. A channel's tabs are playlists themselves, and yt-dlp would count in each of them. */
    fun canChoose(info: MediaInfo): Boolean = info.entries.isNotEmpty() && info.entries.all { it.archiveKey != null }

    fun all(info: MediaInfo): Set<Int> = info.entries.mapTo(linkedSetOf()) { it.index }

    /**
     * What's chosen at first. It's everything, but if the user doesn't want [whole] playlists, a link to a video in one only
     * means that video. That's nothing if the playlist doesn't list it.
     */
    fun first(url: String, info: MediaInfo, whole: Boolean): Set<Int> {
        val key = if (whole) null else videoId(url)?.let { PlaylistSync.archiveKey("youtube", it) }
        return if (key == null) all(info) else setOfNotNull(info.entries.firstOrNull { it.archiveKey == key }?.index)
    }

    /** The YouTube video that [url] opens, also if it's the link of a playlist too. */
    internal fun videoId(url: String): String? {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val path = uri.path.orEmpty().trim('/')
        return when (uri.host?.lowercase()) {
            "youtu.be" -> path
            in YOUTUBE_HOSTS -> uri.query.orEmpty().split('&').firstOrNull { it.startsWith("v=") }?.removePrefix("v=")?.takeIf { path == "watch" }
            else -> null
        }?.ifEmpty { null }
    }

    /** Such as "1-5,8", for [DownloadOptions.playlistItems]. */
    fun ranges(chosen: Set<Int>): String {
        val out = mutableListOf<IntRange>()
        for (i in chosen.sorted()) {
            if (out.lastOrNull()?.last == i - 1) out[out.lastIndex] = out.last().first..i else out += i..i
        }
        return out.joinToString(",") { if (it.first == it.last) "${it.first}" else "${it.first}-${it.last}" }
    }

    /** The [entries] with all the words of [query] in their uploader or their title, which [title] gives as it's shown. */
    fun search(entries: List<PlaylistEntry>, query: String, title: (PlaylistEntry) -> String = { it.title }): List<PlaylistEntry> {
        val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return entries.filter { e -> words.all { w -> title(e).contains(w, ignoreCase = true) || e.uploader?.contains(w, ignoreCase = true) == true } }
    }
}
