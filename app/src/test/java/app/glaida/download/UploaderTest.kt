package app.glaida.download

import app.glaida.data.LrcLib
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class UploaderTest {
    private fun uploader(vararg fields: Pair<String, String>) =
        InfoFetcher.parse("u", JsonObject(fields.associate { (k, v) -> k to JsonPrimitive(v) })).uploader

    private fun song(vararg fields: Pair<String, Any>) =
        InfoFetcher.parse("u", JsonObject(fields.associate { (k, v) -> k to if (v is Int) JsonPrimitive(v) else JsonPrimitive(v as String) })).song

    @Test fun `an uploader's name is shown`() {
        assertEquals("Some Channel", uploader("uploader" to "Some Channel", "channel" to "Other"))
        assertEquals("@djhome", uploader("uploader_id" to "@djhome"))
        assertEquals("DJ @ Home feat. a@b.c", uploader("uploader" to "DJ @ Home feat. a@b.c"))
    }

    @Test fun `lyrics are looked for with the names that the file will have`() {
        assertEquals(
            LrcLib.Song("Paper Boats", "The Lamps", 200_000),
            song("title" to "The Lamps - Paper Boats (Video)", "track" to "Paper Boats", "artist" to "The Lamps", "uploader" to "Label", "duration" to 200),
        )
        // As in the tags: only the channel and its id stand in for an email address, and not the creator or the uploader.
        fun artist(vararg fields: Pair<String, Any>) = song("title" to "Paper Boats", "duration" to 200, *fields)?.artist
        assertEquals("Boats TV", artist("artist" to "a@b.com", "creator" to "The Lamps", "uploader" to "Label", "channel" to "Boats TV"))
        assertEquals("@boats", artist("artist" to "", "uploader" to "Label", "channel" to "a@b.com", "uploader_id" to "@boats"))
        assertEquals("The Lamps", artist("creator" to "The Lamps", "uploader" to "Label"))
        assertEquals(null, artist("uploader" to "a@b.com"))
    }

    @Test fun `nothing is said about lyrics for playlists or without a length`() {
        assertEquals(null, song("_type" to "playlist", "title" to "Boats", "uploader" to "Label", "duration" to 200))
        assertEquals(null, song("title" to "Paper Boats", "artist" to "The Lamps"))
    }

    @Test fun `the songs of a playlist can be looked up if their length is known`() {
        fun entry(vararg fields: Pair<String, Any>) = JsonObject(fields.associate { (k, v) -> k to if (v is Int) JsonPrimitive(v) else JsonPrimitive(v as String) })
        val entries = JsonArray(listOf(entry("title" to "Paper Boats", "uploader" to "a@b.com", "channel" to "The Lamps", "duration" to 200), entry("title" to "[Deleted video]")))
        val info = InfoFetcher.parse("u", JsonObject(mapOf("_type" to JsonPrimitive("playlist"), "entries" to entries)))
        assertEquals(listOf(LrcLib.Song("Paper Boats", "The Lamps", 200_000), null), info.entries.map { it.song })
    }

    // archive.org gives the address of whoever uploaded the item.
    @Test fun `an email address is not shown`() {
        assertEquals("", uploader("uploader" to "someone@example.com"))
        assertEquals("", uploader("uploader" to "someone@example.com", "uploader_id" to "other@example.com"))
        assertEquals("Some Channel", uploader("uploader" to "someone@example.com", "channel" to "Some Channel"))
    }
}
