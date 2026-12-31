package app.glaida.download

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistChoiceTest {
    private fun entry(i: Int, title: String = "Song $i", uploader: String? = null) = PlaylistEntry(i, title, 100, "youtube id$i", null, uploader)
    private fun info(entries: List<PlaylistEntry>) = MediaInfo("https://www.youtube.com/playlist?list=PL1", "Mix", "", null, 0, true, entries, emptyList())
    private val info = info(List(5) { entry(it + 1) })

    @Test fun `everything is chosen at first`() {
        assertEquals(setOf(1, 2, 3, 4, 5), PlaylistChoice.first("https://www.youtube.com/watch?v=id3&list=PL1", info, whole = true))
        assertEquals(setOf(1, 2, 3, 4, 5), PlaylistChoice.first("https://www.youtube.com/playlist?list=PL1", info, whole = false))
        assertEquals(setOf(1, 2, 3, 4, 5), PlaylistChoice.first("https://soundcloud.com/a/sets/b", info, whole = false))
    }

    @Test fun `without whole playlists a link to a video in one means that video`() {
        for (url in listOf("https://www.youtube.com/watch?v=id3&list=PL1", "https://youtu.be/id3?list=PL1", "https://music.youtube.com/watch?list=PL1&v=id3")) {
            assertEquals(url, setOf(3), PlaylistChoice.first(url, info, whole = false))
        }
        assertEquals(emptySet<Int>(), PlaylistChoice.first("https://youtu.be/gone?list=PL1", info, whole = false))
    }

    @Test fun `finds the video in a link`() {
        assertEquals("a-_1", PlaylistChoice.videoId("https://m.youtube.com/watch?v=a-_1&list=PL1"))
        assertNull(PlaylistChoice.videoId("https://www.youtube.com/playlist?list=PL1&v=x"))
        assertNull(PlaylistChoice.videoId("https://example.com/watch?v=x"))
        assertNull(PlaylistChoice.videoId("not a link"))
    }

    @Test fun `the choice is short and reads back the same`() {
        assertEquals("1-5", PlaylistChoice.ranges(setOf(5, 4, 3, 2, 1)))
        assertEquals("1,3-4,9", PlaylistChoice.ranges(setOf(3, 1, 9, 4)))
        assertEquals("", PlaylistChoice.ranges(emptySet()))
        for (some in listOf(setOf(2), setOf(1, 2, 4), setOf(1, 3, 5), setOf(2, 3, 4, 5))) {
            assertEquals(some, taskItems(info.entries, PlaylistChoice.ranges(some)).map { it.index }.toSet())
        }
    }

    @Test fun `a channel's tabs can't be chosen from`() {
        assertTrue(PlaylistChoice.canChoose(info))
        assertFalse(PlaylistChoice.canChoose(info(listOf(PlaylistEntry(1, "Videos", 0)))))
        assertFalse(PlaylistChoice.canChoose(info(emptyList())))
    }

    @Test fun `search looks at titles and uploaders`() {
        val list = listOf(entry(1, "Paper Boats", "The Lamps"), entry(2, "Harbor", "The Lamps"), entry(3, "Boats", null))
        fun found(q: String) = PlaylistChoice.search(list, q).map { it.index }
        assertEquals(listOf(1, 2, 3), found(" "))
        assertEquals(listOf(1, 3), found("boats"))
        assertEquals(listOf(1), found("lamps BOATS"))
        assertEquals(emptyList<Int>(), found("nothing"))
    }

    @Test fun `search looks at the titles as they're shown`() {
        val list = listOf(entry(1, "Paper Boats"), entry(2, PlaylistEntry.untitled(2)))
        fun found(q: String) = PlaylistChoice.search(list, q) { if (it.isUntitled) "Titel ${it.index}" else it.title }.map { it.index }
        assertEquals(listOf(2), found("titel 2"))
        assertEquals(emptyList<Int>(), found("item"))
        assertEquals(listOf(1), found("paper"))
    }

    @Test fun `reads the picture and the uploader of each song`() {
        val json = """{"_type":"playlist","title":"P","entries":[
            {"id":"a","ie_key":"Youtube","title":"A","channel":"The Lamps","thumbnails":[{"url":"s","width":168},{"url":"m","width":336},{"url":"l","width":1280}]},
            {"id":"b","ie_key":"Youtube","title":"B","uploader":"me@example.com","thumbnails":[{"url":"x"},{"url":"y"}]},
            {"id":"c","ie_key":"Youtube","title":"C","thumbnail":"t"}]}"""
        val entries = InfoFetcher.parse("u", Json.parseToJsonElement(json).jsonObject).entries
        assertEquals(listOf("m", "y", "t"), entries.map { it.thumbnail })
        assertEquals(listOf("The Lamps", null, null), entries.map { it.uploader })
    }
}
