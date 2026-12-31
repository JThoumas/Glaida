package app.glaida.ui.folders

import app.glaida.data.MediaInfo
import app.glaida.data.Quality
import app.glaida.data.SongDetails
import app.glaida.data.SongDetails.Tag
import app.glaida.data.db.Play
import app.glaida.data.english
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class SongInfoTest {
    @Test fun `the format line lists everything that's known`() {
        Locale.setDefault(Locale.ROOT)
        val info = MediaInfo.Info("One", "Someone", 61_000, null, Quality("M4A", "AAC", 129, 44100))
        assertEquals(
            listOf("AAC LC", "1:01", "44.1 kHz", "Stereo", "129 kbps", "Gapless", "2.0 KB"),
            line(info, SongDetails(codec = "AAC LC", channels = 2, gapless = true), 2048),
        )
        assertEquals(listOf("AAC", "1:01", "44.1 kHz", "129 kbps"), line(info, null, 0))
        assertEquals(emptyList<String>(), line(null, SongDetails(), 0))
    }

    @Test fun `the format line wraps only between its parts, and has no empty length`() {
        assertEquals("AAC\u00a0LC\u00a0\u00a0·  128\u00a0kbps", unbroken(listOf("AAC LC", "128 kbps")))
        assertEquals(emptyList<String>(), line(MediaInfo.Info("One", null, 400, null), null, 0))
    }

    @Test fun `a video names both codecs, and lossless audio its bit depth`() {
        Locale.setDefault(Locale.ROOT)
        val video = MediaInfo.Info("One", null, 0, null, Quality("MP4", "H.264", null, 48000, 1080))
        assertEquals(listOf("H.264", "1080p", "AAC LC", "48 kHz", "5.1"), line(video, SongDetails(codec = "AAC LC", channels = 6), 0))
        assertEquals(listOf("H.264", "1080p", "48 kHz"), line(video, null, 0))
        assertEquals(listOf("FLAC", "24 bit", "Mono"), line(null, SongDetails(codec = "FLAC", channels = 1, bitDepth = 24), 0))
    }

    private fun line(info: MediaInfo.Info?, d: SongDetails?, bytes: Long) = formatLine(info, d, bytes).map { it.english() }

    private fun fields(d: SongDetails) = infoFields(d).map { (name, value) -> name.english() to value.english() }

    @Test fun `the cover comes before the long tags`() {
        val tags = mapOf(Tag.Title to "One", Tag.Composer to "Me", Tag.Comment to "Nice", Tag.Lyrics to "La")
        assertEquals(
            listOf("Title" to "One", "Composer" to "Me", "Cover" to "640 × 480  ·  JPEG  ·  2.0 KB\nIn the file", "Comment" to "Nice", "Lyrics" to "La"),
            fields(SongDetails(tags, cover = SongDetails.Cover(640, 480, "JPEG", 2048, null))),
        )
        assertEquals(listOf("Cover" to "1 × 1  ·  2.0 KB\nOne.webp"), fields(SongDetails(cover = SongDetails.Cover(1, 1, "", 2048, "One.webp"))))
        assertEquals(emptyList<Pair<String, String>>(), fields(SongDetails()))
    }

    @Test fun `a track says how many there are`() =
        assertEquals(listOf("Track" to "3 of 12", "Disc" to "1"), fields(SongDetails(mapOf(Tag.Track to "3/12", Tag.Disc to "1"))))

    @Test fun `times played`() {
        assertTrue(playedText(Play("/m/a.mp3", 0)).english().startsWith("1 time, last on "))
        assertTrue(playedText(Play("/m/a.mp3", 0, 12)).english().startsWith("12 times, last on "))
    }

    @Test fun `links end before the punctuation`() {
        fun found(text: String) = links(text).map { text.substring(it) }
        assertEquals(
            listOf("https://a.b/c?d=e&f=g", "http://x.y", "https://en.wikipedia.org/wiki/One_(song)", "HTTPS://Z.Z"),
            found("See https://a.b/c?d=e&f=g. Or (http://x.y), https://en.wikipedia.org/wiki/One_(song)\nHTTPS://Z.Z"),
        )
        assertEquals(emptyList<String>(), found("nothing here: https:// or a.b"))
    }
}
