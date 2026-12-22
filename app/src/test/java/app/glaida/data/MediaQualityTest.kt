package app.glaida.data

import app.glaida.data.MediaQuality.FileSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class MediaQualityTest {
    private fun short(q: Quality?) = MediaQuality.short(q!!)
    private fun chips(q: Quality?) = MediaQuality.chips(q!!)
    private fun full(q: Quality?) = MediaQuality.full(q!!)

    @Test fun `audio shows format and the track's bitrate`() {
        val q = MediaQuality.of("Song.m4a", "audio/mp4a-latm", trackBitRate = 129_478, sampleRateHz = 44_100) {
            fail("the track has a bitrate"); null
        }
        assertEquals("M4A · 129 kbps", short(q))
        assertEquals(listOf("M4A", "AAC", "129 kbps", "44.1 kHz"), chips(q))
        assertEquals("44.1 kHz  129 kbps  aac", full(q))
    }

    @Test fun `video shows resolution, and no audio bitrate`() {
        val q = MediaQuality.of("Clip.mp4", "audio/mp4a-latm", "video/avc", 128_000, 48_000, 1920, 1080) {
            fail("the size is mostly video"); null
        }
        assertEquals("MP4 · 1080p", short(q))
        assertEquals(listOf("MP4", "H.264", "1080p", "48 kHz"), chips(q))
        assertEquals("48 kHz  1080p  h.264", full(q))
    }

    @Test fun `portrait video is named by its shorter side`() {
        assertEquals("WEBM · 1080p", short(MediaQuality.of("Short.webm", null, "video/x-vnd.on2.vp9", width = 1080, height = 1920)))
    }

    @Test fun `without a track bitrate the file size is used, minus the cover art`() {
        // 1 000 000 bytes of audio in 50 s is 160 kbps; the 200 000 byte cover must not count.
        val q = MediaQuality.of("a.opus", "audio/opus", sampleRateHz = 48_000) { FileSize(1_200_000, 200_000, 50_000) }
        assertEquals("OPUS · 160 kbps", short(q))
        assertEquals(listOf("OPUS", "160 kbps", "48 kHz"), chips(q))
        assertEquals("48 kHz  160 kbps  opus", full(q))
    }

    @Test fun `mp3 ignores the first frame's bitrate`() {
        val q = MediaQuality.of("vbr.mp3", "audio/mpeg", trackBitRate = 32_000) { FileSize(1_000_000, 0, 50_000) }
        assertEquals("MP3 · 160 kbps", short(q))
    }

    @Test fun `unknown values are left out, never zero`() {
        val none = MediaQuality.of("a.ogg", "audio/x-unknown", trackBitRate = 0, sampleRateHz = 0)
        assertEquals("OGG", short(none))
        assertEquals(listOf("OGG"), chips(none))
        assertEquals("ogg", full(none))
        assertNull(MediaQuality.of("a.opus", "audio/opus") { FileSize(1_000_000, 0, 0) }!!.kbps)      // no duration
        assertNull(MediaQuality.of("a.opus", "audio/opus") { FileSize(1_000, 2_000, 5_000) }!!.kbps)  // art bigger than the file
        assertNull(MediaQuality.of("a.opus", "audio/opus") { FileSize(10, 0, 5_000) }!!.kbps)         // rounds to 0
        assertNull(MediaQuality.of("v.mp4", null, "video/avc", width = 0, height = 0)!!.height)
        assertEquals("MP4", short(MediaQuality.of("v.mp4", null, "video/avc")))
    }

    @Test fun `a file with no media track has no quality`() {
        assertNull(MediaQuality.of("broken.mp3"))
    }
}
