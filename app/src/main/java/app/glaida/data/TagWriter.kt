package app.glaida.data

import app.glaida.data.SongDetails.Tag
import app.glaida.update.Python
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.BufferedReader
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.Serializable
import java.util.Timer
import kotlin.concurrent.schedule

/**
 * What to change in a song. A tag that isn't in [tags] stays as it is, and an empty one is removed. A track or disc is "3"
 * or "3/12". [cover] is null to keep the cover.
 */
data class TagChanges(val tags: Map<Tag, String> = emptyMap(), val cover: NewCover? = null) {
    val isEmpty get() = tags.isEmpty() && cover == null
}

/** Can be saved with the page that edits it, for when the phone is turned. */
sealed interface NewCover : Serializable {
    data class Picture(val jpeg: File, val width: Int, val height: Int) : NewCover
    data object None : NewCover
}

/**
 * Writes tags with mutagen, which yt-dlp brings along. One Python runs for all the songs, because starting it takes longer
 * than the writing. Not for several threads at once.
 */
internal class TagWriter(private val python: Python, private val timeoutMs: Long = 5 * 60_000L) : Closeable {
    private var process: Process? = null
    private var answers: BufferedReader? = null

    /** Changes [file] in place, so it should be a copy. Throws when that fails, and the file can be broken then. */
    fun write(file: File, changes: TagChanges) {
        val p = process ?: python.start("-u", "-c", SCRIPT).also { process = it; answers = it.inputStream.bufferedReader() }
        val timer = Timer(true)
        // Ends the wait for an answer too.
        timer.schedule(timeoutMs) { p.destroy() }
        try {
            p.outputStream.write((request(file, changes).toString() + "\n").toByteArray())
            p.outputStream.flush()
            val said = StringBuilder()
            while (true) {
                val line = answers!!.readLine() ?: throw IOException("Python ended: ${said.takeLast(500)}")
                if (!line.startsWith(ANSWER)) { said.appendLine(line); continue }
                val error = Json.parseToJsonElement(line.removePrefix(ANSWER)).jsonObject["error"]?.jsonPrimitive?.contentOrNull ?: return
                throw IOException(error)
            }
        } catch (e: IOException) {
            // The next song gets a new Python if this one is gone.
            if (!p.isAlive) close()
            throw e
        } finally {
            timer.cancel()
        }
    }

    private fun request(file: File, changes: TagChanges): JsonObject = buildJsonObject {
        put("file", file.path)
        putJsonObject("tags") {
            changes.tags.forEach { (tag, value) ->
                require(tag in EDITABLE) { "${tag.label} can't be changed" }
                putJsonObject(tag.name) {
                    put("value", value.trim())
                    // Every name that the tag is read from, or an old value could show up again.
                    putJsonArray("names") { tag.keys.forEach { add(JsonPrimitive(it)) } }
                }
            }
        }
        when (val c = changes.cover) {
            null -> Unit
            NewCover.None -> put("cover", "")
            is NewCover.Picture -> { put("cover", c.jpeg.path); put("width", c.width); put("height", c.height) }
        }
    }

    override fun close() {
        process?.let { p ->
            runCatching { p.outputStream.close() }
            p.destroy()
        }
        process = null
        answers = null
    }

