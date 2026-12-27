package app.glaida.data

import androidx.datastore.preferences.core.preferencesOf
import app.glaida.data.SongOrder.Song
import app.glaida.data.db.FolderOrder
import app.glaida.data.db.LinkedPlaylist
import app.glaida.data.db.LinkedSong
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
        assertEquals(MediaFiles.filterAndSort(songs.map { it.file.name }), SongOrder(SongSort.Name).sorted(songs).map { it.file.name })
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
        (SongSort.entries - SongSort.Custom).forEach { assertEquals(it.name, order(it).reversed(), order(it, reverse = true)) }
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

    @Test fun `the saved choice is read, and an unknown one is the original order`() {
        assertEquals(SongOrder(SongSort.Original, false), SongOrder.of(Settings(preferencesOf())))
        assertEquals(SongOrder(SongSort.Name, false), SongOrder.of(Settings(preferencesOf(P.songSort.key to "name"))))
        assertEquals(SongOrder(SongSort.Added, true), SongOrder.of(Settings(preferencesOf(P.songSort.key to "added", P.songSortReverse.key to true))))
        assertEquals(SongSort.Original, SongOrder.of(Settings(preferencesOf(P.songSort.key to "later"))).sort)
        assertTrue(SongSort.entries.map { it.id }.distinct().size == SongSort.entries.size)
        assertFalse(SongOrder().reverse)
    }

    private fun custom(vararg names: String, of: List<Song>) = SongOrder(SongSort.Custom, names = names.toList()).sorted(of).map { it.file.name }

    @Test fun `by hand, new songs go to the end with the oldest first`() {
        val all = listOf(song("a", added = 1), song("b", added = 9), song("c", added = 5), song("d 10", added = 5), song("d 9", added = 5), song("e", added = 2))
        assertEquals(listOf("e", "a", "c", "d 9", "d 10", "b"), custom("e", "a", of = all))
    }

    @Test fun `by hand, a missing file leaves no gap and gets its place back`() {
        assertEquals(listOf("c", "a"), custom("c", "b", "a", of = listOf(song("a"), song("c"))))
        assertEquals(listOf("c", "b", "a"), custom("c", "b", "a", of = listOf(song("a"), song("b"), song("c"))))
    }

    @Test fun `by hand, it stays the same when the folder has moved`() {
        val moved = listOf("a", "b").map { Song(File("/other/$it"), it, null, 0, 0, 0) }
        assertEquals(listOf("b", "a"), custom("b", "a", of = moved))
    }

    @Test fun `a folder's own order goes first only while it's in use`() {
        val s = Settings(preferencesOf(P.songSort.key to "size", P.songSortReverse.key to true))
        assertEquals(SongOrder(SongSort.Custom, false, listOf("b", "a")), SongOrder.of(s, FolderOrder(1, true, listOf("b", "a"))))
        assertEquals(SongOrder(SongSort.Size, true), SongOrder.of(s, FolderOrder(1, false, listOf("b", "a"))))
        assertEquals("never for all folders", SongSort.Original, SongOrder.of(Settings(preferencesOf(P.songSort.key to "custom"))).sort)
    }

    private fun link(vararg names: String) =
        LinkedPlaylist(destinationId = 1, url = "u", title = "t", options = "{}", songs = names.map { LinkedSong("youtube $it", it) })

    private fun original(vararg links: LinkedPlaylist, reverse: Boolean = false, of: List<Song>) =
        SongOrder.of(Settings(preferencesOf(P.songSortReverse.key to reverse)), links = links.toList()).sorted(of).map { it.file.name }

    @Test fun `original goes by the playlists in their order, and a song in two of them is in the first`() {
        val all = listOf("a", "b", "c", "d").map { song(it) }
        assertEquals(listOf("c", "a", "d", "b"), original(link("c", "a"), link("d", "a", "b"), of = all))
        assertEquals(listOf("d", "a", "b", "c"), original(link("d", "a", "b"), link("c", "a"), of = all))
        assertEquals("a song without its file is passed over", listOf("b"), original(link("x", "b"), of = listOf(song("b"))))
    }

    @Test fun `original has other songs after the playlists as they were downloaded, and turns around as a whole`() {
        val all = listOf(song("new", added = 9), song("b"), song("old", added = 2), song("a"))
        assertEquals(listOf("b", "a", "old", "new"), original(link("b", "a"), of = all))
        assertEquals(listOf("new", "old", "a", "b"), original(link("b", "a"), reverse = true, of = all))
        assertEquals(listOf("a", "b", "old", "new"), original(of = all))
    }

    @Test fun `playlists only matter for the original order`() {
        val own = FolderOrder(1, true, listOf("b"))
        assertEquals(listOf("b"), SongOrder.of(Settings(preferencesOf()), own, listOf(link("a"))).names)
        assertEquals(SongOrder(SongSort.Size), SongOrder.of(Settings(preferencesOf(P.songSort.key to "size")), links = listOf(link("a"))))
    }

    @Test fun `the view is read too, and an unknown one is the list`() {
        assertEquals(SongView.List, SongView.of("list"))
        assertEquals(SongView.SmallGrid, SongView.of("small_grid"))
        assertEquals(SongView.List, SongView.of("later"))
        assertEquals(SongView.List, SongView.of(P.songView.default))
    }
}
