package app.glaida.ui.history

import app.glaida.data.db.Destination
import app.glaida.data.db.HistoryItem
import app.glaida.data.db.Play
import app.glaida.ui.common.fitsInShare
import app.glaida.ui.common.sharedType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class HistoryListTest {
    private fun saved(id: Long, path: String?, at: Long, title: String = "Song $id", audio: Boolean = true, folder: String = "Mix") =
        HistoryItem(id, title, "u", null, path, folder, audio, 1, at)

    // Newest first, as the database gives them.
    private val downloads = listOf(
        saved(4, null, 40), saved(3, "/m/a.m4a", 30, "New title"), saved(2, "/m/v.mp4", 20, audio = false), saved(1, "/m/a.m4a", 10, "Old title"),
    )
    private val plays = listOf(Play("/m/a.m4a", 50), Play("/x/own video.mkv", 45), Play("/x/own.mp3", 5))

    private fun list(source: Source? = null) = HistoryList.entries(downloads, plays, source)

    @Test fun `without a filter every file is there once, by its latest date`() {
        assertEquals(listOf("/m/a.m4a" to 50L, "/x/own video.mkv" to 45L, null to 40L, "/m/v.mp4" to 20L, "/x/own.mp3" to 5L), list().map { it.path to it.at })
        assertEquals(list().size, list().map { it.key }.distinct().size)
    }

    @Test fun `each filter has its own files and dates`() {
        assertEquals(listOf(null to 40L, "/m/a.m4a" to 30L, "/m/v.mp4" to 20L), list(Source.Downloaded).map { it.path to it.at })
        assertEquals(listOf("/m/a.m4a" to 50L, "/x/own video.mkv" to 45L, "/x/own.mp3" to 5L), list(Source.Played).map { it.path to it.at })
    }

    @Test fun `a download keeps its title, and other files go by their name`() {
        assertEquals(listOf("New title", "own video", "own"), list(Source.Played).map { it.title })
        assertEquals(listOf(false, true, false), list(Source.Played).map { it.video })
    }

    @Test fun `search looks in titles, folder names and what else is known`() {
        assertEquals(listOf("/x/own video.mkv", "/x/own.mp3"), HistoryList.search(list(), " OWN ").map { it.path })
        assertEquals(3, HistoryList.search(list(), "mix").size)
        assertEquals(listOf("/x/own.mp3"), HistoryList.search(list(), "tag") { e -> listOf(null, "Tag".takeIf { e.path == "/x/own.mp3" }) }.map { it.path })
        assertEquals(list(), HistoryList.search(list(), "  "))
    }

    @Test fun `history only removes just what the list shows`() {
        fun song(source: Source?) = HistoryList.removal(list(source).filter { it.path == "/m/a.m4a" }, source)
        assertEquals(HistoryList.Removal(listOf(3, 1), listOf("/m/a.m4a")), song(null))
        assertEquals(HistoryList.Removal(emptyList(), listOf("/m/a.m4a")), song(Source.Played))
        assertEquals(HistoryList.Removal(listOf(3, 1), emptyList()), song(Source.Downloaded))
    }

    // --- the filter sheet ---

    private val music = Destination(id = 1, name = "Music", path = "/m", kind = "any")
    private val pods = Destination(id = 2, name = "Pods", path = "/m/Pods", kind = "any")
    private val zone = ZoneId.of("Europe/Amsterdam")
    private val today = LocalDate.of(2026, 12, 25)

    private fun filter(entries: List<HistoryEntry>, filter: HistoryFilter) =
        HistoryList.filter(entries, filter, listOf(music, pods), today, zone).map { it.path }

    @Test fun `the filter is on once anything differs from the default`() {
        assertFalse(HistoryFilter().on)
        listOf(HistoryFilter(video = false), HistoryFilter(sort = Sort.Title), HistoryFilter(reverse = true), HistoryFilter(time = Time.Today), HistoryFilter(folder = 1))
            .forEach { assertTrue(it.on) }
    }

    @Test fun `audio or video`() {
        assertEquals(list().map { it.path }, filter(list(), HistoryFilter()))
        assertEquals(listOf("/m/a.m4a", null, "/x/own.mp3"), filter(list(), HistoryFilter(video = false)))
        assertEquals(listOf("/x/own video.mkv", "/m/v.mp4"), filter(list(), HistoryFilter(video = true)))
    }

    @Test fun `days start at midnight, and today is one of the last 7 and 30`() {
        fun at(day: Int, month: Int, hour: Int, minute: Int) =
            LocalDateTime.of(2026, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()
        val plays = listOf(
            Play("today", at(25, 12, 0, 0)), Play("yesterday", at(24, 12, 23, 59)),
            Play("6 days ago", at(19, 12, 0, 0)), Play("7 days ago", at(18, 12, 23, 59)),
            Play("29 days ago", at(26, 11, 0, 0)), Play("30 days ago", at(25, 11, 23, 59)),
        )
        fun shown(time: Time) = filter(HistoryList.entries(emptyList(), plays, null), HistoryFilter(time = time))
        assertEquals(plays.map { it.path }, shown(Time.Any))
        assertEquals(plays.take(1).map { it.path }, shown(Time.Today))
        assertEquals(plays.take(3).map { it.path }, shown(Time.Week))
        assertEquals(plays.take(5).map { it.path }, shown(Time.Month))
    }

    @Test fun `a file belongs to the closest saved folder`() {
        val files = listOf("/m/a.mp3", "/m/Mix/b.mp3", "/m/Pods/c.mp3", "/m/Pods 2/d.mp3", "/music/e.mp3")
        val entries = HistoryList.entries(emptyList(), files.mapIndexed { i, f -> Play(f, 10L - i) }, null)
        assertEquals(listOf("/m/a.mp3", "/m/Mix/b.mp3", "/m/Pods 2/d.mp3"), filter(entries, HistoryFilter(folder = 1)))
        assertEquals(listOf("/m/Pods/c.mp3"), filter(entries, HistoryFilter(folder = 2)))
    }

    @Test fun `a download without a file belongs to the folder it was meant for`() {
        val entries = HistoryList.entries(listOf(saved(1, null, 1).copy(destinationId = 2)), emptyList(), null)
        assertEquals(1, filter(entries, HistoryFilter(folder = 2)).size)
        assertEquals(0, filter(entries, HistoryFilter(folder = 1)).size)
    }

    @Test fun `a folder that's no longer saved hides nothing`() {
        assertEquals(list().map { it.path }, filter(list(), HistoryFilter(folder = 9)))
    }

    @Test fun `sorted by date or by the title that's shown, and the other way around`() {
        fun sorted(sort: Sort, reverse: Boolean = false) = HistoryList.sort(list(), sort, reverse) { if (it.path == "/x/own.mp3") "a tag" else it.title }.map { it.at }
        assertEquals(listOf(50L, 45L, 40L, 20L, 5L), sorted(Sort.Date))
        assertEquals(listOf(5L, 20L, 40L, 45L, 50L), sorted(Sort.Date, reverse = true))
        // a tag, New title, own video, Song 2, Song 4
        assertEquals(listOf(5L, 50L, 45L, 20L, 40L), sorted(Sort.Title))
        assertEquals(listOf(40L, 20L, 45L, 50L, 5L), sorted(Sort.Title, reverse = true))
    }

    // --- sharing ---

    @Test fun `several files share the narrowest type`() {
        assertEquals("audio/mpeg", sharedType(listOf("audio/mpeg", "audio/mpeg")))
        assertEquals("audio/*", sharedType(listOf("audio/mpeg", "audio/mp4")))
        assertEquals("*/*", sharedType(listOf("audio/mpeg", "video/mp4")))
    }

    @Test fun `too many files don't fit in one share`() {
        val uri = "content://app.glaida.fileprovider/external/Music/" + "x".repeat(50)
        assertTrue(fitsInShare(List(500) { uri }))
        assertFalse(fitsInShare(List(5000) { uri }))
    }
}
