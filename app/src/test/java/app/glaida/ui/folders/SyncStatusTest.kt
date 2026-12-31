package app.glaida.ui.folders

import android.app.Application
import app.glaida.data.UiText
import app.glaida.data.db.LinkedPlaylist
import app.glaida.data.english
import app.glaida.download.DownloadOptions
import app.glaida.download.TaskState
import app.glaida.download.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS")
class SyncStatusTest {
    private fun noon(day: Int) =
        LocalDateTime.of(2026, 12, day, 12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val now = noon(21)

    @Test fun `playlists stay where they were dragged when a sync changes them`() {
        fun link(id: Long, title: String = "$id") = LinkedPlaylist(id, 1, "u$id", title, "{}")
        val dragged = listOf(3L, 1L, 2L)
        assertEquals(listOf("3", "New", "2", "4"), listOf(link(1, "New"), link(2), link(3), link(4)).inOrder(dragged).map { it.title })
        assertEquals(listOf(3L, 2L), listOf(link(2), link(3)).inOrder(dragged).map { it.id })
    }

    private fun ago(at: Long) = UiText.Ago(at, now).english()

    @Test fun `phrases fit after Last synced`() {
        assertEquals("just now", ago(now - 5_000))
        assertEquals("5 minutes ago", ago(now - 5 * 60_000))
        assertEquals("yesterday", ago(noon(20)))
    }

    @Test fun `a date keeps its capital`() = assertEquals('D', ago(noon(3)).first())

    private fun link(id: Long, syncedAt: Long?) =
        LinkedPlaylist(id, destinationId = 1, url = "u$id", title = "List $id", options = "{}", lastSyncedAt = syncedAt)

    private fun task(id: Long, status: TaskStatus, line: String? = null, error: String? = null) = TaskState(
        url = "u$id", title = "List $id", thumbnail = null, playlistId = id, status = status, line = line?.let { UiText.Plain(it) }, error = error?.let { UiText.Plain(it) },
        options = DownloadOptions(
            type = "audio", destinationId = 1, destinationName = "", destinationPath = "", playlistSubfolder = false, saveThumbnail = false,
            embedThumbnail = false, sponsorBlock = false, subtitles = false, videoQuality = "", audioFormat = "", audioConvert = "",
            audioQuality = "", downloadPlaylist = true,
        ),
    )

    private val recent = now - 5 * 60_000

    @Test fun `a playlist shows its result and when that was`() {
        assertEquals("3 new songs · synced 5 minutes ago", syncStatus(link(1, recent), task(1, TaskStatus.Done, "3 new songs"), now).english())
        assertEquals("Last synced 5 minutes ago", syncStatus(link(1, recent), null, now).english())
        assertEquals("Timed out", syncStatus(link(1, recent), task(1, TaskStatus.Failed, error = "Timed out"), now).english())
        assertEquals("Not synced yet", syncStatus(link(1, null), task(1, TaskStatus.Canceled, "Canceled"), now).english())
    }

    @Test fun `a folder with one playlist doesn't count it`() {
        assertEquals("Last synced 5 minutes ago", folderSyncStatus(listOf(link(1, recent)), emptyList(), now).english())
        assertEquals("Not synced yet", folderSyncStatus(listOf(link(1, null)), emptyList(), now).english())
        assertEquals("Couldn't be synced", folderSyncStatus(listOf(link(1, recent)), listOf(task(1, TaskStatus.Failed)), now).english())
    }

    @Test fun `a folder with more shows what needs attention first`() {
        val links = listOf(link(1, recent), link(2, noon(20)))
        assertEquals("2 playlists · last synced yesterday", folderSyncStatus(links, emptyList(), now).english())
        val failed = task(2, TaskStatus.Failed)
        assertEquals("2 playlists · “List 2” couldn't be synced", folderSyncStatus(links, listOf(failed), now).english())
        assertEquals("2 playlists · syncing…", folderSyncStatus(links, listOf(failed, task(1, TaskStatus.Running)), now).english())
        assertEquals("2 playlists · 2 couldn't be synced", folderSyncStatus(links, listOf(failed, task(1, TaskStatus.Failed)), now).english())
        assertEquals("2 playlists · not all synced yet", folderSyncStatus(listOf(links[0], link(2, null)), emptyList(), now).english())
    }
}
