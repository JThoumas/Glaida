package app.glaida.download

import android.app.Application
import app.glaida.data.UiText
import app.glaida.data.english
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class DeletedDownloadTest {
    @get:Rule val folder = TemporaryFolder()

    private fun task(id: String, status: TaskStatus, vararg files: String) = TaskState(
        id = id, url = id, title = id, thumbnail = null, status = status, files = files.toList(), created = files.toList(),
        options = DownloadOptions(
            type = "audio", destinationId = 1, destinationName = "Music", destinationPath = "/m", playlistSubfolder = false,
            saveThumbnail = false, embedThumbnail = false, sponsorBlock = false, subtitles = false, videoQuality = "best",
            audioFormat = "m4a", audioConvert = "", audioQuality = "", downloadPlaylist = true,
        ),
    )

    private val song = task("song", TaskStatus.Done, "/m/A.m4a")
    private val playlist = task("playlist", TaskStatus.Done, "/m/B.m4a", "/m/C.m4a")

    @Test fun `a song's download goes with its file`() {
        assertEquals(listOf(playlist), listOf(song, playlist).without(setOf("/m/A.m4a", "/m/A.jpg")))
    }

    @Test fun `a playlist stays until its last song is deleted`() {
        val one = listOf(playlist).without(setOf("/m/B.m4a"))
        assertEquals(listOf(listOf("/m/C.m4a")), one.map { it.files })
        assertEquals(emptyList<TaskState>(), one.without(setOf("/m/C.m4a")))
        assertEquals(emptyList<TaskState>(), listOf(playlist).without(setOf("/m/B.m4a", "/m/C.m4a")))
    }

    @Test fun `one that was already there goes too`() {
        assertEquals(emptyList<TaskState>(), listOf(task("there", TaskStatus.Skipped, "/m/A.m4a")).without(setOf("/m/A.m4a")))
    }

    @Test fun `active ones and those without files stay`() {
        val others = listOf(
            task("running", TaskStatus.Running), task("failed", TaskStatus.Failed), task("up to date", TaskStatus.Skipped),
            task("canceled", TaskStatus.Canceled),
        )
        assertEquals(others, others.without(setOf("/m/A.m4a")))
    }

    @Test fun `an active one stays without the deleted file`() {
        val running = task("running", TaskStatus.Running, "/m/A.m4a", "/m/B.m4a")
        assertEquals(listOf(task("running", TaskStatus.Running, "/m/B.m4a")), listOf(running).without(setOf("/m/A.m4a")))
        assertEquals(listOf(task("running", TaskStatus.Running)), listOf(running).without(setOf("/m/A.m4a", "/m/B.m4a")))
    }

    @Test fun `a moved file still belongs to its download`() {
        val moved = listOf(song, playlist).moved(mapOf("/M/a.m4a" to "/n/A.m4a"))
        assertEquals(listOf(listOf("/n/A.m4a"), playlist.files), moved.map { it.files })
        assertEquals(listOf(playlist), moved.without(setOf("/n/A.m4a")))
    }

    private fun lyrics(vararg files: Pair<String, LyricsResult?>) = SongLyrics(mapOf(*files))

    private val withLyrics = playlist.copy(
        isPlaylist = true, line = UiText.Plain("Saved 2 songs"), lyrics = mapOf("/m/B.m4a" to lyrics("/m/B.m4a" to LyricsResult.None), "/m/C.m4a" to lyrics("/m/C.m4a" to LyricsResult.Failed)),
        items = listOf(TaskItem(1, "B", "b", ItemStatus.Done, file = "/m/B.m4a"), TaskItem(2, "C", "c", ItemStatus.Done, file = "/m/C.m4a")),
    )

    @Test fun `a card knows when the user adds or removes lyrics`() {
        assertEquals("Saved 2 songs · 1 without lyrics · couldn't get lyrics for 1", withLyrics.said?.english())
        val added = listOf(song, withLyrics).withLyrics("/M/b.m4a", has = true)
        assertEquals(song, added[0])
        assertEquals(LyricsResult.Saved, added[1].lyrics["/m/B.m4a"]?.result)
        assertEquals("Saved 2 songs · couldn't get lyrics for 1", added[1].said?.english())
        assertEquals("Saved 2 songs", added.withLyrics("/m/C.m4a", has = true)[1].said?.english())
        assertEquals("Saved 2 songs · 1 without lyrics · couldn't get lyrics for 1", added.withLyrics("/m/B.m4a", has = false)[1].said?.english())
        // Nothing was removed from one that never had any.
        assertEquals(listOf(withLyrics), listOf(withLyrics).withLyrics("/m/C.m4a", has = false))
    }

    @Test fun `lyrics can be added to a song that was moved, but not to one that was deleted`() {
        val moved = listOf(withLyrics).moved(mapOf("/m/B.m4a" to "/n/B.m4a")).single()
        assertEquals("/n/B.m4a", moved.lyrics[moved.items[0].file]?.without)
        assertEquals(withLyrics.items[1], moved.items[1])
        val left = listOf(moved).without(setOf("/n/B.m4a")).single()
        assertEquals(null, left.lyrics[left.items[0].file])
        assertEquals("Saved 2 songs · couldn't get lyrics", left.said?.english())
    }

    @Test fun `a single song says nothing about lyrics in its text`() {
        val one = song.copy(line = UiText.Plain("Saved"), lyrics = mapOf("/m/A.m4a" to lyrics("/m/A.m4a" to LyricsResult.None)))
        assertEquals("Saved", one.said?.english())
        assertEquals("/m/A.m4a", one.ownLyrics?.without)
        // A sync shows no icon, also with only one new song.
        assertEquals("Saved · 1 without lyrics", one.copy(playlistId = 1).said?.english())
    }

    private val copied = task("copied", TaskStatus.Done, "/m/A.m4a", "/p/A.m4a").copy(
        line = UiText.Plain("Saved"), lyrics = mapOf("/m/A.m4a" to lyrics("/m/A.m4a" to LyricsResult.None, "/p/A.m4a" to LyricsResult.None)),
    )

    @Test fun `lyrics can still be added when only one copy of the song is left`() {
        val left = listOf(copied).without(setOf("/m/A.m4a")).single()
        assertEquals("/p/A.m4a", left.ownLyrics?.without)
        assertEquals(LyricsResult.Saved, listOf(left).withLyrics("/p/A.m4a", has = true).single().ownLyrics?.result)
    }

    @Test fun `a song has lyrics when all its copies have some`() {
        val second = listOf(copied).withLyrics("/P/a.m4a", has = true)
        assertEquals("/m/A.m4a", second.single().ownLyrics?.without)
        val both = second.withLyrics("/m/A.m4a", has = true)
        assertEquals(lyrics("/m/A.m4a" to LyricsResult.Saved, "/p/A.m4a" to LyricsResult.Saved), both.single().ownLyrics)
        assertEquals(null, both.single().ownLyrics?.without)
        assertEquals("/p/A.m4a", both.withLyrics("/p/A.m4a", has = false).single().ownLyrics?.without)
    }

    @Test fun `a deleted song isn't counted, also if the download has no other trace of it`() {
        val left = listOf(withLyrics.copy(files = listOf("/m/C.m4a"))).without(setOf("/m/B.m4a")).single()
        assertEquals(setOf("/m/C.m4a"), left.lyrics.keys)
        assertEquals("Saved 2 songs · couldn't get lyrics", left.said?.english())
    }

    @Test fun `what happens to the files during the lookup stays`() {
        val names = listOf("A", "B", "C", "D")
        val start = task("running", TaskStatus.Running, *names.map { "/m/$it.m4a" }.toTypedArray())
            .copy(isPlaylist = true, line = UiText.Plain("Looking for lyrics…"), lyrics = names.associate { "/m/$it.m4a" to lyrics("/m/$it.m4a" to null) })
        val during = listOf(start).moved(mapOf("/m/A.m4a" to "/n/A.m4a")).without(setOf("/m/B.m4a")).withLyrics("/m/C.m4a", has = true).single()
        assertEquals("Looking for lyrics…", during.said?.english())
        val end = during.withResults(mapOf("/m/A.m4a" to LyricsResult.None, "/m/B.m4a" to LyricsResult.None, "/m/C.m4a" to LyricsResult.None, "/m/D.m4a" to LyricsResult.Saved), unsaved = setOf("/m/D.m4a"))
        assertEquals(
            mapOf(
                "/m/A.m4a" to lyrics("/n/A.m4a" to LyricsResult.None), "/m/C.m4a" to lyrics("/m/C.m4a" to LyricsResult.Saved),
                "/m/D.m4a" to lyrics("/m/D.m4a" to LyricsResult.Failed),
            ),
            end.lyrics,
        )
    }

    @Test fun `a card deletes only what its download saved`() {
        val files = listOf("/m/B.m4a", "/m/C.m4a")
        fun deletable(status: TaskStatus) = playlist.copy(status = status).deletable
        listOf(TaskStatus.Done, TaskStatus.Failed, TaskStatus.Canceled).forEach { assertEquals(files, deletable(it)) }
        // Still working on them.
        listOf(TaskStatus.Queued, TaskStatus.Running).forEach { assertEquals(emptyList<String>(), deletable(it)) }
        // A guess from the folder.
        assertEquals(emptyList<String>(), song.copy(options = song.options.copy(type = "command")).deletable)
    }

    @Test fun `a file that was there before is never deleted, but the card needs it`() {
        val start = task("copied", TaskStatus.Done)
        // In the first folder already, copied to the second, and in the third already.
        val t = start.saved(listOf("/m/A.m4a"), emptyList()).saved(listOf("/p/A.m4a"), listOf("/p/A.m4a")).saved(listOf("/x/A.m4a"), emptyList())
        assertEquals(listOf("/m/A.m4a", "/p/A.m4a", "/x/A.m4a"), t.files)
        assertEquals(listOf("/p/A.m4a"), t.deletable)

        val moved = listOf(t).moved(mapOf("/P/a.m4a" to "/q/A.m4a", "/m/A.m4a" to "/n/A.m4a")).single()
        assertEquals(listOf("/n/A.m4a", "/q/A.m4a", "/x/A.m4a"), moved.files)
        assertEquals(listOf("/q/A.m4a"), moved.deletable)

        val left = listOf(moved).without(setOf("/n/A.m4a")).single()
        assertEquals(listOf("/q/A.m4a", "/x/A.m4a"), left.files)
        assertEquals(listOf("/q/A.m4a"), left.deletable)
    }

    @Test fun `the card goes with the last file that the download made, also if an older one stays`() {
        val copied = task("copied", TaskStatus.Done).saved(listOf("/m/A.m4a"), emptyList())
            .saved(listOf("/p/A.m4a", "/q/A.m4a", "/q/A.description"), listOf("/p/A.m4a", "/q/A.m4a", "/q/A.description"))
        val one = listOf(copied).without(setOf("/P/a.m4a"))
        assertEquals(listOf("/m/A.m4a", "/q/A.m4a", "/q/A.description"), one.single().files)
        assertEquals(emptyList<TaskState>(), one.without(setOf("/q/A.m4a")))
        // While it's active, it can still make more.
        assertEquals(listOf("/m/A.m4a"), listOf(copied.copy(status = TaskStatus.Running)).without(copied.created.toSet()).single().files)
    }

    @Test fun `a card whose download made nothing stays until all its files are deleted`() {
        val there = task("there", TaskStatus.Skipped).saved(listOf("/m/A.m4a", "/p/A.m4a"), emptyList())
        val one = listOf(there).without(setOf("/m/A.m4a"))
        assertEquals(listOf("/p/A.m4a"), one.single().files)
        assertEquals(emptyList<TaskState>(), one.without(setOf("/p/A.m4a")))
    }

    @Test fun `a download whose files were deleted before it ended has nothing left`() {
        val running = task("running", TaskStatus.Running).saved(listOf("/m/A.m4a"), emptyList()).saved(listOf("/p/A.m4a"), listOf("/p/A.m4a"))
        val made = listOf("/p/A.m4a")
        assertFalse(running.nothingLeft(made))
        assertTrue(listOf(running).without(made.toSet()).single().nothingLeft(made))
        // It made nothing, so the older file is what its card is about.
        assertFalse(task("there", TaskStatus.Running).saved(listOf("/m/A.m4a"), emptyList()).nothingLeft(emptyList()))
        assertTrue(task("there", TaskStatus.Running).nothingLeft(emptyList()))
    }

    @Test fun `what was there before is all that is left out`() =
        assertEquals(emptyList<String>(), task("there", TaskStatus.Skipped).saved(listOf("/m/A.m4a"), emptyList()).deletable)

    @Test fun `a retry finds what the first try made, and it can still be deleted`() {
        val canceled = task("canceled", TaskStatus.Canceled).saved(listOf("/m/A.m4a"), listOf("/m/A.m4a")).saved(listOf("/p/A.m4a"), emptyList())
        val again = canceled.restarted()
        assertEquals(TaskStatus.Queued, again.status)
        assertEquals(listOf("/m/A.m4a"), again.files)
        val done = again.saved(listOf("/m/A.m4a"), emptyList()).saved(listOf("/p/A.m4a"), emptyList()).copy(status = TaskStatus.Done)
        assertEquals(listOf("/m/A.m4a", "/p/A.m4a"), done.files)
        assertEquals(listOf("/m/A.m4a"), done.deletable)
        // Unless it was deleted before the retry.
        assertEquals(emptyList<String>(), listOf(again).without(setOf("/m/A.m4a")).single().saved(listOf("/m/A.m4a"), emptyList()).copy(status = TaskStatus.Done).deletable)
    }

    @Test fun `a retry doesn't show the lyrics of the first try`() =
        assertEquals(emptyMap<String, SongLyrics>(), song.copy(status = TaskStatus.Canceled, lyrics = mapOf("/m/A.m4a" to lyrics("/m/A.m4a" to LyricsResult.Saved))).restarted().lyrics)

    @Test fun `a sync that is tried again doesn't show songs from the folder as waiting`() {
        val failed = song.copy(status = TaskStatus.Failed, isPlaylist = true, itemsKnown = true, items = listOf(TaskItem(1, "A", "youtube a", ItemStatus.There)))
        assertEquals(listOf(ItemStatus.Waiting), failed.restarted().items.map { it.status })
        assertEquals(emptyList<TaskItem>(), failed.copy(playlistId = 1).restarted().items)
    }

    @Test fun `a video that is there already is found by its name, whatever its ending`() {
        val dir = File(folder.root, "Music").apply { mkdirs() }
        listOf("A. b.m4a", "a. B.OPUS", "A. b.en.srt", "A. bc.m4a", "A.m4a").forEach { File(dir, it).createNewFile() }
        assertEquals(setOf("a. b.m4a", "a. b.opus", "a. b.en.srt").mapTo(hashSetOf()) { "$dir/$it".lowercase() }, sameName(File(dir, "A. b.webm")))
        assertEquals(emptySet<String>(), sameName(File(dir, "new/A. b.webm")))
    }

    @Test fun `other files and an empty delete change nothing`() {
        assertEquals(listOf(song, playlist), listOf(song, playlist).without(setOf("/n/A.m4a")))
        assertEquals(listOf(song, playlist), listOf(song, playlist).without(emptySet()))
    }

    @Test fun `upper and lower case are the same file`() {
        assertEquals(emptyList<TaskState>(), listOf(song).without(setOf("/M/a.M4A")))
    }

    @Test fun `a description that is left doesn't keep the download`() {
        assertEquals(emptyList<TaskState>(), listOf(task("command", TaskStatus.Done, "/m/A.mp4", "/m/A.description")).without(setOf("/m/A.mp4")))
    }
}
