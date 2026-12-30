package app.glaida.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadSummaryTest {
    private fun task(
        title: String, status: TaskStatus, line: String = "", error: String? = null, folder: Long = 1, sync: Boolean = false, progress: Float = 0f,
    ) = TaskState(
        id = title, url = "https://example.com/$title", title = title, thumbnail = null, status = status, line = line, error = error,
        playlistId = if (sync) 7 else null, progress = progress, indeterminate = progress <= 0,
        options = DownloadOptions(
            type = "audio", destinationId = folder, destinationName = "Music", destinationPath = "/music", playlistSubfolder = false,
            saveThumbnail = false, embedThumbnail = false, sponsorBlock = false, subtitles = false, videoQuality = "best",
            audioFormat = "m4a", audioConvert = "", audioQuality = "", downloadPlaylist = true,
        ),
    )

    private fun saved(title: String, folder: Long = 1) = task(title, TaskStatus.Done, "Saved", folder = folder)
    private fun failed(title: String) = task(title, TaskStatus.Failed, error = "Private video")
    private fun canceled(title: String) = task(title, TaskStatus.Canceled, "Canceled")

    @Test fun `one download says what happened to it`() {
        assertEquals(Summary("Saved to Music", "Song", "Song", 1), summary(listOf(saved("Song"))))
        assertEquals(Summary("Already downloaded", "Song", "Song", 1), summary(listOf(task("Song", TaskStatus.Skipped, "Already in Music"))))
        assertEquals(Summary("Download failed", "Song", "Song\nPrivate video", 1), summary(listOf(failed("Song"))))
    }

    @Test fun `one sync says how it went`() {
        val text = "3 new songs"
        assertEquals(Summary("Mix", text, text, 1), summary(listOf(task("Mix", TaskStatus.Done, text, sync = true))))
        assertEquals(Summary("Mix", "Up to date", "Up to date", 1), summary(listOf(task("Mix", TaskStatus.Skipped, "Up to date", sync = true))))
    }

    @Test fun `one playlist also says what became of its songs`() {
        val mix = task("Mix", TaskStatus.Done, "Saved 31 files · 1 unavailable").copy(isPlaylist = true)
        assertEquals(Summary("Saved to Music", "Mix", "Mix\nSaved 31 files · 1 unavailable", 1), summary(listOf(mix)))
        val there = task("Mix", TaskStatus.Skipped, "Already in Music, some items failed").copy(isPlaylist = true)
        assertEquals(Summary("Already downloaded", "Mix", "Mix\nAlready in Music, some items failed", 1), summary(listOf(there)))
    }

    @Test fun `several are counted, and the failed ones come first when it's unfolded`() {
        val s = summary(listOf(saved("A"), saved("B"), failed("C"), saved("D"), saved("E")))!!
        assertEquals("4 saved, 1 failed", s.title)
        assertEquals("C, A, B, D, E", s.text)
        assertEquals("C: Private video\nA\nB\nD\nE", s.details)
    }

    @Test fun `several that were there already are counted too`() {
        val s = summary(listOf(task("A", TaskStatus.Skipped, "Up to date", sync = true), task("B", TaskStatus.Done, "3 new songs", sync = true)))!!
        assertEquals("1 saved, 1 up to date", s.title)
        assertEquals("a sync says how it went", "B: 3 new songs\nA: Up to date", s.details)
        assertEquals("1 saved, 1 already downloaded", summary(listOf(saved("A"), task("B", TaskStatus.Skipped, "Already in Music")))!!.title)
    }

    @Test fun `canceled ones don't count`() {
        assertNull(summary(listOf(canceled("A"), canceled("B"))))
        assertNull(summary(emptyList()))
        assertEquals("the one that's left gets the text for one", "Saved to Music", summary(listOf(canceled("A"), saved("B")))!!.title)
    }

    @Test fun `it opens the folder only if all went to the same one`() {
        assertEquals(1L, summary(listOf(saved("A"), saved("B")))!!.folder)
        assertNull(summary(listOf(saved("A"), saved("B", folder = 2)))!!.folder)
        assertNull("a folder that isn't saved", summary(listOf(saved("A", folder = 0)))!!.folder)
    }

    @Test fun `one running download shows its own progress`() {
        val r = running(listOf(task("Song", TaskStatus.Running, "42% · 5 of 12 MB", progress = 42.6f)))
        assertEquals(Running("Song", "42% · 5 of 12 MB", 42, false, 1), r)
        assertEquals("Waiting…", running(listOf(task("Song", TaskStatus.Queued))).text)
    }

    @Test fun `several show the total and the title of the one that's running`() {
        val r = running(listOf(saved("A"), task("B", TaskStatus.Running, progress = 50f), task("C", TaskStatus.Queued)))
        assertEquals("3 downloads", r.title)
        assertEquals("B", r.text)
        assertEquals("one done, one half way, one waiting", 50, r.percent)
        assertFalse(r.indeterminate)
        assertTrue(running(listOf(task("B", TaskStatus.Running), task("C", TaskStatus.Queued))).indeterminate)
    }

    @Test fun `the next downloads start from zero`() {
        val batch = Batch()
        batch.end(saved("A"))
        batch.end(failed("B"))
        assertEquals(listOf("A", "B"), batch.take().map { it.title })
        batch.end(saved("C"))
        assertEquals(listOf("C"), batch.take().map { it.title })
    }

    @Test fun `a file that is moved or deleted before the others end isn't told with its old place`() {
        val music = Target(1, "Music", "/m", false)
        val podcasts = Target(2, "Podcasts", "/p", false)
        fun done(title: String, vararg files: String) = saved(title).let {
            it.copy(files = files.toList(), options = it.options.savedTo(listOf(music, podcasts)))
        }
        val batch = Batch()
        batch.end(done("A", "/m/A.m4a", "/p/A.m4a"))
        batch.end(done("B", "/m/B.m4a"))
        batch.change { it.without(setOf("/p/A.m4a", "/m/B.m4a")) }
        assertEquals("Saved to Music", summary(batch.done())!!.title)
        batch.change { it.moved(mapOf("/m/A.m4a" to "/p/A.m4a")) }
        assertEquals("Saved to Podcasts", summary(batch.take())!!.title)
    }

    @Test fun `a retry counts once, with how it ended the last time`() {
        val batch = Batch()
        batch.end(failed("A"))
        batch.forget(listOf("A"))
        assertEquals("while it runs again it isn't done", emptyList<TaskState>(), batch.done())
        batch.end(saved("B"))
        batch.end(saved("A"))
        assertEquals("2 saved", summary(batch.take())!!.title)
    }

    @Test fun `the total leaves out canceled ones`() {
        val batch = Batch()
        batch.end(saved("A"))
        batch.end(canceled("B"))
        assertEquals(listOf("A"), batch.done().map { it.title })
    }
}
