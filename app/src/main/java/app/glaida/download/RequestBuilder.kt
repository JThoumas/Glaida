package app.glaida.download

import android.content.Context
import app.glaida.data.P
import app.glaida.data.Settings
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

object RequestBuilder {

    /** Splits a command line into tokens, honouring single and double quotes. */
    fun tokenize(cmd: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        var any = false
        for (c in cmd) {
            when {
                quote != null -> if (c == quote) quote = null else cur.append(c)
                c == '"' || c == '\'' -> { quote = c; any = true }
                c.isWhitespace() -> if (cur.isNotEmpty() || any) { out += cur.toString(); cur.clear(); any = false }
                else -> cur.append(c)
            }
        }
        if (cur.isNotEmpty() || any) out += cur.toString()
        return out
    }

    /** "sponsor=remove;intro=mark" -> (remove list, mark list) */
    fun sponsorRules(raw: String): Pair<List<String>, List<String>> {
        val rules = raw.split(';').mapNotNull {
            val (k, v) = it.split('=', limit = 2).let { p -> p[0] to p.getOrNull(1) }
            if (k.isBlank() || v == null) null else k to v
        }
        return rules.filter { it.second == "remove" }.map { it.first } to rules.filter { it.second == "mark" }.map { it.first }
    }

    /** [archive] lists what to skip: the global one if it's on, or a linked playlist's own. [short] takes the [ShortRoute]. */
    fun build(
        ctx: Context,
        url: String,
        o: DownloadOptions,
        s: Settings,
        isPlaylist: Boolean,
        archive: File? = if (s[P.archive] && !s[P.privateMode]) Files.archiveFile(ctx) else null,
        temp: File = Files.tempDir(ctx),
        short: Boolean = false,
    ): YoutubeDLRequest {
        val r = YoutubeDLRequest(url)
        r.addOption("--progress")
        r.addOption("--newline")
        r.addOption("--no-mtime")                    // keeps "date added" sensible in Poweramp
        r.addOption("-P", o.destinationPath)
        r.applyNetwork(ctx, s)

        if (o.type == "command") {
            r.addOption("-P", "temp:${temp.absolutePath}")
            r.addOption("--print", "after_move:filepath")
            RequestBuilder.tokenize(o.commandTemplate.orEmpty()).let { if (it.isNotEmpty()) r.addCommands(it) }
            return r
        }

        r.addOption("--print", "after_move:filepath")
        ProgressEvent.request(r) // not above, because a custom command's output is shown as it is
        if (s[P.restrictFilenames]) r.addOption("--restrict-filenames") else r.addOption("--windows-filenames")
        r.addOption("-o", outputTemplate(o, s, isPlaylist))

        // Playlist handling
        if (o.downloadPlaylist) {
            r.addOption("--yes-playlist")
            o.playlistItems?.takeIf { it.isNotBlank() }?.let { r.addOption("--playlist-items", it) }
            r.addOption("--ignore-errors")
        } else r.addOption("--no-playlist")

        archive?.let { r.addOption("--download-archive", it.absolutePath) }

        // Network tuning
        if (s[P.rateLimit] && s[P.maxRate].isNotBlank()) r.addOption("--limit-rate", "${s[P.maxRate].trim()}K")
        if (s[P.aria2c]) {
            r.addOption("--downloader", "libaria2c.so")
            r.addOption("--external-downloader-args", "aria2c:--summary-interval=1")
        } else (s[P.concurrentFragments].toIntOrNull() ?: 1).takeIf { it > 1 }?.let { r.addOption("-N", it) }
        if (s[P.maxFileSize].isNotBlank()) r.addOption("--max-filesize", s[P.maxFileSize].trim())

        // Clip
        if (!o.clipStart.isNullOrBlank() || !o.clipEnd.isNullOrBlank()) {
            r.addOption("--download-sections", "*${o.clipStart?.ifBlank { "0" } ?: "0"}-${o.clipEnd?.ifBlank { "inf" } ?: "inf"}")
            r.addOption("--force-keyframes-at-cuts")
        }

        // SponsorBlock
        if (o.sponsorBlock) {
            val (remove, mark) = sponsorRules(s[P.sponsorBlockRules])
            if (remove.isNotEmpty()) r.addOption("--sponsorblock-remove", remove.joinToString(","))
            if (mark.isNotEmpty()) r.addOption("--sponsorblock-mark", mark.joinToString(","))
        }

        // Metadata & thumbnails
        if (s[P.embedMetadata]) {
            r.addOption("--embed-metadata")
            // The empty default after "|" matters: without it yt-dlp writes "NA" when no field has a value.
            if (o.isAudio) r.addOption("--parse-metadata", "%(release_year,upload_date>%Y|)s:%(meta_date)s")
            // One name per line, and the first that isn't empty or an email address becomes the artist, as on the screen. With
            // none left it's set to empty, because yt-dlp fills a missing artist with the uploader again.
            r.addOption(
                "--parse-metadata",
                "%(artist,creator,uploader|)s\n%(channel|)s\n%(uploader_id|)s\n:^(?:(?:$EMAIL_PATTERN)?\\n)*(?P<meta_artist>.*)",
            )
            if (o.isAudio) r.addOption("--parse-metadata", "%(album,playlist_title|)s:%(meta_album)s")
            else r.addOption("--embed-chapters")
        }
        if (o.saveThumbnail) r.addOption("--write-thumbnail")
        if (o.saveThumbnail || o.embedThumbnail) r.addOption("--convert-thumbnails", "jpg")
        if (o.embedThumbnail) r.addOption("--embed-thumbnail")
        if (s[P.cropArtwork] && o.embedThumbnail && o.isAudio) {
            r.addOption(
                "--ppa",
                "ThumbnailsConvertor+FFmpeg_o:-c:v mjpeg -vf crop=\"'if(gt(ih,iw),iw,ih)':'if(gt(iw,ih),ih,iw)'\"",
            )
        }

        if (o.isAudio) applyAudio(r, o, s) else applyVideo(r, url, o, s)
        // Partial files never land in the music folder. Each choice of streams has its own place, because the files of two streams can
        // have the same name, and yt-dlp would go on with the rest of the other one.
        val streams = Integer.toHexString(listOf("-f", "-S").map(r::getOption).hashCode())
        r.addOption("-P", "temp:${File(temp, streams).absolutePath}")

        // In one option, because yt-dlp only counts the last one for a site.
        val youtube = listOfNotNull(
            "player_client=${ShortRoute.clients(o)}".takeIf { short },
            "skip=translated_subs".takeIf { !o.isAudio && o.subtitles && !s[P.translatedSubs] },
        )
        if (youtube.isNotEmpty()) r.addOption("--extractor-args", "youtube:${youtube.joinToString(";")}")
        return r
    }

