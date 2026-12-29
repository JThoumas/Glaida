package app.glaida.data

import android.content.Context
import android.os.SystemClock
import android.util.Log
import app.glaida.BuildConfig
import app.glaida.download.ExistingSongs
import app.glaida.update.UpdateResult
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.random.Random

/**
 * Looks up lyrics on [LRCLIB](https://lrclib.net/docs.md), where anyone can add some. It gets the words that are searched
 * for and the name of the app, and nothing else. Nothing is looked up unless the user asks for it.
 */
object LrcLib {
    /** What's known of a song. [artist] and [durationMs] can be missing (null and 0). */
    data class Song(val title: String, val artist: String?, val durationMs: Long)

    /** Lyrics as LRCLIB has them. [text] is what's saved, and [lyrics] the same for showing it. */
    data class Found(val title: String, val artist: String, val durationMs: Long, val text: String, val lyrics: Lyrics)

    sealed interface Answer {
        data class Results(val list: List<Found>) : Answer
        /** [waitMs] is how long LRCLIB wants no more requests, or 0 if it isn't about that. */
        data class Failed(val message: String, val waitMs: Long = 0) : Answer
    }

    @Serializable
    internal data class Record(
        val trackName: String = "", val artistName: String = "", val duration: Double? = null,
        val instrumental: Boolean = false, val plainLyrics: String? = null, val syncedLyrics: String? = null,
    )

    private class HttpError(val status: Int) : IOException("LRCLIB answered with error $status")

    private const val TAG = "LrcLib"
    /** An answer has up to 20 songs, each with its lyrics in three formats. */
    private const val MAX_BYTES = 4_000_000
    /** Longer texts are left out. They aren't lyrics, and Android closes the app if a page saves much more than this. */
    const val MAX_TEXT = 100_000
    private const val SAME_LENGTH_MS = 2000
    /** LRCLIB asks for requests one after another, with a pause between them. */
    private const val PAUSE_MS = 300L

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val lock = Mutex()
    /** When the next request may start, in the time since the phone started. Guarded by [lock], as is [last]. */
    private var next = 0L
    /** The last search, so that turning the phone or opening the list doesn't repeat it. */
    private var last: Pair<String, List<Found>>? = null

    /** The song in [file], for looking it up. */
    suspend fun song(ctx: Context, file: File): Song = MediaInfo.load(ctx, file).let { Song(it.title, it.artist, it.durationMs) }

    suspend fun search(query: String): Answer = withContext(Dispatchers.IO) {
        lock.withLock {
            last?.let { (q, list) -> if (q == query) return@withLock Answer.Results(list) }
            val wait = next - SystemClock.elapsedRealtime()
            if (wait > PAUSE_MS) return@withLock busy(wait)
            if (wait > 0) delay(wait)
            try {
                val list = parse(get("https://lrclib.net/api/search?q=" + URLEncoder.encode(query, "UTF-8")))
                last = query to list
                Answer.Results(list)
            } catch (e: Exception) {
                ensureActive()
                Log.w(TAG, "Search", e)
                val left = next - SystemClock.elapsedRealtime()
                when {
                    left > PAUSE_MS -> busy(left)
                    UpdateResult.classify(e) == UpdateResult.NoNetwork -> Answer.Failed("No internet connection.")
                    e is HttpError -> Answer.Failed("${e.message}. Try again later.")
                    else -> Answer.Failed("Couldn't get an answer from LRCLIB.")
                }
            }
        }
    }

