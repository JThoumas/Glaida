package app.glaida.data

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * How loud a file is along its length, for the full player's seek bar (D17): [POINTS] values from 0 to 1. The audio is
 * decoded once and the result kept in `cacheDir/waveform`.
 */
object Waveform {
    const val POINTS = 240

    /** Longer files are only sampled at each point, because decoding hours of audio would take too long. */
    private const val DECODE_ALL_US = 15 * 60 * 1_000_000L
    /** How much is decoded at each point of a long file. */
    private const val SAMPLE_US = 200_000L
    private const val WAIT_US = 5_000L
    /** Gives up on a decoder that has done nothing for this many waits in a row, about 2 seconds. */
    private const val MAX_IDLE = 400

    /** Files that couldn't be decoded, so opening the player again doesn't try again. Not kept on disk: it may be temporary. */
    private val failed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Only what an earlier [load] saved for [file], which is there almost at once. Null when there's nothing. */
    suspend fun cached(ctx: Context, file: File): FloatArray? = withContext(Dispatchers.IO) { read(saved(ctx, MediaInfo.key(file))) }

    private fun saved(ctx: Context, key: String) = File(File(ctx.cacheDir, "waveform"), key)

    private fun read(saved: File): FloatArray? = runCatching { saved.readBytes() }.getOrNull()?.takeIf { it.size == POINTS }?.let(::fromBytes)

    /** Null when the file can't be decoded. */
    suspend fun load(ctx: Context, file: File): FloatArray? = withContext(Dispatchers.IO) {
        val key = MediaInfo.key(file)
        if (key in failed) return@withContext null
        val cache = saved(ctx, key)
        read(cache)?.let { return@withContext it }
        // Skipping through songs shouldn't start a decoder for each one.
        delay(200)
        val loudness = try {
            decode(file)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (loudness == null) { failed += key; return@withContext null }
        val values = normalize(loudness.values())
        runCatching {
            cache.parentFile?.mkdirs()
            val tmp = File(cache.path + ".tmp")
            tmp.writeBytes(toBytes(values))
            tmp.renameTo(cache)
        }
        values
    }

    private suspend fun decode(file: File): Loudness? {
        val x = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            x.setDataSource(file.path)
            val track = (0 until x.trackCount).firstOrNull { mime(x.getTrackFormat(it))?.startsWith("audio/") == true } ?: return null
            val format = x.getTrackFormat(track)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            if (durationUs <= 0) return null
            x.selectTrack(track)
            codec = MediaCodec.createDecoderByType(mime(format)!!)
            codec.configure(format, null, null, 0)
            codec.start()
            val pump = Pump(x, codec)
            val out = Loudness(POINTS)
            if (durationUs <= DECODE_ALL_US) {
                pump.run(Long.MAX_VALUE) { us, sum, n -> out.add(Loudness.point(us, durationUs, POINTS), sum, n) }
            } else for (i in 0 until POINTS) {
                x.seekTo(durationUs / POINTS * i, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                if (i > 0) codec.flush()
                pump.run(SAMPLE_US) { _, sum, n -> out.add(i, sum, n) }
            }
            return out
        } finally {
            runCatching { codec?.release() }
            x.release()
        }
    }

    private fun mime(f: MediaFormat): String? = f.getString(MediaFormat.KEY_MIME)

    /** Moves data from the extractor through the decoder. */
    private class Pump(private val x: MediaExtractor, private val codec: MediaCodec) {
        private val info = MediaCodec.BufferInfo()
        private var encoding = AudioFormat.ENCODING_PCM_16BIT

        /**
         * Runs until the end of the file, or until [lengthUs] of audio came out. [sink] gets time, sum of squares and
         * count. Throws when the decoder stops answering, because half a waveform must not be kept.
         */
        suspend fun run(lengthUs: Long, sink: (Long, Double, Int) -> Unit) {
            var sentAll = false
            var startUs = -1L
            var idle = 0
            while (idle < MAX_IDLE) {
                coroutineContext.ensureActive()
                // Fill every free input buffer and empty every full output buffer, so the decoder never waits for this loop.
                while (!sentAll) {
                    val i = codec.dequeueInputBuffer(0)
                    if (i < 0) break
                    val n = x.readSampleData(codec.getInputBuffer(i)!!, 0)
                    if (n < 0) {
                        codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        sentAll = true
                    } else {
                        codec.queueInputBuffer(i, 0, n, x.sampleTime, 0)
                        x.advance()
                    }
                }
                idle++
                var wait = WAIT_US
                while (true) {
                    val o = codec.dequeueOutputBuffer(info, wait)
                    if (o == MediaCodec.INFO_TRY_AGAIN_LATER) break
                    wait = 0
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val f = codec.outputFormat
                        encoding = if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) f.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                    }
                    if (o < 0) continue
                    idle = 0
                    if (info.size > 0) {
                        val pcm = codec.getOutputBuffer(o)!!
                        pcm.position(info.offset).limit(info.offset + info.size)
                        measure(pcm) { sum, n -> sink(info.presentationTimeUs, sum, n) }
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    if (startUs < 0) startUs = info.presentationTimeUs
                    if (info.presentationTimeUs - startUs >= lengthUs) return
                }
            }
            throw IOException("The decoder stopped answering")
        }

        private var shorts = ShortArray(0)
        private var floats = FloatArray(0)

        private inline fun measure(pcm: ByteBuffer, done: (Double, Int) -> Unit) {
            var sum = 0.0
            when (encoding) {
                AudioFormat.ENCODING_PCM_16BIT -> {
                    val b = pcm.asShortBuffer(); val n = b.remaining()
                    if (shorts.size < n) shorts = ShortArray(n)
                    b.get(shorts, 0, n)
                    for (i in 0 until n) { val v = shorts[i] / 32768.0; sum += v * v }
                    done(sum, n)
                }
                AudioFormat.ENCODING_PCM_FLOAT -> {
                    val b = pcm.asFloatBuffer(); val n = b.remaining()
                    if (floats.size < n) floats = FloatArray(n)
                    b.get(floats, 0, n)
                    for (i in 0 until n) { val v = floats[i].toDouble(); sum += v * v }
                    done(sum, n)
                }
                else -> throw UnsupportedOperationException("PCM encoding $encoding")
            }
        }
    }

