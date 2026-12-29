package app.glaida.download

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import app.glaida.data.P
import app.glaida.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Test

class RequestBuilderTest {

    // --- tokenizer ---

    @Test fun `splits on whitespace`() =
        assertEquals(listOf("-f", "ba", "-x"), RequestBuilder.tokenize("  -f   ba\t-x "))

    @Test fun `double quotes keep spaces`() =
        assertEquals(listOf("-o", "%(title)s - %(id)s.%(ext)s"), RequestBuilder.tokenize("-o \"%(title)s - %(id)s.%(ext)s\""))

    @Test fun `single quotes keep double quotes inside`() =
        assertEquals(listOf("--ppa", "x:\"y\""), RequestBuilder.tokenize("--ppa 'x:\"y\"'"))

    @Test fun `quotes join adjacent text`() =
        assertEquals(listOf("--sub-langs=en,de"), RequestBuilder.tokenize("--sub-langs='en,de'"))

    @Test fun `empty quotes are an empty token`() =
        assertEquals(listOf("--a", "", "--b"), RequestBuilder.tokenize("--a \"\" --b"))

    @Test fun `blank command has no tokens`() {
        assertEquals(emptyList<String>(), RequestBuilder.tokenize(""))
        assertEquals(emptyList<String>(), RequestBuilder.tokenize("   "))
    }

    @Test fun `unclosed quote runs to the end`() =
        assertEquals(listOf("-o", "a b"), RequestBuilder.tokenize("-o \"a b"))

    // --- SponsorBlock rules ---

    @Test fun `sponsor rules split into remove and mark`() =
        assertEquals(
            listOf("sponsor", "selfpromo") to listOf("intro"),
            RequestBuilder.sponsorRules("sponsor=remove;intro=mark;selfpromo=remove;bad;=remove;outro=skip"),
        )

    // --- output template ---

    private fun opts(playlist: Boolean = false, subfolder: Boolean = false) = DownloadOptions(
        type = "audio", destinationId = 1, destinationName = "Music", destinationPath = "/m",
        playlistSubfolder = subfolder, saveThumbnail = false, embedThumbnail = false, sponsorBlock = false,
        subtitles = false, videoQuality = "best", audioFormat = "m4a", audioConvert = "none", audioQuality = "",
        downloadPlaylist = playlist,
    )

    private fun settings(vararg pairs: Preferences.Pair<*>) =
        Settings(if (pairs.isEmpty()) emptyPreferences() else preferencesOf(*pairs))

    @Test fun `default template`() =
        assertEquals("%(title).200B.%(ext)s", RequestBuilder.outputTemplate(opts(), settings(), isPlaylist = false))

    @Test fun `blank template falls back to the title`() =
        assertEquals(
            "%(title).200B.%(ext)s",
            RequestBuilder.outputTemplate(opts(), settings(P.outputTemplate.key to "  "), isPlaylist = false),
        )

    @Test fun `template with ext is not given a second one`() =
        assertEquals(
            "%(artist)s - %(title)s.%(ext)s",
            RequestBuilder.outputTemplate(opts(), settings(P.outputTemplate.key to "%(artist)s - %(title)s.%(ext)s"), false),
        )

    @Test fun `extractor subfolder`() =
        assertEquals(
            "%(extractor)s/%(title).200B.%(ext)s",
            RequestBuilder.outputTemplate(opts(), settings(P.subdirExtractor.key to true), false),
        )

    @Test fun `playlist subfolder and index prefix only for a playlist download`() {
        val s = settings(P.playlistIndexPrefix.key to true)
        assertEquals(
            "%(playlist_title)s/%(playlist_index)s - %(title).200B.%(ext)s",
            RequestBuilder.outputTemplate(opts(playlist = true, subfolder = true), s, isPlaylist = true),
        )
        // A single video, or a playlist link downloaded as one item, gets neither.
        assertEquals("%(title).200B.%(ext)s", RequestBuilder.outputTemplate(opts(subfolder = true), s, isPlaylist = false))
        assertEquals("%(title).200B.%(ext)s", RequestBuilder.outputTemplate(opts(subfolder = true), s, isPlaylist = true))
    }

    @Test fun `the place of the playlist's subfolder matches the template`() {
        val bySite = settings(P.subdirExtractor.key to true)
        val o = opts(playlist = true, subfolder = true)
        for (s in listOf(settings(), bySite)) {
            assertEquals("%(playlist_title)s", RequestBuilder.outputTemplate(o, s, true).split('/')[RequestBuilder.playlistDir(o, s, true)!!])
        }
        assertEquals(null, RequestBuilder.playlistDir(o, bySite, isPlaylist = false))
        assertEquals(null, RequestBuilder.playlistDir(opts(playlist = true), bySite, isPlaylist = true))
    }

    // --- item 1.2: the fallback guard ---

    @Test fun `printed paths win`() =
        assertEquals(listOf("/a"), producedFiles("command", listOf("/a")) { error("must not guess") })

    @Test fun `custom commands guess from the folder`() =
        assertEquals(listOf("/g"), producedFiles("command", emptyList()) { listOf("/g") })

    @Test fun `audio and video never guess`() {
        assertEquals(emptyList<String>(), producedFiles("audio", emptyList()) { error("must not guess") })
        assertEquals(emptyList<String>(), producedFiles("video", emptyList()) { error("must not guess") })
    }
}