    private fun busy(ms: Long) = Answer.Failed("LRCLIB is getting too many requests. Try again in ${(ms + 999) / 1000} s.", ms)

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "Glaida/${BuildConfig.VERSION_NAME} (https://github.com/JThoumas/Glaida)")
        // Also ends the request when the user leaves, instead of waiting for its answer.
        val end = launch(start = CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { c.disconnect() } }
        try {
            // Counts as well if it's cancelled before there's an answer.
            next = SystemClock.elapsedRealtime() + PAUSE_MS
            val status = c.responseCode
            next = SystemClock.elapsedRealtime() + (pauseAfter(status, c.getHeaderField("Retry-After"), Random.nextDouble()) ?: PAUSE_MS)
            if (status != HttpURLConnection.HTTP_OK) throw HttpError(status)
            c.inputStream.use(::read)
        } finally {
            end.cancel()
        }
    }

    /** How long LRCLIB wants no requests, in ms, with up to 30% more as it asks for. Null if it doesn't mind. */
    internal fun pauseAfter(status: Int, retryAfter: String?, more: Double): Long? {
        if (status != 429 && status != 503) return null
        val seconds = retryAfter?.trim()?.toLongOrNull()?.coerceIn(1, 86_400) ?: if (status == 429) 60 else 5
        return (seconds * 1000 * (1 + 0.3 * more)).toLong()
    }

    internal fun read(input: InputStream): String {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return bytes.toString("UTF-8")
            bytes.write(buffer, 0, n)
            if (bytes.size() > MAX_BYTES) throw IOException("The answer is too large")
        }
    }

    /** The songs of an answer that have lyrics. One that can't be read doesn't stop the others. */
    internal fun parse(answer: String): List<Found> = (json.parseToJsonElement(answer) as? JsonArray ?: throw IOException("Not a list"))
        .mapNotNull { runCatching { json.decodeFromJsonElement(Record.serializer(), it) }.getOrNull()?.let(::found) }

    private fun found(r: Record): Found? {
        if (r.instrumental) return null
        val all = listOfNotNull(r.syncedLyrics, r.plainLyrics).filter { it.length < MAX_TEXT }.mapNotNull { text -> Lyrics.parse(text)?.let { text.trim() to it } }
        val (text, lyrics) = all.firstOrNull { it.second.timed } ?: all.firstOrNull() ?: return null
        return Found(r.trackName.trim(), r.artistName.trim(), ((r.duration ?: 0.0) * 1000).toLong(), text, lyrics)
    }

    /** Whether enough is known of [song] for a clear match. */
    fun canMatch(song: Song): Boolean = song.durationMs > 0 && readings(song).any { it.artist != null }

    /** Whether both are the same recording, as far as their tags tell. Both need what [canMatch] asks for. */
    fun isSame(a: Song, b: Song): Boolean = isSameLength(a.durationMs, b.durationMs) && readings(a).any { it.isSame(b) }

    /** Timed lyrics for another length would run ahead or behind. */
    fun isSameLength(a: Long, b: Long): Boolean = a > 0 && b > 0 && abs(a - b) <= SAME_LENGTH_MS

    /** The [list] with the clear matches for [song] first and without copies of the same text, and how many of them are clear. */
    fun rank(song: Song, list: List<Found>): Pair<List<Found>, Int> {
        val readings = readings(song)
        fun apart(f: Found) = abs(f.durationMs - song.durationMs)
        // LRCLIB's titles can be those of uploads as well.
        val (clear, others) = list.partition { f -> isSameLength(song.durationMs, f.durationMs) && readings.any { it.isSame(Song(f.title, f.artist, 0)) } }
        val first = clear.sortedWith(compareBy({ !it.lyrics.timed }, ::apart)).distinctBy { it.text }
        return (first + others).distinctBy { it.text } to first.size
    }

    /** One way to read the title and artist of a file, because uploads often have both in the title. */
    internal data class Reading(val title: String, val artist: String?) {
        /**
         * The titles have to be equal without what only describes the upload. So "Live" or "Remix" has to be in both of them
         * or in neither.
         */
        fun isSame(other: Song): Boolean {
            val name = key(title)
            return artist != null && name.isNotEmpty() &&
                readings(other).any { it.artist != null && name == key(it.title) && sameArtist(artist, it.artist) }
        }
    }

    /** What to search for, best first in the order of [readings]. */
    fun query(song: Song): String = readings(song).first().let { r -> listOfNotNull(r.artist?.let { names(it).first() }, r.title).joinToString(" ") }

    internal fun readings(song: Song): List<Reading> {
        val title = title(song.title)
        val artist = song.artist?.let(::artist)?.ifEmpty { null }
        val whole = Reading(title, artist)
        val parts = title.split(DASH, limit = 2).takeIf { p -> p.size == 2 && p.none(String::isBlank) } ?: return listOf(whole)
        val (left, right) = parts
        return when {
            // The title spells the artist better than the name of a channel.
            artist != null && sameArtist(artist, left) -> listOf(Reading(right, left), whole)
            artist != null && sameArtist(artist, right) -> listOf(Reading(left, right), whole)
            // "Title - Live" is all title, but "Artist - Live Forever" isn't.
            ExistingSongs.words(right.lowercase()).all(VERSIONS::contains) -> listOf(whole)
            // The artist can be the channel that uploaded it.
            else -> listOf(Reading(right, left), whole)
        }
    }

    private val DASH = Regex("""\s+[-–—]\s+""")
    private val SPACES = Regex("""\s+""")
    private val TRACK_NUMBER = Regex("""^\d{1,2}(?:\.| -)\s+""")
    /** Words for another recording of a song. */
    private val VERSIONS = setOf(
        "live", "remix", "mix", "acoustic", "unplugged", "sped", "slowed", "nightcore", "reverb", "cover", "karaoke", "instrumental", "demo", "edit", "version",
        "extended", "orchestral", "piano",
    )
    private val GUESTS = Regex("""\s(?:feat|ft|featuring)\b\.?\s[^(\[]*?(?=\s+[-–—]\s|\s*[(\[|]|$)""", RegexOption.IGNORE_CASE)
    private val GUESTS_ONLY = Regex("""\s*(?:feat|ft|featuring|with|prod)\b.*""", RegexOption.IGNORE_CASE)
    private const val REMASTER = """(?:\d{4}\s+)?(?:digital(?:ly)?\s+)?remaster(?:ed)?(?:\s+version)?(?:\s+\d{4})?"""
    private val REMASTER_ONLY = Regex("""\s*$REMASTER\s*""", RegexOption.IGNORE_CASE)
    private val REMASTER_END = Regex("""\s+[-–—]\s+$REMASTER\s*$""", RegexOption.IGNORE_CASE)
    private val YEAR = Regex("""\s*(?:19|20)\d{2}\s*""")
    private val TOPIC = Regex("""\s+-\s+Topic$""")
    private val VEVO = Regex("""\s*VEVO$""")
    private val NEXT_WORD = Regex("""(?<=\p{Ll})(?=\p{Lu})""")
    private val BETWEEN_NAMES = Regex("""\s*[,;]\s*|\s+(?:[&+/x×]|and|vs\.?|feat\.?|ft\.?|featuring)\s+""", RegexOption.IGNORE_CASE)

    /** A title without what describes the upload, the guests, the year or the remaster. */
    internal fun title(raw: String): String = raw.replace(ExistingSongs.YOUTUBE_ID, "").replace(TRACK_NUMBER, "")
        .replace(ExistingSongs.BRACKETS) { m -> if (isExtra(m.groupValues[1])) " " else m.value }
        .replace(ExistingSongs.UPLOAD_PHRASE, " ").replace(REMASTER_END, "").replace(GUESTS, " ")
        .replace(SPACES, " ").trim { it.isWhitespace() || it in "-–—|" }.ifEmpty { raw.trim() }

    private fun isExtra(inBrackets: String): Boolean {
        if (REMASTER_ONLY.matches(inBrackets) || YEAR.matches(inBrackets)) return true
        val words = ExistingSongs.words(inBrackets.lowercase())
        return words.all(ExistingSongs.UPLOAD_WORDS::contains) || (GUESTS_ONLY.matches(inBrackets) && words.none(VERSIONS::contains))
    }

    /** The artist of a channel such as "Some Artist - Topic" or "SomeArtistVEVO". */
    internal fun artist(raw: String): String {
        val name = raw.trim().replace(TOPIC, "").trim()
        return if (VEVO.containsMatchIn(name)) name.replace(VEVO, "").replace(NEXT_WORD, " ") else name
    }

    private fun names(artist: String): List<String> = artist.split(BETWEEN_NAMES).filter { it.isNotBlank() }.ifEmpty { listOf(artist) }

    /** Whether they have a name in common. */
    private fun sameArtist(a: String, b: String): Boolean {
        fun keys(artist: String) = (names(artist) + artist).map(::key).filterTo(hashSetOf()) { it.isNotEmpty() }
        return keys(artist(a)).any(keys(artist(b))::contains)
    }

    /** Without spaces, because channels often leave them out. */
    private fun key(name: String) = ExistingSongs.clean(name).replace(" ", "")
}