    /** Collects the audio's power per point. */
    class Loudness(points: Int) {
        private val sums = DoubleArray(points)
        private val counts = LongArray(points)

        fun add(point: Int, sumOfSquares: Double, n: Int) { sums[point] += sumOfSquares; counts[point] += n.toLong() }

        /** The root mean square per point. A point nothing fell into (a very short file) repeats the one before it. */
        fun values(): FloatArray {
            var last = 0f
            return FloatArray(sums.size) { i ->
                if (counts[i] > 0) last = sqrt(sums[i] / counts[i]).toFloat()
                last
            }
        }

        companion object {
            fun point(us: Long, durationUs: Long, points: Int): Int = (us.coerceAtLeast(0) * points / durationUs).coerceAtMost(points - 1L).toInt()
        }
    }

    /** Scales to the loudest point, with the difference between quiet and loud parts made easier to see. */
    fun normalize(values: FloatArray): FloatArray {
        val max = values.maxOrNull() ?: 0f
        if (max < 1e-4f) return FloatArray(values.size)
        return FloatArray(values.size) { (values[it] / max).pow(1.5f) }
    }

    /** Averages [values] down to [n] bars. */
    fun resample(values: FloatArray, n: Int): FloatArray {
        if (n >= values.size || n <= 0) return values
        return FloatArray(n) { i ->
            val from = i * values.size / n
            val to = (i + 1) * values.size / n
            var sum = 0f
            for (j in from until to) sum += values[j]
            sum / (to - from)
        }
    }

    /** The heights [part] of the way from one waveform to another. Without [from] they grow out of a flat line. */
    fun between(from: FloatArray?, to: FloatArray, part: Float): FloatArray =
        FloatArray(to.size) { i -> (from?.getOrNull(i) ?: 0f).let { it + (to[i] - it) * part } }

    fun toBytes(values: FloatArray): ByteArray = ByteArray(values.size) { (values[it].coerceIn(0f, 1f) * 255).toInt().toByte() }
    fun fromBytes(bytes: ByteArray): FloatArray = FloatArray(bytes.size) { (bytes[it].toInt() and 0xFF) / 255f }
}
