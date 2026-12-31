package app.glaida.data

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.FileDataSource
import androidx.media3.exoplayer.source.BundledExtractorsAdapter
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.CommentFrame
import androidx.media3.extractor.metadata.id3.Id3Util
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.id3.UrlLinkFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import app.glaida.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * What a media file holds besides [MediaInfo], for the song info. It's only read when that's opened, with Media3's
 * parsers, because Android's own reader doesn't know comments, descriptions and lyrics.
 */
@OptIn(UnstableApi::class)
data class SongDetails(
    val tags: Map<Tag, String> = emptyMap(),
    /** The audio codec with its profile, such as "AAC LC". */
    val codec: String? = null,
    val channels: Int? = null,
    /** Only for lossless audio; the others have none. */
    val bitDepth: Int? = null,
    /** Whether the player knows how much silence to skip at the start and the end. */
    val gapless: Boolean = false,
    val cover: Cover? = null,
) {
    /** In the order they're shown. */
    enum class Tag(@StringRes val label: Int, internal vararg val keys: String) {
        Title(R.string.tag_title, "TIT2", "TT2", "TITLE"),
        Track(R.string.tag_track, "TRCK", "TRK", "TRACKNUMBER", "TRACK"),
        Disc(R.string.tag_disc, "TPOS", "TPA", "DISCNUMBER", "DISC"),
        Year(R.string.tag_year, "TDRC", "TYER", "TYE", "DATE", "YEAR"),
        Genre(R.string.tag_genre, "TCON", "TCO", "GENRE"),
        Artist(R.string.tag_artist, "TPE1", "TP1", "ARTIST"),
        Album(R.string.tag_album, "TALB", "TAL", "ALBUM"),
        AlbumArtist(R.string.tag_album_artist, "TPE2", "TP2", "ALBUMARTIST", "ALBUM_ARTIST", "ALBUM ARTIST"),
        Composer(R.string.tag_composer, "TCOM", "TCM", "COMPOSER"),
        Comment(R.string.tag_comment, "COMM", "COMMENT"),
        Description(R.string.tag_description, "DESCRIPTION", "SYNOPSIS"),
        Link(R.string.tag_link, "PURL", "WOAS", "WXXX"),
        Lyrics(R.string.tag_lyrics, "USLT", "LYRICS", "UNSYNCEDLYRICS"),
    }

    /** A cover's picture. [file] is the name of its own file, or null when it's in the song. */
    data class Cover(val width: Int, val height: Int, val type: String, val bytes: Long, val file: String?)

    companion object {
        suspend fun load(ctx: Context, file: File): SongDetails = withContext(Dispatchers.IO) {
            // The queue can still hold a song that was deleted.
            if (!file.isFile) return@withContext SongDetails()
            val d = read(file)
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(file.path)
                // Android knows the tags of some formats that Media3 skips, such as MKV.
                d.copy(tags = (androidTags(r) + d.tags).toSortedMap(), cover = cover(r, file))
            } catch (_: Exception) {
                d.copy(cover = cover(null, file))
            } finally {
                runCatching { r.release() }
            }
        }

        /** The part of [load] that doesn't need Android's reader. */
        internal fun read(file: File): SongDetails {
            val tracks = runCatching { tracks(file) }.getOrDefault(emptyList())
            val audio = tracks.firstOrNull { it.sampleMimeType?.startsWith("audio/") == true }
            val tags = tags(tracks.flatMap { f -> f.metadata?.let { m -> (0 until m.length()).map(m::get) }.orEmpty() }.distinct())
            val description = Mp4Description.read(file)?.let { mapOf(Tag.Description to it) }.orEmpty()
            val mime = audio?.sampleMimeType
            val lossless = mime == "audio/flac" || mime == "audio/alac" || mime == "audio/raw"
            return SongDetails(
                tags = (tags + description).toSortedMap(),
                codec = profile(audio?.codecs) ?: MediaQuality.codecName(mime),
                channels = audio?.channelCount?.takeIf { it > 0 },
                bitDepth = if (lossless) audio?.pcmEncoding?.let(::bits) else null,
                // Opus always says how much to skip, but Media3 keeps that to itself.
                gapless = lossless || mime == "audio/opus" || (audio != null && (audio.encoderDelay > 0 || audio.encoderPadding > 0)),
            )
        }

        private fun profile(codecs: String?): String? = when (codecs) {
            "mp4a.40.2" -> "AAC LC"
            "mp4a.40.5" -> "HE-AAC"
            "mp4a.40.29" -> "HE-AAC v2"
            "mp4a.40.42" -> "xHE-AAC"
            else -> null
        }

        private fun bits(encoding: Int): Int? = when (encoding) {
            C.ENCODING_PCM_8BIT -> 8
            C.ENCODING_PCM_16BIT -> 16
            C.ENCODING_PCM_24BIT -> 24
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 32
            else -> null
        }

        /** Tags from the parsers of ID3 (MP3), MP4 and Vorbis comments (Opus, FLAC), which name them differently. */
        internal fun tags(entries: List<Metadata.Entry>): Map<Tag, String> {
            val found = mutableMapOf<String, MutableList<String>>()
            fun add(key: String, value: String?) {
                val text = value?.replace("\r\n", "\n")?.trim { it.isWhitespace() || it == '\u0000' }
                if (!text.isNullOrEmpty()) found.getOrPut(key.uppercase(Locale.ROOT)) { mutableListOf() } += text
            }
            for (e in entries) when (e) {
                is TextInformationFrame -> e.values.forEach { add(if (e.id == "TXXX") e.description.orEmpty() else e.id, it) }
                // iTunes keeps numbers for itself in comments.
                is CommentFrame -> if (!e.description.startsWith("iTun")) add("COMM", e.text)
                is BinaryFrame -> if (e.id == "USLT") add("USLT", lyrics(e.data))
                is UrlLinkFrame -> add(e.id, e.url)
                is InternalFrame -> add(e.description, e.text)
                is VorbisComment -> add(e.key, e.value)
            }
            val tags = Tag.entries.mapNotNull { tag ->
                val values = tag.keys.flatMap { found[it].orEmpty() }.distinct()
                when (tag) {
                    Tag.Artist, Tag.AlbumArtist, Tag.Composer -> values.joinToString(", ")
                    Tag.Genre -> values.map(::genre).distinct().joinToString(", ")
                    Tag.Track -> values.firstOrNull()?.let { number(it, found["TRACKTOTAL"] ?: found["TOTALTRACKS"]) }
                    Tag.Disc -> values.firstOrNull()?.let { number(it, found["DISCTOTAL"] ?: found["TOTALDISCS"]) }
                    Tag.Year -> values.firstOrNull()?.let(::year)
                    // yt-dlp writes it twice, and one can be cut off. In Opus and FLAC files one of them is the link instead.
                    Tag.Description -> values.filter { it !in found["PURL"].orEmpty() }.maxByOrNull { it.length }
                    else -> values.firstOrNull()
                }?.takeIf { it.isNotEmpty() }?.let { tag to it }
            }.toMap()
            // yt-dlp puts the link in the comment as well.
            return if (tags[Tag.Link] == tags[Tag.Comment]) tags - Tag.Link else tags
        }

        /** "3/12" is "3 of 12", and 0 means it isn't known. */
        private fun number(text: String, total: List<String>?): String? {
            fun known(s: String?) = s?.trim()?.trimStart('0')?.ifEmpty { null }
            val n = known(text.substringBefore('/')) ?: return null
            val of = known(text.substringAfter('/', "")) ?: known(total?.first())
            return if (of == null) n else "$n of $of"
        }

        private fun year(date: String): String = Regex("""^\d{4}(?=$|\d{4}$|-)""").find(date)?.value ?: date

        /** ID3 can hold the number of a genre, as "17" or "(17)". */
        private fun genre(text: String): String =
            Regex("""^\(?(\d{1,3})\)?$""").find(text)?.let { Id3Util.resolveV1Genre(it.groupValues[1].toInt()) } ?: text

        /** An ID3 frame with the text's encoding, a language, a short description and the lyrics. Null when it's broken. */
        private fun lyrics(data: ByteArray): String? {
            val (charset, wide) = when (data.firstOrNull()?.toInt()) {
                0 -> Charsets.ISO_8859_1 to false
                1 -> Charsets.UTF_16 to true
                2 -> Charsets.UTF_16BE to true
                3 -> Charsets.UTF_8 to false
                else -> return null
            }
            val step = if (wide) 2 else 1
            var i = 4
            while (i + step <= data.size) {
                if (data[i] == 0.toByte() && data[i + step - 1] == 0.toByte()) return String(data, i + step, data.size - i - step, charset)
                i += step
            }
            return null
        }

        private fun androidTags(r: MediaMetadataRetriever): Map<Tag, String> = listOf(
            Tag.Title to MediaMetadataRetriever.METADATA_KEY_TITLE,
            Tag.Track to MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER,
            Tag.Disc to MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER,
            Tag.Year to MediaMetadataRetriever.METADATA_KEY_YEAR,
            Tag.Genre to MediaMetadataRetriever.METADATA_KEY_GENRE,
            Tag.Artist to MediaMetadataRetriever.METADATA_KEY_ARTIST,
            Tag.Album to MediaMetadataRetriever.METADATA_KEY_ALBUM,
            Tag.AlbumArtist to MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST,
            Tag.Composer to MediaMetadataRetriever.METADATA_KEY_COMPOSER,
        ).mapNotNull { (tag, key) ->
            val text = r.extractMetadata(key)?.trim()?.ifEmpty { null } ?: return@mapNotNull null
            when (tag) {
                Tag.Track, Tag.Disc -> number(text, null)
                Tag.Year -> year(text).takeIf { it != "0" }
                Tag.Genre -> genre(text)
                else -> text
            }?.let { tag to it }
        }.toMap()

        /** The one that [MediaInfo] shows. A frame of a video isn't a cover. */
        private fun cover(r: MediaMetadataRetriever?, file: File): Cover? {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            fun of(bytes: Long, name: String?) = if (o.outWidth <= 0 || o.outHeight <= 0) null
            else Cover(o.outWidth, o.outHeight, o.outMimeType.orEmpty().substringAfter('/').uppercase(Locale.ROOT), bytes, name)
            r?.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size, o); of(it.size.toLong(), null) }?.let { return it }
            val name = MediaFiles.sidecar(file.name, file.parentFile?.list()?.toList().orEmpty()) ?: return null
            val picture = File(file.parentFile, name)
            BitmapFactory.decodeFile(picture.path, o)
            return of(picture.length(), name)
        }

        /** The formats of the tracks in [file], with the tags. Reads only as far as needed for them. */
        private fun tracks(file: File): List<Format> {
            val uri = Uri.fromFile(file)
            val out = Tracks()
            val source = FileDataSource()
            val parser = BundledExtractorsAdapter(DefaultExtractorsFactory())
            val at = PositionHolder()
            try {
                fun open() {
                    val length = source.open(DataSpec.Builder().setUri(uri).setPosition(at.position).build())
                    parser.init(source, uri, emptyMap(), at.position, at.position + length, out)
                }
                open()
                // A broken file can have a track that never says what it is.
                var turns = 0
                while (!out.complete && turns++ < 5000) when (parser.read(at)) {
                    Extractor.RESULT_END_OF_INPUT -> break
                    Extractor.RESULT_SEEK -> { source.close(); open() }
                }
            } catch (_: Exception) {
                // What was found until then still counts.
            } finally {
                parser.release()
                source.close()
            }
            return out.formats.values.filterNotNull()
        }
    }

    private class Tracks : ExtractorOutput {
        /** Null for a track whose format hasn't been read yet. */
        val formats = linkedMapOf<Int, Format?>()
        private val outputs = mutableMapOf<Int, TrackOutput>()
        private var ended = false
        val complete get() = ended && formats.isNotEmpty() && formats.values.all { it != null }

        override fun track(id: Int, type: Int): TrackOutput = outputs.getOrPut(id) {
            formats[id] = null
            val skip = DiscardingTrackOutput()
            object : TrackOutput by skip {
                override fun format(format: Format) { formats[id] = format }
            }
        }

        override fun endTracks() { ended = true }
        override fun seekMap(seekMap: SeekMap) = Unit
    }
}
