package app.glaida.download

import app.glaida.data.LrcLib
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs

/**
 * What LRCLIB had for the songs of the last lookups, so that a download doesn't ask again for what the check before it found, or
 * for the same song in another linked folder. It's only kept in memory, up to [maxChars] of lyrics.
 */
internal class RecentLyrics(private val maxChars: Int = 2_000_000, private val now: () -> Long = System::currentTimeMillis) {
    sealed interface Lookup {
        data class Found(val text: String) : Lookup
        data object None : Lookup
        /** [waitMs] is the one of [LrcLib.Answer.Failed]. */
        data class Failed(val waitMs: Long) : Lookup
    }

    /** Lyrics with the [song] that LRCLIB has them for. */
    private class Kept(val song: LrcLib.Song, val text: String, val timed: Boolean)

    /** Held during a request as well, so that two downloads of the same song don't both ask. */
    private val lock = Mutex()
    /** The oldest first. */
    private val kept = ArrayDeque<Kept>()
    private var chars = 0
    /** Songs without lyrics, and when that was. */
    private val without = linkedMapOf<LrcLib.Song, Long>()

    /**
     * The lyrics for [song]. Those from before have to be as clear a match for it as new ones. That there are none only counts for
     * exactly the same song, because one that is known a bit differently can have some.
     */
    suspend fun lookUp(song: LrcLib.Song, search: suspend (String) -> LrcLib.Answer): Lookup = lock.withLock {
        val before = kept.filter { LrcLib.isSame(song, it.song) }
            .minWithOrNull(compareBy({ !it.timed }, { abs(it.song.durationMs - song.durationMs) }))
        if (before != null) return@withLock Lookup.Found(before.text)
        without.values.removeAll { now() - it >= NONE_MS }
        if (song in without) return@withLock Lookup.None
        when (val answer = search(LrcLib.query(song))) {
            is LrcLib.Answer.Failed -> Lookup.Failed(answer.waitMs)
            is LrcLib.Answer.Results -> {
                val (list, clear) = LrcLib.rank(song, answer.list)
                if (clear > 0) Lookup.Found(list[0].also(::keep).text) else Lookup.None.also { without[song] = now() }
            }
        }
    }

    private fun keep(f: LrcLib.Found) {
        kept += Kept(LrcLib.Song(f.title, f.artist, f.durationMs), f.text, f.lyrics.timed)
        chars += f.text.length
        while (chars > maxChars) chars -= kept.removeFirst().text.length
    }

    companion object {
        /** Someone can add lyrics at any time. */
        private const val NONE_MS = 3_600_000L

        /** The one for the whole app. */
        val shared = RecentLyrics()
    }
}
