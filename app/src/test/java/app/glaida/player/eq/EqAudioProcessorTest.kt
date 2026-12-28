package app.glaida.player.eq

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class EqAudioProcessorTest {
    private val quiet = EqProfile(preamp = -20.0)

    private fun EqAudioProcessor.start(rate: Int = 48_000, channels: Int = 2) {
        val format = AudioFormat(rate, channels, C.ENCODING_PCM_16BIT)
        assertEquals(format, configure(format))
        flush(StreamMetadata.DEFAULT)
    }

    /** Plays a tenth of a second of the same loud sample, and returns the last one that comes out. */
    private fun EqAudioProcessor.play(): Int {
        val input = ByteBuffer.allocateDirect(4 * 4_800).order(ByteOrder.nativeOrder())
        while (input.hasRemaining()) input.putShort(10_000)
        input.flip()
        queueInput(input)
        val output = getOutput()
        assertEquals(4 * 4_800, output.remaining())
        return output.getShort(output.limit() - 2).toInt()
    }

    @Test fun `takes part while it's off, so that it can be switched on during a song`() {
        val eq = EqAudioProcessor()
        eq.start()
        assertTrue(eq.isActive)
        assertEquals(10_000, eq.play())
        eq.profile = quiet
        assertEquals(1_000, eq.play())
        eq.profile = null
        assertEquals(10_000, eq.play())
    }

    @Test fun `stays on for the next song, also in another format, and after a reset`() {
        val eq = EqAudioProcessor().apply { profile = quiet }
        eq.start()
        assertEquals(1_000, eq.play())
        eq.start(rate = 44_100, channels = 1)
        assertEquals(1_000, eq.play())
        eq.reset()
        eq.start()
        assertEquals(1_000, eq.play())
    }

    @Test fun `only takes 16-bit sound`() {
        assertThrows(UnhandledAudioFormatException::class.java) {
            EqAudioProcessor().configure(AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        }
    }
}
