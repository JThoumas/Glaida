package app.glaida.data

import app.glaida.data.Waveform.Loudness
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveformTest {
    @Test fun `time maps to a point, and never past the last one`() {
        assertEquals(0, Loudness.point(0, 1000, 10))
        assertEquals(0, Loudness.point(-50, 1000, 10)) // Opus can start before zero.
        assertEquals(5, Loudness.point(500, 1000, 10))
        assertEquals(9, Loudness.point(1000, 1000, 10))
        assertEquals(9, Loudness.point(5000, 1000, 10)) // The stated duration can be too short.
        assertEquals(239, Loudness.point(14 * 60 * 1_000_000L, 14 * 60 * 1_000_000L, 240))
    }

    @Test fun `loudness is the root mean square, over all buffers of a point`() {
        val l = Loudness(2)
        l.add(0, 1.0, 4)
        l.add(1, 1.0, 1); l.add(1, 0.0, 3)
        assertArrayEquals(floatArrayOf(0.5f, 0.5f), l.values(), 1e-6f)
    }

    @Test fun `points without audio repeat the one before`() {
        val l = Loudness(4)
        l.add(1, 1.0, 1); l.add(3, 0.25, 1)
        assertArrayEquals(floatArrayOf(0f, 1f, 1f, 0.5f), l.values(), 1e-6f)
    }

    @Test fun `normalizing makes the loudest point 1 and keeps the order`() {
        val v = Waveform.normalize(floatArrayOf(0.1f, 0.2f, 0.4f))
        assertEquals(1f, v[2], 1e-6f)
        assertTrue(v[0] > 0f && v[0] < v[1] && v[1] < v[2])
    }

    @Test fun `silence stays flat instead of being blown up`() {
        assertArrayEquals(FloatArray(3), Waveform.normalize(floatArrayOf(0f, 1e-6f, 0f)), 0f)
        assertEquals(0, Waveform.normalize(FloatArray(0)).size)
    }

    @Test fun `resampling averages every value into exactly one bar`() {
        assertArrayEquals(floatArrayOf(0.5f, 2.5f), Waveform.resample(floatArrayOf(0f, 1f, 2f, 3f), 2), 1e-6f)
        val v = FloatArray(240) { 1f }
        for (n in 1..240) assertArrayEquals(FloatArray(n) { 1f }, Waveform.resample(v, n), 1e-6f)
        assertEquals(240, Waveform.resample(v, 500).size)
    }

    @Test fun `the cached bytes come back as the same values`() {
        val v = FloatArray(240) { it / 239f }
        assertArrayEquals(v, Waveform.fromBytes(Waveform.toBytes(v)), 1 / 255f)
    }

    private val low = floatArrayOf(0f, 0.2f, 1f)
    private val high = floatArrayOf(1f, 0.6f, 0f)

    @Test fun `bars move from one song's heights to the next one's`() {
        assertArrayEquals("start", low, Waveform.between(low, high, 0f), 1e-6f)
        assertArrayEquals("halfway", floatArrayOf(0.5f, 0.4f, 0.5f), Waveform.between(low, high, 0.5f), 1e-6f)
        assertArrayEquals("end", high, Waveform.between(low, high, 1f), 1e-6f)
    }

    @Test fun `bars grow out of a flat line for the first song`() {
        assertArrayEquals(FloatArray(3), Waveform.between(null, high, 0f), 0f)
        assertArrayEquals(floatArrayOf(0.5f, 0.3f, 0f), Waveform.between(null, high, 0.5f), 1e-6f)
    }

    @Test fun `another song halfway goes on from the heights on the screen`() {
        val shown = Waveform.between(low, high, 0.5f)
        assertArrayEquals(shown, Waveform.between(shown, low, 0f), 0f)
        assertArrayEquals(low, Waveform.between(shown, low, 1f), 1e-6f)
    }
}
