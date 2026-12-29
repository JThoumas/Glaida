package app.glaida.download

import app.glaida.data.LrcLib
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class UploaderTest {
    private fun uploader(vararg fields: Pair<String, String>) =
        InfoFetcher.parse("u", JsonObject(fields.associate { (k, v) -> k to JsonPrimitive(v) })).uploader

    @Test fun `an uploader's name is shown`() {
        assertEquals("Some Channel", uploader("uploader" to "Some Channel", "channel" to "Other"))
        assertEquals("@djhome", uploader("uploader_id" to "@djhome"))
        assertEquals("DJ @ Home feat. a@b.c", uploader("uploader" to "DJ @ Home feat. a@b.c"))
    }

    @Test fun `lyrics are looked for with the names that the file will have`() {
        fun song(vararg fields: Pair<String, Any>) = InfoFetcher.parse("u", JsonObject(fields.associate { (k, v) -> k to if (v is Int) JsonPrimitive(v) else JsonPrimitive(v as String) })).song
        assertEquals(
            LrcLib.Song("Paper Boats", "The Lamps", 200_000),
            song("title" to "The Lamps - Paper Boats (Video)", "track" to "Paper Boats", "artist" to "The Lamps", "uploader" to "Label", "duration" to 200),
        )
        assertEquals(LrcLib.Song("Paper Boats", "Label", 0), song("title" to "Paper Boats", "artist" to "a@b.com", "uploader" to "Label"))
        assertEquals(null, song("_type" to "playlist", "title" to "Boats", "uploader" to "Label"))
    }

    // archive.org gives the address of whoever uploaded the item.
    @Test fun `an email address is not shown`() {
        assertEquals("", uploader("uploader" to "someone@example.com"))
        assertEquals("", uploader("uploader" to "someone@example.com", "uploader_id" to "other@example.com"))
        assertEquals("Some Channel", uploader("uploader" to "someone@example.com", "channel" to "Some Channel"))
    }
}
