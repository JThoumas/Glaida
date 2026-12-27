package app.glaida.ui.folders

import app.glaida.data.SongDetails.Tag
import app.glaida.data.TagWriter
import org.junit.Assert.assertEquals
import org.junit.Test

class TagFormTest {
    private val one = mapOf(Tag.Title to "One", Tag.Artist to "A", Tag.Album to "X", Tag.Track to "3 of 12", Tag.Disc to "1", Tag.Link to "https://a.b")
    private val two = mapOf(Tag.Title to "Two", Tag.Artist to "A", Tag.Album to "Y", Tag.Disc to "1")

    @Test fun `one song has every field, with what's in it`() {
        val start = TagForm.start(listOf(one))
        assertEquals(TagWriter.EDITABLE, start.keys.toList())
        assertEquals(listOf("One", "3/12", "1", ""), listOf(Tag.Title, Tag.Track, Tag.Disc, Tag.Genre).map(start::get))
    }

    @Test fun `several songs have what they share, and no fields that only fit one`() {
        val start = TagForm.start(listOf(one, two))
        assertEquals(listOf("A", null, "1", ""), listOf(Tag.Artist, Tag.Album, Tag.Disc, Tag.Genre).map(start::get))
        assertEquals(emptySet<Tag>(), start.keys.intersect(setOf(Tag.Title, Tag.Track, Tag.Lyrics)))
    }

    @Test fun `only what's different is saved`() {
        val start = TagForm.start(listOf(one))
        assertEquals(emptyMap<Tag, String>(), TagForm.changes(start, mapOf(Tag.Title to "One ", Tag.Genre to "", Tag.Track to "03/12")))
        assertEquals(mapOf(Tag.Title to "Neu", Tag.Artist to ""), TagForm.changes(start, mapOf(Tag.Title to " Neu", Tag.Artist to " ", Tag.Album to "X")))
    }

    @Test fun `a track can lose its total, and a total alone is nothing`() {
        val start = TagForm.start(listOf(one))
        fun track(text: String) = TagForm.changes(start, mapOf(Tag.Track to text))[Tag.Track]
        assertEquals(listOf("3", "4/12", "", "", "3"), listOf("3", "4/12", "/12", "0/12", "3/0").map(::track))
    }

    @Test fun `where songs differ, an empty field changes nothing`() {
        val start = TagForm.start(listOf(one, two))
        assertEquals(emptyMap<Tag, String>(), TagForm.changes(start, mapOf(Tag.Album to "")))
        assertEquals(mapOf(Tag.Album to "Z", Tag.Artist to ""), TagForm.changes(start, mapOf(Tag.Album to "Z", Tag.Artist to "")))
    }
}
