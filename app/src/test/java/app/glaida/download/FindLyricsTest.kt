package app.glaida.download

import android.app.Application
import app.glaida.data.LrcLib.Answer
import app.glaida.data.LrcLib.Found
import app.glaida.data.LrcLib.Song
import app.glaida.data.Lyrics
import app.glaida.data.UiText
import app.glaida.data.db.LinkedSong
import app.glaida.data.english
import app.glaida.download.LyricsResult.Failed
import app.glaida.download.LyricsResult.None
import app.glaida.download.LyricsResult.Saved
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@OptIn(ExperimentalCoroutinesApi::class)
class FindLyricsTest {
    private fun song(title: String, sec: Int = 200) = Song(title, "The Lamps", sec * 1000L)
    private fun found(title: String, sec: Int = 200, text: String = "words of $title") = Found(title, "The Lamps", sec * 1000L, text, Lyrics.parse(text)!!)
    private val asked = mutableListOf<String>()

    private suspend fun find(vararg songs: Song, answer: (String) -> Answer) = findLyrics(songs.toList(), { it }, { asked += it; answer(it) })

    @Test fun `takes only clear matches`() = runTest {
        val (a, b, c) = listOf(song("Paper Boats"), song("Harbor"), song("Tides"))
        val all = Answer.Results(listOf(found("Paper Boats"), found("Harbor", sec = 230), found("Tides (Live)")))
        assertEquals(FoundLyrics(mapOf(a to "words of Paper Boats"), mapOf(a to Saved, b to None, c to None)), find(a, b, c) { all })
    }

