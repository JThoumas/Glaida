package app.glaida.player.eq

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round

/**
 * Applies a profile to 16-bit samples. A new profile fades in over [RAMP_MS], so that moving a slider doesn't click.
 * Without a profile the samples come out exactly as they went in. Not thread safe.
 */
internal class EqEngine(private val sampleRate: Int, private val channels: Int) {
    private val rampFrames = max(1, sampleRate * RAMP_MS / 1000)
    private val samples = ShortArray(BLOCK_FRAMES * channels)
    private val now = DoubleArray(samples.size)
    private val later = DoubleArray(samples.size)

    private var wanted: EqProfile? = null
    private var applied: EqProfile? = null
    private var chain: Chain? = null
    private var nextChain: Chain? = null
    private var rampLeft = 0

    /** Null turns the equalizer off. */
    fun set(profile: EqProfile?) { wanted = profile }

    /** For a new position in the song: forgets the sound before it, and applies the profile without fading. */
    fun reset() {
        applied = wanted
        chain = build(applied)
        nextChain = null
        rampLeft = 0
    }

    /** Both buffers need the byte order of the samples. [output] needs room for all of [input]. */
    fun process(input: ByteBuffer, output: ByteBuffer) {
        while (input.remaining() >= 2 * channels) {
            if (rampLeft == 0 && wanted != applied) {
                applied = wanted
                nextChain = build(applied)
                if (chain != null || nextChain != null) rampLeft = rampFrames
            }
            if (rampLeft == 0 && chain == null) {
                output.put(input)
                return
            }
            var frames = min(BLOCK_FRAMES, input.remaining() / (2 * channels))
            if (rampLeft > 0) frames = min(frames, rampLeft)
            val count = frames * channels
            input.asShortBuffer().get(samples, 0, count)
            input.position(input.position() + 2 * count)

            run(chain, now, frames)
            if (rampLeft > 0) {
                run(nextChain, later, frames)
                for (i in 0 until count) {
                    val share = (rampFrames - rampLeft + i / channels + 1).toDouble() / rampFrames
                    now[i] += (later[i] - now[i]) * share
                }
                rampLeft -= frames
                if (rampLeft == 0) {
                    chain = nextChain
                    nextChain = null
                }
            }
            for (i in 0 until count) samples[i] = round(now[i]).coerceIn(-32768.0, 32767.0).toInt().toShort()
            output.asShortBuffer().put(samples, 0, count)
            output.position(output.position() + 2 * count)
        }
    }

    private fun run(chain: Chain?, block: DoubleArray, frames: Int) {
        for (i in 0 until frames * channels) block[i] = samples[i].toDouble()
        chain?.run(block, frames)
    }

    private fun build(profile: EqProfile?): Chain? {
        val curve = EqCurve(profile?.limited() ?: return null, sampleRate)
        if (curve.filters.isEmpty() && curve.preamp == 0.0) return null
        return Chain(curve.filters.toTypedArray(), 10.0.pow(curve.preamp / 20), channels, exp(-1000.0 / (RELEASE_MS * sampleRate)))
    }

    /** The filters of one profile, with what they remember of the sound so far. */
    private class Chain(private val filters: Array<Biquad>, private val gain: Double, private val channels: Int, private val release: Double) {
        private val memory = DoubleArray(filters.size * channels * 2)
        private var limit = 1.0

        fun run(block: DoubleArray, frames: Int) {
            val end = frames * channels
            for (i in 0 until end) block[i] *= gain
            var m = 0
            for (f in filters) for (channel in 0 until channels) {
                var z1 = memory[m]
                var z2 = memory[m + 1]
                var i = channel
                while (i < end) {
                    val x = block[i]
                    val y = f.b0 * x + z1
                    z1 = f.b1 * x - f.a1 * y + z2
                    z2 = f.b2 * x - f.a2 * y
                    block[i] = y
                    i += channels
                }
                // In silence these shrink forever, and calculating with extremely small numbers is slow.
                memory[m++] = if (abs(z1) < TINY) 0.0 else z1
                memory[m++] = if (abs(z2) < TINY) 0.0 else z2
            }
            limit(block, end)
        }

        /** Turns down what would still be too loud, all channels alike, and lets the volume come back slowly. */
        private fun limit(block: DoubleArray, end: Int) {
            var frame = 0
            while (frame < end) {
                var peak = 0.0
                for (i in frame until frame + channels) peak = max(peak, abs(block[i]))
                limit = 1 - (1 - limit) * release
                if (peak * limit > LOUDEST) limit = LOUDEST / peak
                for (i in frame until frame + channels) block[i] *= limit
                frame += channels
            }
        }
    }

    private companion object {
        const val RAMP_MS = 30
        const val RELEASE_MS = 100
        const val BLOCK_FRAMES = 256
        const val LOUDEST = 32767.0
        const val TINY = 1e-15
    }
}
