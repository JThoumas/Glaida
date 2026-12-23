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
class AudioTagsTest {
    private val ctx = RuntimeEnvironment.getApplication()
    private val audio = DownloadOptions(
        type = "audio", destinationId = 1, destinationName = "Music", destinationPath = "/m", playlistSubfolder = false,
        saveThumbnail = false, embedThumbnail = false, sponsorBlock = false, subtitles = false, videoQuality = "best",
        audioFormat = "m4a", audioConvert = "none", audioQuality = "", downloadPlaylist = false,
    )

    private fun tagRules(o: DownloadOptions, embed: Boolean = true): List<String> {
        val command = RequestBuilder.build(ctx, "u", o, Settings(preferencesOf(P.embedMetadata.key to embed)), false).buildCommand()
        return command.withIndex().filter { it.value == "--parse-metadata" }.map { command[it.index + 1] }
    }

    private val noEmail = """%(meta_artist|)s:^[^@\s]+@[^@\s]+\.[^@\s]+(?P<meta_artist>)$"""

    // Without the empty default after "|", yt-dlp writes the text "NA" into the tag when no field has a value.
    @Test fun `unknown audio tags stay empty`() =
        assertEquals(
            listOf(
                "%(release_year,upload_date>%Y|)s:%(meta_date)s",
                "%(artist,creator,uploader,channel|)s:%(meta_artist)s",
                noEmail,
                "%(album,playlist_title|)s:%(meta_album)s",
            ),
            tagRules(audio),
        )

    // yt-dlp puts the uploader in a video's artist tag by itself, so the email rule is needed there too.
    @Test fun `video only gets the artist rules, and nothing with metadata off`() {
        assertEquals(listOf("%(artist,creator,uploader,channel|)s:%(meta_artist)s", noEmail), tagRules(audio.copy(type = "video")))
        assertEquals(emptyList<String>(), tagRules(audio, embed = false))
    }
}
