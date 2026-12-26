package app.glaida.data

import androidx.datastore.preferences.core.preferencesOf
import app.glaida.data.SongOrder.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SongOrderTest {
    private fun song(name: String, title: String = MediaFiles.baseName(name), artist: String? = null, length: Long = 0, added: Long = 0, size: Long = 0) =
        Song(File("/m/$name"), title, artist, length, added, size)

    private val songs = listOf(
        song("Track 10.m4a", title = "Alpha", artist = "beta", length = 300, added = 20, size = 5),
        song("track 2.opus", title = "Song 12", artist = "Beta 2", length = 100, added = 30, size = 9),
        song("Track 1.mp3", title = "song 3", artist = "Alma", length = 200, added = 10, size = 7),
    )

    private fun order(sort: SongSort, reverse: Boolean = false, of: List<Song> = songs) =
        SongOrder(sort, reverse).sorted(of).map { it.file.name.substringBefore('.') }

    @Test fun `by name as before`() {
        assertEquals(listOf("Track 1", "track 2", "Track 10"), order(SongSort.Name))
        assertEquals(MediaFiles.filterAndSort(songs.map { it.file.name }), SongOrder().sorted(songs).map { it.file.name })
    }

    @Test fun `text goes from A to Z, with numbers in it by their value`() {
        assertEquals(listOf("Track 10", "Track 1", "track 2"), order(SongSort.Title))
        assertEquals(listOf("Track 1", "Track 10", "track 2"), order(SongSort.Artist))
    }

    @Test fun `the newest, longest and largest come first`() {
        assertEquals(listOf("track 2", "Track 10", "Track 1"), order(SongSort.Added))
        assertEquals(listOf("Track 10", "Track 1", "track 2"), order(SongSort.Length))
        assertEquals(listOf("track 2", "Track 1", "Track 10"), order(SongSort.Size))
    }

    @Test fun `every sort can be reversed`() {
        SongSort.entries.forEach { assertEquals(it.name, order(it).reversed(), order(it, reverse = true)) }
    }

    @Test fun `songs without the tag stay last, by name, also in reverse`() {
        val some = listOf(song("x 10.mp3"), song("a.mp3", artist = "A", length = 1), song("x 9.mp3"), song("b.mp3", artist = "B", length = 2))
        assertEquals(listOf("a", "b", "x 9", "x 10"), order(SongSort.Artist, of = some))
        assertEquals(listOf("b", "a", "x 9", "x 10"), order(SongSort.Artist, reverse = true, of = some))
        assertEquals(listOf("b", "a", "x 9", "x 10"), order(SongSort.Length, of = some))
        assertEquals(listOf("a", "b", "x 9", "x 10"), order(SongSort.Length, reverse = true, of = some))
    }

    @Test fun `equal songs go by name`() {
        val same = listOf(song("c 10.mp3", "Same", "One"), song("c 9.mp3", "Same", "One"), song("a.mp3", "Same", "One"))
        SongSort.entries.forEach { assertEquals(it.name, listOf("a", "c 9", "c 10"), order(it, of = same)) }
    }

    @Test fun `artists that differ only by case are the same one`() {
        val same = listOf(song("b.mp3", artist = "abba"), song("a.mp3", artist = "ABBA"), song("c.mp3", artist = "ABBA"))
        assertEquals(listOf("a", "b", "c"), order(SongSort.Artist, of = same))
    }

    @Test fun `only what's in the files' tags has to be read first`() {
        assertEquals(listOf(SongSort.Title, SongSort.Artist, SongSort.Length), SongSort.entries.filter { it.fromTags })
    }

    @Test fun `the saved choice is read, and an unknown one is by name`() {
        assertEquals(SongOrder(SongSort.Name, false), SongOrder.of(Settings(preferencesOf())))
        assertEquals(SongOrder(SongSort.Added, true), SongOrder.of(Settings(preferencesOf(P.songSort.key to "added", P.songSortReverse.key to true))))
        assertEquals(SongSort.Name, SongOrder.of(Settings(preferencesOf(P.songSort.key to "later"))).sort)
        assertTrue(SongSort.entries.map { it.id }.distinct().size == SongSort.entries.size)
        assertFalse(SongOrder().reverse)
    }

    @Test fun `the view is read too, and an unknown one is the list`() {
        assertEquals(SongView.List, SongView.of("list"))
        assertEquals(SongView.SmallGrid, SongView.of("small_grid"))
        assertEquals(SongView.List, SongView.of("later"))
        assertEquals(SongView.List, SongView.of(P.songView.default))
    }
}
