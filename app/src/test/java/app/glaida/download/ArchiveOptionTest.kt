package app.glaida.download

import android.app.Application
import androidx.datastore.preferences.core.preferencesOf
import app.glaida.data.P
import app.glaida.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ArchiveOptionTest {
    private val ctx = RuntimeEnvironment.getApplication()
    private val options = DownloadOptions(
        type = "audio", destinationId = 1, destinationName = "Music", destinationPath = "/m", playlistSubfolder = false,
        saveThumbnail = false, embedThumbnail = false, sponsorBlock = false, subtitles = false, videoQuality = "best",
        audioFormat = "m4a", audioConvert = "none", audioQuality = "", downloadPlaylist = true,
    )
    private val off = Settings(preferencesOf(P.archive.key to false))
    private val on = Settings(preferencesOf(P.archive.key to true))
    private val private = Settings(preferencesOf(P.archive.key to true, P.privateMode.key to true))

    private fun archives(command: List<String>) =
        command.withIndex().filter { it.value == "--download-archive" }.map { command[it.index + 1] }

    @Test fun `a linked playlist uses only its own archive, whatever the settings`() {
        val own = Files.playlistArchive(ctx, 5)
        listOf(off, on, private).forEach { s ->
            assertEquals(listOf(own.absolutePath), archives(RequestBuilder.build(ctx, "u", options, s, true, own).buildCommand()))
        }
    }

    @Test fun `other downloads use the global archive when it's on and not private`() {
        fun of(s: Settings) = archives(RequestBuilder.build(ctx, "u", options, s, true).buildCommand())
        assertEquals(emptyList<String>(), of(off))
        assertEquals(listOf(Files.archiveFile(ctx).absolutePath), of(on))
        assertEquals(emptyList<String>(), of(private))
    }
}
