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

    private val names = "%(artist,creator,uploader|)s\n%(channel|)s\n%(uploader_id|)s\n"
    private val firstName = """^(?:(?:[^@\s]+@[^@\s]+\.[^@\s]+)?\n)*(?P<meta_artist>.*)"""

    // Without the empty default after "|", yt-dlp writes the text "NA" into the tag when no field has a value.
    @Test fun `unknown audio tags stay empty`() =
        assertEquals(
            listOf(
                "%(release_year,upload_date>%Y|)s:%(meta_date)s",
                "$names:$firstName",
                "%(album,playlist_title|)s:%(meta_album)s",
            ),
            tagRules(audio),
        )

    // yt-dlp reads the rule with Python's regex, which does the same as Kotlin's here.
    @Test fun `the artist is the first name that is not an email address`() {
        fun artist(uploader: String = "", channel: String = "", id: String = "") =
            Regex(firstName.replace("?P<meta_artist>", "")).find("$uploader\n$channel\n$id\n")!!.groupValues[1]
        assertEquals("Name", artist("Name", "Channel", "@id"))
        assertEquals("Channel", artist("a@b.com", "Channel", "@id"))
        assertEquals("Channel", artist(channel = "Channel"))
        assertEquals("@id", artist("a@b.com", "c@d.com", "@id"))
        assertEquals("", artist("a@b.com", id = "c@d.com"))
        assertEquals("DJ @ Home feat. a@b.c", artist("DJ @ Home feat. a@b.c", "Channel"))
        assertEquals("", artist())
    }

    // yt-dlp puts the uploader in a video's artist tag by itself, so the rule is needed there too.
    @Test fun `video only gets the artist rule, and nothing with metadata off`() {
        assertEquals(listOf("$names:$firstName"), tagRules(audio.copy(type = "video")))
        assertEquals(emptyList<String>(), tagRules(audio, embed = false))
    }
}
