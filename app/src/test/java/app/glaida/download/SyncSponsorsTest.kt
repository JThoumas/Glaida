package app.glaida.download

import android.app.Application
import androidx.room.Room
import app.glaida.data.P
import app.glaida.data.SettingsRepository
import app.glaida.data.db.AppDatabase
import app.glaida.data.db.LinkedPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What a sync does about sponsors. Without storage access it stops right after it has read its options, as in [RestoreTest]. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class SyncSponsorsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val settings = SettingsRepository(context)
    private val manager = DownloadManager(context, settings, db)

    @After fun close() {
        runBlocking { settings.set(P.sponsorBlock, false) }
        db.close()
    }

    /** One that was linked while the setting was the other way around. */
    private suspend fun link(saved: Boolean, choice: Boolean? = null): LinkedPlaylist {
        val options = DownloadOptions(
            type = "audio", destinationId = 1, destinationName = "Music", destinationPath = "/none", playlistSubfolder = false,
            saveThumbnail = false, embedThumbnail = false, sponsorBlock = saved, subtitles = false, videoQuality = "",
            audioFormat = "", audioConvert = "", audioQuality = "", downloadPlaylist = true, syncSponsors = choice,
        )
        return db.playlists().save(1, "u", "Songs", options.toJson())
    }

    private suspend fun ended() = withTimeout(10_000) { manager.tasks.first { l -> l.isNotEmpty() && l.none { it.active } }.single() }

    @Test fun `syncs and retries use the setting of that moment`() = runBlocking(Dispatchers.IO) {
        settings.set(P.sponsorBlock, true)
        manager.sync(link(saved = false))
        val task = ended()
        assertEquals(true, task.options.sponsorBlock)

        settings.set(P.sponsorBlock, false)
        manager.retry(task.id)
        assertEquals(false, ended().options.sponsorBlock)
    }

    @Test fun `deleted songs are downloaded again with the setting too`() = runBlocking(Dispatchers.IO) {
        settings.set(P.sponsorBlock, true)
        assertTrue(manager.restore(link(saved = false), setOf("youtube red")))
        assertEquals(true, ended().options.sponsorBlock)
    }

    @Test fun `the choice of the playlist wins over the setting`() = runBlocking(Dispatchers.IO) {
        settings.set(P.sponsorBlock, true)
        manager.sync(link(saved = true, choice = false))
        assertEquals(false, ended().options.sponsorBlock)
    }

    @Test fun `linking a playlist again keeps its choice, because the download sheet doesn't ask for it`() = runBlocking(Dispatchers.IO) {
        settings.set(P.sponsorBlock, true)
        val link = link(saved = true, choice = false)
        val again = DownloadOptions.fromJson(link.options)!!.copy(audioFormat = "mp3", syncSponsors = null)
        val playlist = MediaInfo(
            url = "u", title = "Songs", uploader = "", thumbnail = null, durationSec = 0, isPlaylist = true, entries = emptyList(),
            formats = emptyList(),
        )
        manager.linkAndSync(playlist, listOf(again to emptyList()))
        assertEquals(again.copy(syncSponsors = false), DownloadOptions.fromJson(db.playlists().get(link.id)!!.options))
        assertEquals(false, ended().options.sponsorBlock)
    }
}
