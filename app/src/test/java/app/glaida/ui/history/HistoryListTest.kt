package app.glaida.ui.history

import app.glaida.data.db.HistoryItem
import app.glaida.data.db.Play
import app.glaida.ui.common.fitsInShare
import app.glaida.ui.common.sharedType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
