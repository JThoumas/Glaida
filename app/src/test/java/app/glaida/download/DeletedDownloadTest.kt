package app.glaida.download

import org.junit.Assert.assertEquals
import org.junit.Test

class DeletedDownloadTest {
    private fun task(id: String, status: TaskStatus, vararg files: String) = TaskState(
        id = id, url = id, title = id, thumbnail = null, status = status, files = files.toList(),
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
        assertEquals(listOf(running.copy(files = listOf("/m/B.m4a"))), listOf(running).without(setOf("/m/A.m4a")))
        assertEquals(listOf(running.copy(files = emptyList())), listOf(running).without(setOf("/m/A.m4a", "/m/B.m4a")))
    }

    @Test fun `a moved file still belongs to its download`() {
        val moved = listOf(song, playlist).moved(mapOf("/M/a.m4a" to "/n/A.m4a"))
        assertEquals(listOf(listOf("/n/A.m4a"), playlist.files), moved.map { it.files })
        assertEquals(listOf(playlist), moved.without(setOf("/n/A.m4a")))
    }

    @Test fun `a card deletes only what its download saved`() {
        val files = listOf("/m/B.m4a", "/m/C.m4a")
        fun deletable(status: TaskStatus) = playlist.copy(status = status).deletable
        listOf(TaskStatus.Done, TaskStatus.Failed, TaskStatus.Canceled).forEach { assertEquals(files, deletable(it)) }
        // Still working on them, or they were there before.
        listOf(TaskStatus.Queued, TaskStatus.Running, TaskStatus.Skipped).forEach { assertEquals(emptyList<String>(), deletable(it)) }
        // A guess from the folder.
        assertEquals(emptyList<String>(), song.copy(options = song.options.copy(type = "command")).deletable)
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
