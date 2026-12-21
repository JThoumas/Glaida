package app.glaida.data

import app.glaida.data.FolderMove.Entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FolderMoveTest {
    @get:Rule val tmp = TemporaryFolder()

    private val root = "/storage/emulated/0"

    @Test fun movesEveryEntryAndCountsFilesAndFolders() {
        val p = FolderMove.plan(
            "$root/Music", "$root/Songs",
            listOf(Entry("a.m4a", false), Entry("b.opus", false), Entry("Playlist", true)),
            existing = emptySet(), protected = emptySet(),
        )
        assertEquals(2, p.files)
        assertEquals(1, p.folders)
        assertEquals("$root/Songs/a.m4a", p.moves.first { it.from.endsWith("a.m4a") }.to)
        assertTrue(p.kept.isEmpty())
    }

    @Test fun samePathPlansNothing() {
        val p = FolderMove.plan("$root/Music", "$root/Music", listOf(Entry("a.m4a", false)), emptySet(), emptySet())
        assertTrue(p.isEmpty)
    }

    @Test fun clashesGetNumberedSuffixBeforeTheExtension() {
        val p = FolderMove.plan(
            "$root/A", "$root/B",
            listOf(Entry("song.m4a", false), Entry("Mix", true), Entry(".nomedia", false)),
            existing = setOf("song.m4a", "song (1).m4a", "Mix", ".nomedia"), protected = emptySet(),
        )
        val to = p.moves.associate { it.from.substringAfterLast('/') to it.to.substringAfterLast('/') }
        assertEquals("song (2).m4a", to["song.m4a"])
        assertEquals("Mix (1)", to["Mix"])
        assertEquals(".nomedia (1)", to[".nomedia"])
    }

    @Test fun freeNameCases() {
        assertEquals("a.tar (1).gz", FolderMove.freeName("a.tar.gz", false, setOf("a.tar.gz")))
        assertEquals("v1.0 (1)", FolderMove.freeName("v1.0", true, setOf("v1.0")))
        assertEquals("x (3)", FolderMove.freeName("x", false, setOf("x", "x (1)", "x (2)")))
    }

    @Test fun suffixesAreUniqueWithinOnePlan() {
        // "a (1).m4a" moves first under its own name, so the clashing "a.m4a" must skip to (2).
        val p = FolderMove.plan(
            "$root/A", "$root/B", listOf(Entry("a.m4a", false), Entry("a (1).m4a", false)),
            existing = setOf("a.m4a"), protected = emptySet(),
        )
        assertEquals(setOf("$root/B/a (1).m4a", "$root/B/a (2).m4a"), p.moves.map { it.to }.toSet())
    }

    @Test fun newFolderInsideOldStaysPut() {
        // Music -> Music/Lo-fi: the Lo-fi entry holds the target, so it can't move into itself.
        val p = FolderMove.plan(
            "$root/Music", "$root/Music/Lo-fi",
            listOf(Entry("a.m4a", false), Entry("Lo-fi", true)),
            existing = emptySet(), protected = emptySet(),
        )
        assertEquals(listOf("Lo-fi"), p.kept)
        assertEquals(listOf("$root/Music/Lo-fi/a.m4a"), p.moves.map { it.to })
    }

    @Test fun otherSavedFoldersAndTheirParentsStayPut() {
        val p = FolderMove.plan(
            "$root/Music", "$root/Audio",
            listOf(Entry("Podcasts", true), Entry("Shows", true), Entry("Other", true), Entry("PodcastsOld", true)),
            existing = emptySet(),
            protected = setOf("$root/Music/Podcasts", "$root/Music/Shows/Daily"),
        )
        assertEquals(listOf("Podcasts", "Shows"), p.kept)
        assertEquals(listOf("Other", "PodcastsOld"), p.moves.map { it.from.substringAfterLast('/') })
    }

    @Test fun volumes() {
        assertEquals("/storage/emulated/0", FolderMove.volumeOf("/storage/emulated/0/Music/a"))
        assertEquals("/storage/1234-ABCD", FolderMove.volumeOf("/storage/1234-ABCD/Songs"))
        assertEquals("/", FolderMove.volumeOf("/data/local"))
    }

    // --- run(), on real temp folders ---

    private fun file(dir: File, name: String, text: String = name) = File(dir, name).apply { parentFile!!.mkdirs(); writeText(text) }

    @Test fun runMovesFilesAndFolders() {
        val from = tmp.newFolder("from")
        val to = File(tmp.root, "to")
        file(from, "a.m4a")
        file(File(from, "List"), "1.m4a")
        val r = FolderMove.run(FolderMove.scan(from.path, to.path, emptySet()))
        assertEquals(2, r.moved.size)
        assertTrue(r.failed.isEmpty())
        assertEquals("a.m4a", File(to, "a.m4a").readText())
        assertEquals("1.m4a", File(to, "List/1.m4a").readText())
        assertEquals(0, from.list()!!.size)
    }

    @Test fun runFallsBackToCopyWhenRenameFails() {
        val from = tmp.newFolder("from")
        val to = tmp.newFolder("to")
        file(from, "a.m4a", "new")
        file(to, "a.m4a", "old")
        file(File(from, "List"), "1.m4a")
        val r = FolderMove.run(FolderMove.scan(from.path, to.path, emptySet()), rename = { _, _ -> false })
        assertEquals(2, r.moved.size)
        assertEquals("old", File(to, "a.m4a").readText())
        assertEquals("new", File(to, "a (1).m4a").readText())
        assertTrue(File(to, "List/1.m4a").isFile)
        assertFalse(File(from, "a.m4a").exists())
        assertFalse(File(from, "List").exists())
    }

    @Test fun runReportsWhatFailed() {
        val from = tmp.newFolder("from")
        val to = File(tmp.root, "to")
        file(from, "a.m4a")
        file(from, "b.m4a")
        val plan = FolderMove.scan(from.path, to.path, emptySet())
        File(from, "b.m4a").delete() // vanished between asking and moving
        val r = FolderMove.run(plan)
        assertEquals(1, r.moved.size)
        assertEquals(1, r.failed.size)
        assertEquals(2, r.total)
    }

    @Test fun nothingIsPlannedFromAStorageRoot() {
        val entries = listOf(Entry("DCIM", true), Entry("Android", true), Entry("a.m4a", false))
        for (from in listOf(root, "$root/", "/storage/1234-ABCD", "/", "/sdcard", "/storage")) {
            assertTrue(from, FolderMove.plan(from, "$root/Music/Foo", entries, emptySet(), emptySet()).isEmpty)
        }
        assertFalse(FolderMove.plan("$root/Music", "$root/Foo", entries, emptySet(), emptySet()).isEmpty)
    }

    @Test fun isRootCases() {
        assertTrue(FolderMove.isRoot("/storage/emulated/0"))
        assertTrue(FolderMove.isRoot("/storage/1234-ABCD/"))
        assertFalse(FolderMove.isRoot("/storage/emulated/0/Music"))
        assertFalse(FolderMove.isRoot("/storage/1234-ABCD/Songs"))
    }

    @Test fun unfinishedDownloadsStayPut() {
        val p = FolderMove.plan(
            "$root/Music", "$root/Songs",
            listOf(Entry("a.m4a", false), Entry("b.webm.part", false), Entry("b.webm.ytdl", false), Entry("x.part", true)),
            existing = emptySet(), protected = emptySet(),
        )
        assertEquals(listOf("a.m4a", "x.part"), p.moves.map { it.from.substringAfterLast('/') })
    }

    @Test fun aFailedDeleteOfTheOriginalIsReportedAsLeftover() {
        val from = tmp.newFolder("from")
        val to = tmp.newFolder("to")
        file(from, "a.m4a")
        file(File(from, "List"), "1.m4a")
        val r = FolderMove.run(
            FolderMove.scan(from.path, to.path, emptySet()),
            rename = { _, _ -> false },
            delete = { f -> if (f.name == "List") { File(f, "1.m4a").delete(); false } else f.deleteRecursively() },
        )
        assertEquals(2, r.moved.size)
        assertTrue(r.failed.isEmpty())
        assertEquals(listOf("List"), r.leftover.map { it.from.substringAfterLast('/') })
        assertTrue(File(to, "List/1.m4a").isFile)
    }
}