    internal fun outputTemplate(o: DownloadOptions, s: Settings, isPlaylist: Boolean): String {
        val dirs = StringBuilder()
        if (s[P.subdirExtractor]) dirs.append("%(extractor)s/")
        if (isPlaylist && o.downloadPlaylist && o.playlistSubfolder) dirs.append("%(playlist_title)s/")
        val prefix = if (isPlaylist && o.downloadPlaylist && s[P.playlistIndexPrefix]) "%(playlist_index)s - " else ""
        val name = s[P.outputTemplate].ifBlank { "%(title).200B" }
        val ext = if (name.contains("%(ext)")) "" else ".%(ext)s"
        return "$dirs$prefix$name$ext"
    }

    /** At which place in the path of a file, counted from the folder, the [outputTemplate] has the playlist's own subfolder. Null without one. */
    internal fun playlistDir(o: DownloadOptions, s: Settings, isPlaylist: Boolean): Int? =
        if (isPlaylist && o.downloadPlaylist && o.playlistSubfolder) (if (s[P.subdirExtractor]) 1 else 0) else null

    // What these two take without a format of the user's own, Streams works out for the options.

    private fun applyAudio(r: YoutubeDLRequest, o: DownloadOptions, s: Settings) {
        r.addOption("-x")
        val custom = s[P.customFormat] && s[P.customFormatValue].isNotBlank()
        when {
            !o.formatId.isNullOrBlank() -> r.addOption("-f", o.formatId)
            custom -> r.addOption("-f", s[P.customFormatValue].trim())
            o.audioConvert != "none" || o.audioFormat == "best" -> r.addOption("-f", "ba/b")
            o.audioFormat == "opus" -> r.addOption("-f", "ba[acodec=opus]/ba/b")
            else -> r.addOption("-f", "ba[ext=m4a]/ba/b")
        }
        if (s[P.formatSorting] && s[P.formatSortingValue].isNotBlank()) {
            r.addOption("-S", s[P.formatSortingValue].trim())
        }
        if (o.audioConvert != "none") {
            r.addOption("--audio-format", o.audioConvert)
            // 0 is the best that the encoder can do.
            r.addOption("--audio-quality", if (o.audioQuality.isBlank()) "0" else "${o.audioQuality}K")
        }
    }

    private fun applyVideo(r: YoutubeDLRequest, url: String, o: DownloadOptions, s: Settings) {
        val compat = s[P.videoPreference] == "compat"
        val h = o.videoQuality.toIntOrNull()
        val hf = if (h != null) "[height<=?$h]" else ""
        val av1 = if (!s[P.av1Hardware] && !compat) "[vcodec!*=av01]" else ""
        val apart = if (ShortRoute.isYouTube(url)) "[format_id!=${Streams.YOUTUBE_WHOLE}]" else ""
        val audioPart = if (s[P.mergeMultiAudio]) "mergeall[vcodec=none]" else "ba"
        if (s[P.mergeMultiAudio]) r.addOption("--audio-multistreams")

        val fmt = when {
            !o.formatId.isNullOrBlank() -> o.formatId
            s[P.customFormat] && s[P.customFormatValue].isNotBlank() -> s[P.customFormatValue].trim()
            o.videoQuality == "worst" -> "wv*+wa/w"
            else -> "bv*$apart$hf$av1+$audioPart/b$hf"
        }
        r.addOption("-f", fmt)

        if (s[P.formatSorting] && s[P.formatSortingValue].isNotBlank()) {
            r.addOption("-S", s[P.formatSortingValue].trim())
        } else if (compat) {
            r.addOption("-S", "vcodec:h264,res,acodec:aac,ext:mp4:m4a")
        }

        when {
            s[P.mergeToMkv] -> r.addOption("--merge-output-format", "mkv")
            compat -> r.addOption("--merge-output-format", "mp4")
        }

        if (o.subtitles) {
            val langs = s[P.subLangs].ifBlank { "en.*" }
            r.addOption("--sub-langs", "$langs,-live_chat")
            if (s[P.autoSubtitles]) r.addOption("--write-auto-subs")
            if (s[P.embedSubtitles]) {
                r.addOption("--embed-subs")
                if (s[P.keepSubtitles]) r.addOption("--write-subs")
            } else r.addOption("--write-subs")
            if (s[P.convertSubs] != "none") r.addOption("--convert-subs", s[P.convertSubs])
        }
    }
}
