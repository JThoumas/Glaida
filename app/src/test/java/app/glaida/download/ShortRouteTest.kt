package app.glaida.download

import android.app.Application
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import app.glaida.data.P
import app.glaida.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ShortRouteTest {
    private val video = "https://www.youtube.com/watch?v=aaaaaaaaaaa"

    private fun opts(type: String = "audio", subtitles: Boolean = false, formatId: String? = null) = DownloadOptions(
        type = type, destinationId = 1, destinationName = "Music", destinationPath = "/m", playlistSubfolder = false,
        saveThumbnail = false, embedThumbnail = false, sponsorBlock = false, subtitles = subtitles, videoQuality = "best",
        audioFormat = "m4a", audioConvert = "none", audioQuality = "", downloadPlaylist = false, formatId = formatId,
    )

    private fun settings(vararg pairs: Preferences.Pair<*>) = Settings(mutablePreferencesOf(*pairs))

    private fun fits(url: String = video, o: DownloadOptions = opts(), s: Settings = settings()) = ShortRoute.fits(url, o, s)

    /** Everything that comes after an `--extractor-args`. */
    private fun extractorArgs(o: DownloadOptions, short: Boolean, s: Settings = settings()): List<String> {
        val command = RequestBuilder.build(RuntimeEnvironment.getApplication(), video, o, s, false, archive = null, short = short).buildCommand()
        return command.indices.filter { command[it] == "--extractor-args" }.map { command[it + 1] }
    }

    @Test fun `only links to YouTube take it`() {
        assertTrue(fits())
        assertTrue(fits("https://youtu.be/aaaaaaaaaaa"))
        assertTrue(fits("https://music.youtube.com/playlist?list=PL1"))
        assertFalse(fits("https://artist.bandcamp.com/track/song"))
        assertFalse(fits("https://example.com/?u=youtube.com"))
        assertFalse(fits("not a link"))
    }

    @Test fun `not with cookies, a custom command or a format of the user's own`() {
        assertFalse(fits(s = settings(P.cookies.key to true)))
        assertFalse(fits(o = opts(type = "command")))
        assertFalse(fits(s = settings(P.customFormat.key to true, P.customFormatValue.key to "258")))
        assertFalse(fits(s = settings(P.formatSorting.key to true, P.formatSortingValue.key to "channels")))
    }

    @Test fun `a stream from the list takes it too`() {
        assertTrue(fits(o = opts(formatId = "251")))
        assertTrue(fits(o = opts("video", formatId = "137+ba/137")))
    }

    @Test fun `a custom format that is off or empty doesn't matter`() {
        assertTrue(fits(s = settings(P.customFormat.key to false, P.customFormatValue.key to "258")))
        assertTrue(fits(s = settings(P.customFormat.key to true, P.customFormatValue.key to " ")))
        assertTrue(fits(s = settings(P.formatSorting.key to true, P.formatSortingValue.key to "")))
    }

    @Test fun `a song asks one client, and a video also the one with surround sound`() {
        assertEquals(listOf("youtube:player_client=visionos"), extractorArgs(opts(), short = true))
        assertEquals(listOf("youtube:player_client=visionos,tv_samsung"), extractorArgs(opts("video"), short = true))
        assertEquals(emptyList<String>(), extractorArgs(opts(), short = false))
        assertEquals(emptyList<String>(), extractorArgs(opts("video"), short = false))
    }

    @Test fun `subtitles share the option, because a second one would replace the first`() {
        val s = settings(P.translatedSubs.key to false)
        assertEquals(listOf("youtube:player_client=visionos,tv_samsung;skip=translated_subs"), extractorArgs(opts("video", subtitles = true), short = true, s))
        assertEquals(listOf("youtube:skip=translated_subs"), extractorArgs(opts("video", subtitles = true), short = false, s))
    }

    @Test fun `what YouTube refuses is tried again`() {
        assertTrue(ShortRoute.isRefused("ERROR: unable to download video data: HTTP Error 403: Forbidden"))
        assertTrue(ShortRoute.isRefused("ERROR: [youtube] aaaaaaaaaaa: Requested format is not available. Use --list-formats for a list of available formats"))
        assertTrue(ShortRoute.isRefused("ERROR: [youtube] aaaaaaaaaaa: Sign in to confirm your age."))
    }

    @Test fun `what can't work the normal way either is not tried again`() {
        assertFalse(ShortRoute.isRefused("ERROR: [youtube] aaaaaaaaaaa: Private video. Sign in if you've been granted access to this video"))
        assertFalse(ShortRoute.isRefused("ERROR: [youtube] aaaaaaaaaaa: Unable to download API page: [Errno 7] No address associated with hostname"))
        assertFalse(ShortRoute.isRefused("ERROR: unable to write data: [Errno 28] No space left on device"))
        assertFalse(ShortRoute.isRefused("WARNING: [youtube] aaaaaaaaaaa: HTTP Error 403: Forbidden. Retrying (1/3)..."))
    }
}