    companion object {
        /** The tags that can be changed, in the order they're shown. */
        val EDITABLE = listOf(
            Tag.Title, Tag.Artist, Tag.Album, Tag.AlbumArtist, Tag.Genre, Tag.Year, Tag.Track, Tag.Disc, Tag.Composer, Tag.Comment, Tag.Lyrics,
        )
        /** Not WAV, because Android doesn't show the tags of these. */
        private val FORMATS = setOf("mp3", "m4a", "mp4", "m4v", "opus", "ogg", "oga", "flac")

        /** Whether the tags of a file with this [name] can be changed. */
        fun canEdit(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in FORMATS

        private const val ANSWER = "glaida:"

        /** Reads a request per line and answers each with a line. Opens the file again at the end to check it. */
        private val SCRIPT = """
            import base64, json, os, sys
            import mutagen
            from mutagen import flac, id3, mp4

            ID3 = {'Title': id3.TIT2, 'Artist': id3.TPE1, 'Album': id3.TALB, 'AlbumArtist': id3.TPE2, 'Genre': id3.TCON,
                   'Year': id3.TDRC, 'Track': id3.TRCK, 'Disc': id3.TPOS, 'Composer': id3.TCOM}
            MP4 = {'Title': '\xa9nam', 'Artist': '\xa9ART', 'Album': '\xa9alb', 'AlbumArtist': 'aART', 'Genre': '\xa9gen',
                   'Year': '\xa9day', 'Track': 'trkn', 'Disc': 'disk', 'Composer': '\xa9wrt', 'Comment': '\xa9cmt', 'Lyrics': '\xa9lyr'}
            VORBIS = {'Title': 'TITLE', 'Artist': 'ARTIST', 'Album': 'ALBUM', 'AlbumArtist': 'ALBUMARTIST', 'Genre': 'GENRE',
                      'Year': 'DATE', 'Track': 'TRACKNUMBER', 'Disc': 'DISCNUMBER', 'Composer': 'COMPOSER', 'Comment': 'COMMENT',
                      'Lyrics': 'LYRICS'}
            TOTALS = {'Track': ('TRACKTOTAL', 'TOTALTRACKS'), 'Disc': ('DISCTOTAL', 'TOTALDISCS')}

            def numbers(value):
                n, _, total = value.partition('/')
                return int(n or 0), int(total or 0)

            def change_id3(tags, name, value, names):
                for key, frame in list(tags.items()):
                    kind = frame.FrameID
                    if kind == 'TXXX':
                        old = frame.desc.upper() in names + list(TOTALS.get(name, ()))
                    elif kind == 'COMM':
                        # iTunes keeps numbers for itself in comments.
                        old = name == 'Comment' and not frame.desc.startswith('iTun')
                    else:
                        old = kind in names
                    if old:
                        del tags[key]
                if not value:
                    return
                if name == 'Comment':
                    tags.add(id3.COMM(encoding=3, lang='eng', desc='', text=[value]))
                elif name == 'Lyrics':
                    tags.add(id3.USLT(encoding=3, lang='eng', desc='', text=value))
                else:
                    tags.add(ID3[name](encoding=3, text=[value]))

            def change_mp4(tags, name, value, names):
                key = MP4[name]
                for k in list(tags.keys()):
                    if k == key or (k.startswith('----:') and k.split(':', 2)[2].upper() in names):
                        del tags[k]
                if value:
                    tags[key] = [numbers(value)] if key in ('trkn', 'disk') else [value]

            def change_vorbis(tags, name, value, names):
                totals = TOTALS.get(name, ())
                for k in {k.upper() for k in tags.keys()} & set(names + list(totals)):
                    del tags[k]
                if value and totals:
                    n, total = numbers(value)
                    tags[VORBIS[name]] = [str(n)]
                    if total:
                        tags[totals[0]] = [str(total)]
                elif value:
                    tags[VORBIS[name]] = [value]

            def picture(data, r):
                p = flac.Picture()
                p.data, p.type, p.mime, p.width, p.height, p.depth = data, 3, 'image/jpeg', r['width'], r['height'], 24
                return p

            def run(r):
                path = os.fsdecode(r['file'].encode())
                song = mutagen.File(path)
                if song is None:
                    raise ValueError('The format is not known')
                length = song.info.length
                if song.tags is None:
                    song.add_tags()
                tags = song.tags
                is_id3 = isinstance(tags, id3.ID3)
                is_mp4 = isinstance(tags, mp4.MP4Tags)
                change = change_id3 if is_id3 else change_mp4 if is_mp4 else change_vorbis
                for name, t in r['tags'].items():
                    change(tags, name, t['value'], t['names'])
                if 'cover' in r:
                    data = None
                    if r['cover']:
                        with open(os.fsdecode(r['cover'].encode()), 'rb') as f:
                            data = f.read()
                    if is_id3:
                        tags.delall('APIC')
                        if data:
                            tags.add(id3.APIC(encoding=0, mime='image/jpeg', type=3, desc='', data=data))
                    elif is_mp4:
                        tags.pop('covr', None)
                        if data:
                            tags['covr'] = [mp4.MP4Cover(data, mp4.MP4Cover.FORMAT_JPEG)]
                    elif isinstance(song, flac.FLAC):
                        song.clear_pictures()
                        if data:
                            song.add_picture(picture(data, r))
                    else:
                        for k in ('METADATA_BLOCK_PICTURE', 'COVERART', 'COVERARTMIME'):
                            if k in tags:
                                del tags[k]
                        if data:
                            tags['METADATA_BLOCK_PICTURE'] = [base64.b64encode(picture(data, r).write()).decode()]
                # Older players don't know version 2.4, so a file with an older one doesn't get it.
                if is_id3 and tags.version[1] < 4 and tags.version > (1, 1):
                    tags.update_to_v23()
                    song.save(v2_version=3)
                else:
                    song.save()
                after = mutagen.File(path)
                if after is None or abs(after.info.length - length) > max(0.1, length / 100):
                    raise ValueError('The song has another length now')

            for line in sys.stdin.buffer:
                try:
                    run(json.loads(line))
                    answer = {}
                except Exception as e:
                    answer = {'error': type(e).__name__ + ': ' + str(e)}
                print('glaida:' + json.dumps(answer), flush=True)
        """.trimIndent()
    }
}