    @Test fun `doesn't ask about a song without an artist or a length`() = runTest {
        val songs = listOf(Song("Paper Boats", null, 200_000), song("Harbor", 0))
        assertEquals(FoundLyrics(emptyMap(), songs.associateWith { None }), find(*songs.toTypedArray()) { Answer.Results(emptyList()) })
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun `tells before a download whether a song has lyrics`() = runTest {
        val all = Answer.Results(listOf(found("Paper Boats"), found("Harbor", sec = 230)))
        assertEquals(listOf(Saved, None), listOf(song("Paper Boats"), song("Harbor")).map { hasLyrics(it, { all }, RecentLyrics()) })
        assertEquals(Failed, hasLyrics(song("Paper Boats"), { Answer.Failed(UiText.Plain("No")) }, RecentLyrics()))
    }

    @Test fun `a sync looks up the playlist's songs that have no lyrics`() = runTest {
        val read = mutableListOf<String>()
        suspend fun open(done: Set<String> = emptySet()) = withoutLyrics(
            listOf("Harbor.m4a", "Tides.m4a", "Broken.m4a", "Film.mp4", "Gone.m4a").map { LinkedSong("youtube $it", it) },
            listOf("Harbor.m4a", "Tides.m4a", "Broken.m4a", "Film.mp4", "Own song.m4a").map { File("/Music/$it") }, done,
        ) { read += it.name; if (it.name == "Broken.m4a") error("Can't read") else it.name == "Tides.m4a" }.map { it.name }

        assertEquals(listOf("Harbor.m4a"), open())
        assertEquals(listOf("Harbor.m4a", "Tides.m4a", "Broken.m4a"), read)
        read.clear()
        // Looked up a moment ago.
        assertEquals(emptyList<String>(), open(done = setOf("/music/harbor.m4a")))
        assertEquals(false, "Harbor.m4a" in read)
    }

    @Test fun `a song that got other tags during the lookup doesn't get the lyrics of the old ones`() = runTest {
        val (edited, same, moved) = listOf("Edited.m4a", "Same.m4a", "Moved.m4a").map { File("/Music/$it") }
        val found = listOf(edited, same, moved).associateWith { "words of ${it.name}" }
        val asked = mapOf(edited to song("Harbor"), same to song("Tides"), File("/Old/Moved.m4a") to song("Paper Boats"))

        assertEquals(setOf(same, moved), stillFor(found, asked) { if (it == edited) song("Harbour") else asked.getValue(it) }.keys)
        // One that can't be read any more is for the saving to find out.
        assertEquals(found.keys, stillFor(found, asked) { error("Can't read") }.keys)
    }

    @Test fun `a sync lists the songs of the folder that have no lyrics`() {
        fun entry(i: Int, title: String) = PlaylistEntry(i, title, 200, "youtube $i")
        val entries = listOf(entry(1, "Harbor"), entry(2, "Tides"), entry(3, PlaylistEntry.untitled(3)), entry(4, "Paper Boats"))
        val songs = listOf("Harbor.m4a", "Tides.m4a", "Lanterns.m4a", "Paper Boats.m4a").mapIndexed { i, name -> LinkedSong("youtube ${i + 1}", name) }
        // Downloaded just now, one of them without "Get lyrics".
        val new = listOf(TaskItem(2, "Tides", "youtube 2", ItemStatus.Done), TaskItem(4, "Paper Boats", "youtube 4", ItemStatus.Done, file = "/Music/Paper Boats.m4a"))

        val all = new.withExisting(listOf("/Music/Lanterns.m4a", "/Music/Tides.m4a", "/Music/Harbor.m4a"), songs, entries)
        assertEquals(listOf("Harbor", "Tides", "Lanterns", "Paper Boats"), all.map { it.title })
        assertEquals(listOf(ItemStatus.There, ItemStatus.Done, ItemStatus.There, ItemStatus.Done), all.map { it.status })
        assertEquals(listOf("Harbor", "Tides", "Lanterns", "Paper Boats").map { "/Music/$it.m4a" }, all.map { it.file })
        assertEquals(new, new.withExisting(emptyList(), songs, entries))
    }

    @Test fun `copies of a song count as one with new lyrics`() {
        assertEquals(2, countSongs(listOf("/Music/Harbor.m4a", "/Music/Boats/Harbor.m4a", "/Music/Tides.m4a")))
    }

    @Test fun `stops after two failures in a row`() = runTest {
        val songs = listOf("One", "Two", "Three", "Four", "Five").map { song(it) }
        val f = find(*songs.toTypedArray()) { if ("Two" in it) Answer.Results(listOf(found("Two"))) else Answer.Failed(UiText.Plain("No")) }
        assertEquals(FoundLyrics(mapOf(songs[1] to "words of Two"), songs.associateWith { if (it == songs[1]) Saved else Failed }), f)
        assertEquals(4, asked.size)
    }

    @Test fun `waits once when there are too many requests`() = runTest {
        val f = find(song("Paper Boats")) { if (asked.size == 1) Answer.Failed(UiText.Plain("Busy"), 30_000) else Answer.Results(listOf(found("Paper Boats"))) }
        assertEquals(1, f.texts.size)
        assertEquals(30_000L, currentTime)
    }

    @Test fun `doesn't wait for hours`() = runTest {
        assertEquals(listOf(Failed), find(song("Paper Boats")) { Answer.Failed(UiText.Plain("Busy"), 3_600_000) }.results.values.toList())
        assertEquals(0L, currentTime)
        assertEquals(1, asked.size)
    }

    @Test fun `one song that can't be read doesn't stop the others`() = runTest {
        val songs = listOf(song("Paper Boats"), song("Harbor"), song("Tides"))
        val f = findLyrics(songs, { if (it == songs[1]) error("Broken") else it }, { Answer.Results(songs.map { s -> found(s.title) }) })
        assertEquals(FoundLyrics(mapOf(songs[0] to "words of Paper Boats", songs[2] to "words of Tides"), mapOf(songs[0] to Saved, songs[1] to Failed, songs[2] to Saved)), f)
    }

    @Test fun `keeps what it found when it's canceled`() = runTest {
        val songs = listOf(song("Paper Boats"), song("Harbor"))
        val texts = mutableMapOf<Song, String>()
        val job = launch { findLyrics(songs, { it }, { if ("Harbor" in it) awaitCancellation() else Answer.Results(listOf(found("Paper Boats"))) }, texts) }
        testScheduler.runCurrent()
        job.cancelAndJoin()
        assertEquals(mapOf(songs[0] to "words of Paper Boats"), texts)
    }

    @Test fun `tells about each song as soon as it was looked up`() = runTest {
        val songs = listOf(song("Paper Boats"), song("Harbor", 0), song("Tides"), song("Embers"), song("Lanterns"))
        val told = mutableListOf<Pair<Song, LyricsResult>>()
        findLyrics(songs, { it }, { if ("Boats" in it) Answer.Results(listOf(found("Paper Boats"))) else Answer.Failed(UiText.Plain("No")) }, onResult = { song, result -> told += song to result })
        // It stopped before the last one.
        assertEquals(listOf(songs[0] to Saved, songs[1] to None, songs[2] to Failed, songs[3] to Failed), told)
    }

    @Test fun `says which songs have none`() {
        fun text(saved: Int, without: Int, failed: Int) = lyricsText(List(saved) { Saved } + List(without) { None } + List(failed) { Failed })?.english()
        assertNull(text(1, 0, 0))
        assertNull(text(0, 0, 0))
        assertEquals("no lyrics found", text(0, 1, 0))
        assertEquals("couldn't get lyrics", text(0, 0, 1))
        assertEquals("1 without lyrics", lyricsText(listOf(None), sync = true)?.english())
        assertEquals("3 without lyrics", text(28, 3, 0))
        assertEquals("3 without lyrics · couldn't get lyrics for 2", text(26, 3, 2))
    }

    private val items = listOf("a", "b", "c", null).mapIndexed { i, key -> TaskItem(i + 1, "Song ${i + 1}", key, ItemStatus.Done) }

    @Test fun `matches the files to the songs of the playlist`() {
        // Two folders can have a file with the same name.
        val paths = listOf("/m/A/One.mp3", "/m/B/One.mp3", "/m/Unknown.mp3")
        val told = mapOf("a" to paths[0], "b" to paths[1], "c" to "/m/There before.mp3")
        // One that the folder had already isn't looked up, and one without a key can't be told apart.
        assertEquals(listOf(paths[0], paths[1], null, null), items.withFiles(told, paths.toSet()).map { it.file })
    }

    @Test fun `shows nothing when nobody asked`() {
        assertEquals(items, items.withFiles(mapOf("a" to "/m/One.mp3"), emptySet()))
    }

    @Test fun `a retry starts without results`() {
        assertNull(items[0].copy(file = "/m/One.mp3").reset().file)
    }
}
