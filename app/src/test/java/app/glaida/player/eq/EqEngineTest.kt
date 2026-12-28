package app.glaida.player.eq

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class EqEngineTest {
    private val headphones = EqProfile(
        listOf(
            EqBand(EqBandType.LOW_SHELF, 105.0, 5.5, 0.7),
            EqBand(EqBandType.PEAK, 220.0, -3.1, 0.9),
            EqBand(EqBandType.PEAK, 3100.0, 4.2, 2.4),
            EqBand(EqBandType.HIGH_SHELF, 9000.0, -2.5, 0.7),
        ),
    )

    private fun engine(profile: EqProfile?, rate: Int = 48_000, channels: Int = 1) =
        EqEngine(rate, channels).apply { set(profile); reset() }

    private fun EqEngine.run(input: ShortArray, chunk: Int = input.size): ShortArray {
        val result = ShortArray(input.size)
        var at = 0
        while (at < input.size) {
            val n = minOf(chunk, input.size - at)
            val from = ByteBuffer.allocateDirect(2 * n).order(ByteOrder.nativeOrder())
            from.asShortBuffer().put(input, at, n)
            val to = ByteBuffer.allocateDirect(2 * n).order(ByteOrder.nativeOrder())
            process(from, to)
            assertEquals(0, from.remaining())
            to.flip()
            assertEquals(2 * n, to.remaining())
            to.asShortBuffer().get(result, at, n)
            at += n
        }
        return result
    }

    private fun tone(hz: Double, level: Double, frames: Int, rate: Int = 48_000) =
        ShortArray(frames) { (level * sin(2 * PI * hz * it / rate)).toInt().toShort() }

    private fun noise(count: Int) = Random(1).let { r -> ShortArray(count) { r.nextInt(-32768, 32768).toShort() } }

    private fun loudness(s: ShortArray, from: Int) = sqrt((from until s.size).sumOf { s[it].toDouble() * s[it] } / (s.size - from))

    @Test fun `a tone gets as much louder as the curve says`() {
        for (rate in listOf(44_100, 48_000)) {
            val curve = EqCurve(headphones, rate)
            for (hz in listOf(40.0, 105.0, 220.0, 1000.0, 3100.0, 9000.0, 16_000.0)) {
                val input = tone(hz, 8000.0, rate, rate)
                val output = engine(headphones, rate).run(input)
                val measured = 20 * log10(loudness(output, rate / 2) / loudness(input, rate / 2))
                assertEquals("$hz Hz at $rate", curve.db(hz) + curve.preamp, measured, 0.03)
            }
        }
    }

    @Test fun `off or flat, every sample stays the same`() {
        val input = noise(20_000)
        assertArrayEquals(input, engine(null, channels = 2).run(input, 1234))
        assertArrayEquals(input, engine(EqProfile(), channels = 2).run(input, 1234))
        assertArrayEquals(input, engine(EqProfile(listOf(EqBand(EqBandType.PEAK, 1000.0, 0.0, 1.0)))).run(input))
    }

    @Test fun `loud sound with boosts is turned down instead of wrapping around`() {
        val boost = EqProfile(listOf(EqBand(EqBandType.PEAK, 1000.0, 12.0, 1.0)), preamp = 12.0)
        val input = tone(1000.0, 8000.0, 48_000)
        val output = engine(boost).run(input)
        // A wrapped sample would have the opposite sign.
        val wrapped = input.indices.count { abs(input[it].toInt()) > 5_000 && it > 100 && input[it] * output[it] < 0 }
        assertEquals(0, wrapped)
        assertTrue(output.any { it > 32_000 })
        engine(boost).run(noise(48_000))
    }

    @Test fun `the size of the chunks makes no difference`() {
        val input = noise(9_600)
        val whole = engine(headphones, channels = 2).run(input)
        for (chunk in listOf(2, 14, 512, 1000)) assertArrayEquals("$chunk", whole, engine(headphones, channels = 2).run(input, chunk))
    }

    @Test fun `each channel sounds as it would alone`() {
        val left = tone(200.0, 6000.0, 9_600)
        val right = tone(3000.0, 9000.0, 9_600)
        val both = engine(headphones, channels = 2).run(ShortArray(19_200) { if (it % 2 == 0) left[it / 2] else right[it / 2] })
        assertArrayEquals(engine(headphones).run(left), ShortArray(9_600) { both[2 * it] })
        assertArrayEquals(engine(headphones).run(right), ShortArray(9_600) { both[2 * it + 1] })
    }

    @Test fun `switching during a song has no click, and ends at exactly the new sound`() {
        // Each part ends at the top of a wave, where a sudden change is the easiest to hear.
        val size = 47_880
        val song = tone(100.0, 10_000.0, 3 * size)
        val (first, second, third) = List(3) { song.copyOfRange(it * size, (it + 1) * size) }
        val steepest = song.toList().zipWithNext { a, b -> abs(b - a) }.max()
        val quiet = EqProfile(preamp = -20.0)
        val e = engine(null)
        val before = e.run(first)
        e.set(quiet)
        val on = e.run(second)
        e.set(null)
        val off = e.run(third)
        assertTrue((before + on + off).toList().zipWithNext { a, b -> abs(b - a) }.max() <= steepest + 10)
        assertArrayEquals(third.copyOfRange(2_000, size), off.copyOfRange(2_000, size))
        assertArrayEquals(engine(quiet).run(second).copyOfRange(2_000, size), on.copyOfRange(2_000, size))
    }

    @Test fun `a change during a fade is applied after it`() {
        val e = engine(null)
        val input = tone(1000.0, 10_000.0, 480)
        e.set(EqProfile(preamp = -6.0))
        e.run(input)
        e.set(EqProfile(preamp = -20.0))
        repeat(10) { e.run(input) }
        assertArrayEquals(engine(EqProfile(preamp = -20.0)).run(input), e.run(input))
    }

    @Test fun `after seeking nothing of the old sound is left`() {
        val e = engine(headphones)
        e.run(noise(4_800))
        e.reset()
        assertTrue(e.run(ShortArray(4_800)).all { it == 0.toShort() })
    }
}
