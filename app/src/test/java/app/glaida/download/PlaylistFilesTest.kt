package app.glaida.download

import app.glaida.data.db.LinkedPlaylist
import app.glaida.data.db.LinkedSong
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class PlaylistFilesTest {
    private fun link(url: String, vararg songs: String) = LinkedPlaylist(destinationId = 1, url = url, title = url, options = "", songs = songs.map { LinkedSong("youtube $it", "$it.m4a") })
    private fun files(vararg names: String, dir: String = "/m") = names.map { File(dir, "$it.m4a") }
    private fun saved(url: String, file: String) = File("/m/$file.m4a") to url

    /** What is deleted with "mine", and how many of its songs stay. */
    private fun choose(
        mine: LinkedPlaylist, there: List<File>, other: LinkedPlaylist? = null, history: List<Pair<File, String>> = emptyList(), before: Set<String> = emptySet(),
    ): Pair<List<String>, Int> {
        val others = listOfNotNull(other?.let { PlaylistFiles.of(it, listOf(there)) })
        return PlaylistFiles.choose(PlaylistFiles.of(mine, listOf(there)), others, history, before).let { r -> r.files.map { it.nameWithoutExtension } to r.staying }
    }

    @Test fun `its songs go, and other files stay`() =
        assertEquals(listOf("a", "b") to 0, choose(link("mine", "a", "b", "gone"), files("a", "b", "own")))

    @Test fun `a song that another playlist has too stays`() {
        assertEquals(listOf("a") to 1, choose(link("mine", "a", "b"), files("a", "b"), link("other", "b")))
        val both = listOf(saved("mine", "b"), saved("other", "b"))
        assertEquals("also if that one forgot it", listOf("a") to 1, choose(link("mine", "a", "b"), files("a", "b"), link("other"), both))
    }

    @Test fun `a file that was there before stays`() {
        assertEquals("as marked", listOf("a") to 1, choose(link("mine", "a", "b"), files("a", "b"), before = setOf("youtube b")))
        assertEquals("from a link of its own", listOf("a") to 1, choose(link("mine", "a", "b"), files("a", "b"), history = listOf(saved("b", "b"))))
        val again = listOf(saved("b", "b"), saved("mine", "b"))
        assertEquals("unless the playlist saved it again", listOf("a", "b") to 0, choose(link("mine", "a", "b"), files("a", "b"), history = again, before = setOf("youtube b")))
    }

    @Test fun `a song that only the history knows goes too, once`() =
        assertEquals(listOf("a", "b") to 0, choose(link("mine", "a"), files("a", "b"), history = listOf(saved("mine", "a"), saved("mine", "b"), saved("mine", "B"))))

    @Test fun `of two files with one name, the one in the nearer folder counts`() {
        val own = files("a", dir = "/m/mine")
        assertEquals(mapOf("youtube a" to own[0]), PlaylistFiles.of(link("mine", "a"), listOf(own, files("A"))).files)
    }

    @Test fun `the archive remembers what was there before`() {
        val archive = "youtube a\n" + PlaylistSync.linesForExisting(listOf("youtube b", "youtube c"))
        assertEquals(setOf("youtube b", "youtube c"), PlaylistSync.hadBefore(PlaylistSync.parseArchive(archive)))
        val left = PlaylistSync.forget(archive, setOf("youtube b"))
        assertEquals("one that is downloaded again is the playlist's", setOf("youtube c"), PlaylistSync.hadBefore(PlaylistSync.parseArchive(left)))
        assertEquals(setOf("youtube a", "youtube c", "before youtube c"), PlaylistSync.parseArchive(left))
    }
}
