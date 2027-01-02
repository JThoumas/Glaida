package app.glaida.download

import android.app.Application
import app.glaida.data.english
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The lines are what the bundled yt-dlp and aria2c printed on an emulator, with some numbers rounded. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class DownloadProgressTest {
    private var now = 0L
    private fun tracker(vararg items: TaskItem, video: Boolean = false) = ProgressTracker(items.toList(), video) { now }
    private fun item(index: Int, id: String) = TaskItem(index, "Song $id", "youtube $id")
    private val mb = 1024 * 1024L

    private fun ProgressTracker.feed(vararg lines: String) = lines.forEach { assertTrue(it, accept(it)) }
    private fun started(id: String, bytes: Long? = null, format: String = "251", index: Int? = null, count: Int? = null, title: String = "Song $id", list: String = "", cover: String = "", file: String = "") =
        "@glaida-item|${index ?: ""}|${count ?: ""}|Youtube|$id|${bytes ?: ""}|$format|$list\t$cover\t$file\t$title"
    private fun bytes(id: String, done: Long, total: Long?, speed: Double? = null, status: String = "downloading") =
        "@glaida-dl|$id|$status|$done|${total ?: ""}|${speed ?: ""}|"

    // --- one file ---

    @Test fun `it tells where the file goes, whatever is in the title`() {
        val t = tracker()
        assertNull(t.file)
        t.feed(started("a", title = "Song | live\tat home", file = "/m/Song ｜ live at home.webm"))
        assertEquals("/m/Song ｜ live at home.webm", t.file)
        assertEquals("Song | live\tat home", t.view().title)
    }

    @Test fun `a single file shows percent, size, speed and time left`() {
        val t = tracker()
        t.feed(started("a", 12 * mb), bytes("a", (5.2 * mb).toLong(), 12 * mb, 2.1 * mb))
        assertEquals("43% · 5.2 of 12 MB · 2.1 MB/s · 0:03 left", t.view().text.english())
        assertEquals(43f, t.view().percent, 0.5f)
        assertFalse(t.view().indeterminate)
    }

    @Test fun `the last line of a small file is not a time of zero`() {
        val t = tracker()
        t.feed(started("a", 252182), "@glaida-dl|a|finished|252182|252182|1862728.4037489565|")
        assertFalse("0:00" in t.view().text.english())
        assertEquals("Saving…", t.view().text.english())
        assertTrue(t.view().indeterminate)
    }

    @Test fun `video and sound count as one download`() {
        val t = tracker(video = true)
        t.feed(started("a", 10 * mb, "395+251"), bytes("a", 8 * mb, 8 * mb, status = "finished"), bytes("a", mb, 2 * mb, 1.0 * mb))
        assertEquals("90% · 9.0 of 10 MB · 1.0 MB/s · 0:01 left", t.view().text.english())
    }

    @Test fun `video and sound without a known size are half each`() {
        val t = tracker(video = true)
        t.feed(started("a", null, "395+251"), bytes("a", 8 * mb, 8 * mb, status = "finished"))
        assertEquals(50f, t.view().percent, 0.1f)
    }

    @Test fun `an unknown size shows what has arrived`() {
        val t = tracker()
        t.feed(started("a"), bytes("a", 3 * mb, null, 1.0 * mb))
        assertEquals("3.0 MB · 1.0 MB/s", t.view().text.english())
        assertTrue(t.view().indeterminate)
    }

    @Test fun `the bar never goes back when the size was guessed too low`() {
        val t = tracker()
        t.feed(started("a", 10 * mb), bytes("a", 8 * mb, 10 * mb))
        t.feed(bytes("a", 9 * mb, 20 * mb))
        assertEquals(80f, t.view().percent, 0.1f)
        t.feed(bytes("a", 18 * mb, 20 * mb))
        assertEquals("but it goes on", 90f, t.view().percent, 0.1f)
    }

    @Test fun `converting and saving are named`() {
        val t = tracker()
        t.feed(started("a", mb), "@glaida-pp|a|started|ThumbnailsConvertor")
        assertEquals("Downloading…", t.view().text.english())
        t.feed(bytes("a", mb, mb, status = "finished"), "@glaida-pp|a|started|ExtractAudio")
        assertEquals("Converting…", t.view().text.english())
        t.feed("@glaida-pp|a|started|MoveFiles")
        assertEquals("Saving…", t.view().text.english())
    }

    @Test fun `subtitles have no id and don't count`() {
        val t = tracker()
        t.feed(started("a", 10 * mb), "@glaida-dl|NA|finished|440|440|4162.25|")
        assertEquals("Downloading…", t.view().text.english())
    }

    @Test fun `aria2c`() {
        val t = tracker()
        t.feed(started("a", (3.2 * mb).toLong()), "[#923958 2.1MiB/3.2MiB(65%) CN:3 DL:685KiB ETA:1s]")
        assertEquals("65% · 2.1 of 3.2 MB · 685 KB/s · 0:01 left", t.view().text.english())
        t.feed("[#923958 112KiB/3.2MiB(3%) CN:4 DL:107KiB ETA:1m30s]")
        assertEquals("the bar doesn't go back", 65f, t.view().percent, 1f)
        t.feed("[#923958 2.9MiB/3.2MiB(90%) CN:4 DL:107KiB ETA:3s]")
        assertEquals("but it goes on", 90f, t.view().percent, 1f)
    }

    @Test fun `titles may contain the character between fields`() {
        val t = tracker()
        t.feed(started("a", index = 1, count = 2, title = "Song | Live", list = "Mix | 2026"))
        assertEquals("Mix | 2026", t.view().title)
        assertEquals("Song | Live", t.view().items.single().title)
    }

    @Test fun `aria2c without a known size, and in many parts`() {
        assertEquals(ProgressEvent.Bytes(null, false, 400 * 1024, null, 115.0 * 1024, null), ProgressEvent.parse("[#2089b0 400KiB/0B CN:1 DL:115KiB]"))
        assertEquals(ProgressEvent.Bytes(null, false, null, null, 1.5 * mb, null), ProgressEvent.parse("[DL:1.5MiB][#2089b0 400KiB/33MiB(1%)][#3089b0 1MiB/33MiB(3%)]"))
    }

    @Test fun `other output is left alone`() {
        val t = tracker()
        listOf("", "/storage/emulated/0/Music/a.mp3", "WARNING: x", "@glaida-dl|a|b").forEach {
            assertFalse(it, t.accept(it))
        }
        assertNull(ProgressEvent.parse("ERROR: [youtube] a: Video unavailable"))
    }

    @Test fun `titles may contain the separator`() {
        val e = ProgressEvent.parse(started("a", title = "One | Two|")) as ProgressEvent.Item
        assertEquals("One | Two|", e.title)
        assertEquals("youtube a", e.key)
    }

    // --- playlists ---

    @Test fun `a playlist shows the song, its percent, speed and time left, and fills one bar`() {
        val t = tracker(*Array(4) { item(it + 1, "s$it") })
        t.feed(started("s0", 10 * mb, index = 1, count = 4))
        now = 60_000
        t.saved(isNew = true)
        assertEquals(25f, t.view().percent, 0.1f)
        assertEquals("Song 2 of 4 · about 3 min left", t.view().text.english())
        t.feed(started("s1", 10 * mb, index = 2, count = 4), bytes("s1", 5 * mb, 10 * mb, 2.1 * mb))
        now = 90_000
        assertEquals("Song 2 of 4 · 50% · 2.1 MB/s · about 3 min left", t.view().text.english())
        assertEquals(37.5f, t.view().percent, 0.1f)
        assertEquals(listOf(ItemStatus.Done, ItemStatus.Downloading, ItemStatus.Waiting, ItemStatus.Waiting), t.view().items.map { it.status })
    }

    @Test fun `less than a minute left isn't worth a word`() {
        val t = tracker(item(1, "a"), item(2, "b"))
        t.feed(started("a", mb, index = 1, count = 2))
        now = 20_000
        t.saved(isNew = true)
        t.feed(started("b", 10 * mb, index = 2, count = 2), bytes("b", mb, 10 * mb, 1.0 * mb))
        assertEquals("Song 2 of 2 · 10% · 1.0 MB/s", t.view().text.english())
    }

    @Test fun `a song of a playlist that's converted or saved shows that instead of a percent`() {
        val t = tracker(item(1, "a"), item(2, "b"))
        t.feed(started("a", mb, index = 1, count = 2), bytes("a", mb, mb, status = "finished"))
        assertEquals("Song 1 of 2 · Saving…", t.view().text.english())
        t.feed("@glaida-pp|a|started|ExtractAudio")
        assertEquals("Song 1 of 2 · Converting…", t.view().text.english())
    }

    @Test fun `songs yt-dlp passes over silently are skipped`() {
        val t = tracker(item(1, "a"), item(2, "b"), item(3, "c"))
        t.feed(started("c", mb, index = 3, count = 3))
        assertEquals(listOf(ItemStatus.Skipped, ItemStatus.Skipped, ItemStatus.Downloading), t.view().items.map { it.status })
        assertEquals("Song 3 of 3", t.view().text.english())
    }

    @Test fun `errors go to the song they name, with the reason`() {
        val t = tracker(item(1, "a"), item(2, "b"), item(3, "c"))
        t.error("ERROR: [youtube] a: Video unavailable. This video is private")
        t.error("ERROR: [youtube] b: Sign in to confirm your age")
        val (a, b, c) = t.view().items
        assertEquals(ItemStatus.Unavailable to "Video unavailable. This video is private", a.status to a.reason?.english())
        assertEquals(ItemStatus.Failed to "Sign in to confirm your age", b.status to b.reason?.english())
        assertEquals(ItemStatus.Waiting, c.status)
    }

    @Test fun `an error that names no song belongs to the one being downloaded`() {
        val t = tracker(item(1, "a"), item(2, "b"))
        t.feed(started("a", mb, index = 1, count = 2))
        t.error("ERROR: unable to download video data: HTTP Error 403: Forbidden")
        assertEquals(ItemStatus.Failed, t.view().items[0].status)
        assertEquals("unable to download video data: HTTP Error 403: Forbidden", t.view().items[0].reason?.english())
        assertEquals(ItemStatus.Waiting, t.view().items[1].status)
    }

    @Test fun `a playlist that wasn't looked up first fills in as it goes`() {
        val t = tracker()
        t.feed(started("a", mb, index = 1, count = 12, list = "Car"))
        t.saved(isNew = true)
        t.feed(started("b", mb, index = 2, count = 12, list = "Car"))
        assertEquals("Song 2 of 12", t.view().text.english())
        assertEquals("Car", t.view().title)
        assertTrue(t.view().isPlaylist)
        assertEquals(listOf("Song a", "Song b"), t.view().items.map { it.title })
    }

    @Test fun `a single video gives the download its title`() {
        val t = tracker()
        t.feed(started("a", title = "Me at the zoo"))
        assertEquals("Me at the zoo", t.view().title)
        assertFalse(t.view().isPlaylist)
    }

    @Test fun `what is left at the end was skipped`() {
        val t = tracker(item(1, "a"), item(2, "b"))
        t.feed(started("a", mb, index = 1, count = 2))
        t.saved(isNew = false)
        t.finish()
        assertEquals(listOf(ItemStatus.There, ItemStatus.Skipped), t.view().items.map { it.status })
        assertEquals("Already in this folder", t.view().items[0].reason?.english())
    }

    @Test fun `a song listed twice is tracked by its place`() {
        val t = tracker(item(1, "a"), item(2, "a"))
        t.feed(started("a", mb, index = 1, count = 2))
        t.saved(isNew = true)
        t.feed(started("a", mb, index = 2, count = 2))
        assertEquals(listOf(ItemStatus.Done, ItemStatus.Downloading), t.view().items.map { it.status })
    }

    // --- which songs a download will try ---

    private fun entries(n: Int) = List(n) { PlaylistEntry(it + 1, "Song ${it + 1}", 10, "youtube ${it + 1}") }

    @Test fun `only the chosen songs are listed`() {
        assertEquals(listOf(1, 3, 5, 6, 7), taskItems(entries(9), "1,3,5-7").map { it.index })
        assertEquals(listOf(1, 2), taskItems(entries(9), "1:2").map { it.index })
        assertEquals(9, taskItems(entries(9), null).size)
    }

    @Test fun `a choice or list that can't be read leaves the list to fill in later`() {
        assertEquals(emptyList<TaskItem>(), taskItems(entries(9), "-3:"))
        assertEquals(emptyList<TaskItem>(), taskItems(entries(9), "99999999999"))
        assertEquals(emptyList<TaskItem>(), taskItems(entries(9), "1-99999999999"))
        assertEquals(emptyList<TaskItem>(), taskItems(entries(2) + PlaylistEntry(3, "Videos", 0, null), null))
    }

    // --- before the download ---

    @Test fun `it says what it does before the download`() {
        val t = tracker()
        assertEquals("Starting…", t.view().text.english())
        t.feed("[youtube] Extracting URL: https://www.youtube.com/watch?v=jNQXAC9IVRw")
        assertEquals("Reading the page…", t.view().text.english())
        assertTrue(t.view().indeterminate)
        t.feed("[youtube] [jsc:quickjs] Solving JS challenges using quickjs")
        assertEquals("Preparing the download…", t.view().text.english())
        t.feed("[youtube] jNQXAC9IVRw: Downloading m3u8 information", "[info] jNQXAC9IVRw: Downloading 1 format(s): 140")
        assertEquals("it doesn't go back", "Preparing the download…", t.view().text.english())
        t.feed(started("a"))
        assertEquals("Downloading…", t.view().text.english())
    }

    @Test fun `messages during the download change nothing`() {
        val t = tracker()
        t.feed(started("a", 12 * mb), bytes("a", 6 * mb, 12 * mb))
        val before = t.view()
        t.feed("[download] Destination: /x/y.m4a", "[download] 100% of 246KiB in 00:00:00", "[youtube] b: Downloading webpage")
        assertEquals(before, t.view())
        assertTrue("so it needn't be drawn", t.onlyNumbers)
    }

    @Test fun `errors and other text are no messages`() {
        val t = tracker()
        assertFalse(t.accept("ERROR: [youtube] BaW_jenozKc: Private video"))
        assertFalse(t.accept("WARNING: [youtube] something"))
        assertEquals("Starting…", t.view().text.english())
    }

    @Test fun `the cover comes with the title`() {
        val t = tracker()
        assertNull(t.view().thumbnail)
        t.feed(started("a", title = "One\tTwo", cover = "https://i.ytimg.com/a.jpg"))
        assertEquals("https://i.ytimg.com/a.jpg", t.view().thumbnail)
        assertEquals("One\tTwo", t.view().title)
        assertNull(tracker().apply { feed(started("a")) }.view().thumbnail)
    }

    @Test fun `songs that YouTube refused wait again, and the others stay as they are`() {
        val t = tracker(item(1, "a"), item(2, "b"), item(3, "c"), item(4, "d"))
        t.feed(started("a", index = 1, count = 4)); t.saved(isNew = true)
        t.feed(started("b", index = 2, count = 4)); t.error("ERROR: unable to download video data: HTTP Error 403: Forbidden")
        t.error("ERROR: [youtube] c: Private video")
        t.error("ERROR: [youtube] d: Requested format is not available")
        assertEquals(listOf(2, 4), t.retryRefused())
        assertEquals(listOf(ItemStatus.Done, ItemStatus.Waiting, ItemStatus.Unavailable, ItemStatus.Waiting), t.view().items.map { it.status })
        assertEquals(50f, t.view().percent)

        t.feed(started("b", index = 2, count = 4)); t.saved(isNew = true)
        t.error("ERROR: [youtube] d: This video is not available")
        t.finish()
        assertEquals(listOf(ItemStatus.Done, ItemStatus.Done, ItemStatus.Unavailable, ItemStatus.Failed), t.view().items.map { it.status })
    }

    @Test fun `nothing waits again without a refusal`() {
        val t = tracker(item(1, "a"))
        t.error("ERROR: [youtube] a: Private video")
        assertEquals(emptyList<Int>(), t.retryRefused())
        assertEquals(ItemStatus.Unavailable, t.view().items.single().status)
    }
}
