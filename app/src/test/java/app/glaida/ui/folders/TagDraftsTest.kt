package app.glaida.ui.folders

import app.glaida.data.NewCover
import app.glaida.data.SongDetails.Tag
import app.glaida.data.TagChanges
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

class TagDraftsTest {
    private val songs = mapOf(
        "a" to mapOf(Tag.Title to "One", Tag.Artist to "A", Tag.Album to "X"),
        "b" to mapOf(Tag.Title to "Two", Tag.Artist to "A", Tag.Album to "Y"),
        "c" to mapOf(Tag.Title to "Three", Tag.Artist to "A", Tag.Album to "Y"),
    )
    private val start = TagForm.start(songs.values.toList())
    private fun TagDrafts.type(path: String, vararg tags: Pair<Tag, String>) = with(path, get(path).let { it.copy(typed = it.typed + tags) })
    private fun changed(vararg tags: Pair<Tag, String>) = TagChanges(mapOf(*tags))

    @Test fun `a change on any song is for all of them`() {
        val drafts = TagDrafts().type("b", Tag.Artist to "B").type("c", Tag.Genre to "G")
        assertEquals(songs.mapValues { changed(Tag.Artist to "B", Tag.Genre to "G") }, drafts.changes(songs))
    }

    @Test fun `a separate song keeps the changes so far, and then goes its own way`() {
        val drafts = TagDrafts().type("a", Tag.Artist to "B").separate("a", start).type("a", Tag.Title to "Neu").type("b", Tag.Genre to "G")
        val others = changed(Tag.Artist to "B", Tag.Genre to "G")
        assertEquals(mapOf("a" to changed(Tag.Artist to "B", Tag.Title to "Neu"), "b" to others, "c" to others), drafts.changes(songs))
    }

    @Test fun `a separate song keeps a tag that was left empty because the songs differ`() {
        val drafts = TagDrafts().type("a", Tag.Album to "Z").type("a", Tag.Album to "").separate("a", start)
        assertEquals(emptyMap<String, TagChanges>(), drafts.changes(songs))
        // One that they share was emptied on purpose.
        assertEquals(changed(Tag.Artist to ""), TagDrafts().type("a", Tag.Artist to "").separate("a", start).changes(songs)["a"])
    }

    @Test fun `a song that isn't separate anymore gets what all get`() {
        val drafts = TagDrafts().separate("a", start).type("a", Tag.Artist to "Own").type("b", Tag.Artist to "B").join("a")
        assertEquals(songs.mapValues { changed(Tag.Artist to "B") }, drafts.changes(songs))
    }

    @Test fun `all and separate songs are reverted independently`() {
        val both = TagDrafts().type("a", Tag.Artist to "B").separate("a", start).type("a", Tag.Title to "Neu")
        assertEquals(setOf("b", "c"), both.with("a", TagDraft()).changes(songs).keys)
        assertEquals(mapOf("a" to changed(Tag.Artist to "B", Tag.Title to "Neu")), both.with("b", TagDraft()).changes(songs))
    }

    @Test fun `the cover can differ too`() {
        val drafts = TagDrafts(TagDraft(cover = NewCover.None)).separate("a", start)
        assertEquals(List(3) { NewCover.None }, drafts.changes(songs).values.map { it.cover })
        assertEquals(setOf("b", "c"), drafts.with("a", TagDraft()).changes(songs).keys)
    }

    @Test fun `it's the same after the phone is turned`() {
        val drafts = TagDrafts(TagDraft(cover = NewCover.None)).type("a", Tag.Artist to "B").separate("a", start).join("b")
        val bytes = ByteArrayOutputStream().also { ObjectOutputStream(it).writeObject(drafts) }.toByteArray()
        assertEquals(drafts, ObjectInputStream(ByteArrayInputStream(bytes)).readObject())
    }
}
