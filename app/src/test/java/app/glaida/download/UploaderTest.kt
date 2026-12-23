package app.glaida.download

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

    // archive.org gives the address of whoever uploaded the item.
    @Test fun `an email address is not shown`() {
        assertEquals("", uploader("uploader" to "someone@example.com"))
        assertEquals("", uploader("uploader" to "someone@example.com", "uploader_id" to "other@example.com"))
        assertEquals("Some Channel", uploader("uploader" to "someone@example.com", "channel" to "Some Channel"))
    }
}
