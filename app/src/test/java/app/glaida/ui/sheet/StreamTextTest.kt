package app.glaida.ui.sheet

import android.app.Application
import app.glaida.data.english
import app.glaida.download.InfoFetcher
import app.glaida.download.Streams
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class StreamTextTest {
    private fun formats(name: String) = InfoFetcher.parse("u", Json.parseToJsonElement(javaClass.getResource("/streams/$name.json")!!.readText()).jsonObject).formats

    private fun audio(format: String = "m4a", convert: String = "none") = Streams.Wish(true, "best", format, convert, compat = true, av1 = false, allAudio = false, custom = false)
    private fun video(resolution: String = "best", compat: Boolean = true, allAudio: Boolean = false, custom: Boolean = false) =
        Streams.Wish(false, resolution, "m4a", "none", compat, false, allAudio, custom)

    private fun saved(name: String, w: Streams.Wish, kbps: String = "", part: Boolean = false, video: String? = null, sound: String? = null) =
        saved(Streams.choose(formats(name), w, video, sound)!!, w, kbps, part).english()

    @Test fun `a song says its format, bitrate and size`() {
        assertEquals("M4A · 130 kbps · 3.3 MB", saved("song", audio()))
        assertEquals("Opus · 129 kbps · 3.3 MB", saved("song", audio("opus")))
        assertEquals("M4A · 130 kbps", saved("song", audio(), part = true))
        // The bitrate to convert to has nothing to do with it.
        assertEquals("M4A · 130 kbps · 3.3 MB", saved("song", audio(), kbps = "320"))
    }

    @Test fun `a converted song says what it's made of`() {
        assertEquals("MP3 · 192 kbps · from Opus", saved("song", audio(convert = "mp3"), kbps = "192"))
        assertEquals("MP3 · from Opus", saved("song", audio(convert = "mp3")))
        assertEquals("M4A · from Opus", saved("song", audio(convert = "m4a")))
        assertEquals("M4A · 130 kbps · 3.3 MB", saved("song", audio(convert = "m4a"), kbps = "192", sound = "140"))
    }

    @Test fun `a video says its resolution, codecs and the size of both`() {
        assertEquals("1080p60 · H.264 + M4A · 163.1 MB", saved("hdr", video()))
        assertEquals("2160p60 · HDR · VP9 + Opus · 1.1 GB", saved("hdr", video(compat = false)))
        assertEquals("360p · H.264 · about 15.7 MB", saved("mixed", video("360")))
        assertEquals("1080p60 · H.264 + sound", saved("hdr", video(custom = true), video = "299"))
        assertTrue(saved("hdr", video(allAudio = true)).startsWith("1080p60 · H.264 + 12 audio tracks"))
    }

    @Test fun `nothing is made up if the site says little`() {
        assertEquals("AVI", saved("archive", audio()))
        assertEquals("720p · AVI · 316.9 MB", saved("archive", video()))
    }

    @Test fun `a stream says everything that's known`() {
        val all = formats("mixed").associateBy { it.id }
        assertEquals("M4A · 129 kbps", streamTitle(all.getValue("140")))
        assertEquals("4.8 MB · 44.1 kHz · Stereo · ID 140", streamDetails(all.getValue("140"), several = false).english())
        assertEquals("4.8 MB · 44.1 kHz · Stereo · German · ID 140-1", streamDetails(all.getValue("140-1"), several = true).english())
        assertEquals("5.0 MB · 48 kHz · Stereo · Stable volume · ID 251-drc", streamDetails(all.getValue("251-drc"), several = false).english())
        assertEquals("Dolby Digital · 384 kbps", streamTitle(all.getValue("380")))
        assertEquals("about 15.7 MB · 421 kbps · with sound · ID 18", streamDetails(all.getValue("18"), several = false).english())
    }

    @Test fun `the list has the best first, and no doubles in small parts`() {
        val videos = listed(formats("hdr"), video = true)
        assertEquals("701", videos.first().id)
        assertFalse(videos.any { it.inParts })
        assertEquals("251", listed(formats("hdr"), video = false).first().id)
        assertFalse(listed(formats("hdr"), video = false).any { it.acodec == null })
        assertEquals(listOf("2", "1", "0"), listed(formats("archive"), video = true).map { it.id })
        assertEquals(listOf("hls_opus", "http_mp3"), listed(formats("onlysound"), video = false).map { it.id })
    }
}
