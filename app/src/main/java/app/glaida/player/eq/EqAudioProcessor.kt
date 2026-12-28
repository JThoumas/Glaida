package app.glaida.player.eq

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import java.nio.ByteBuffer

/**
 * Puts the equalizer into Media3's playback. It takes part even when it's off, because Media3 only asks at the start
 * of a song or after seeking which processors to use, and the switch has to work during a song.
 */
@OptIn(UnstableApi::class) // Audio processors aren't marked stable yet.
class EqAudioProcessor : BaseAudioProcessor() {
    /** Null turns the equalizer off. Set from the main thread, read on the playback thread. */
    @Volatile var profile: EqProfile? = null

    private var engine: EqEngine? = null
    private var engineFormat = AudioFormat.NOT_SET

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: StreamMetadata) {
        if (inputAudioFormat != engineFormat) {
            engineFormat = inputAudioFormat
            engine = if (isActive) EqEngine(inputAudioFormat.sampleRate, inputAudioFormat.channelCount) else null
        }
        engine?.set(profile)
        engine?.reset()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val engine = engine ?: return
        if (!inputBuffer.hasRemaining()) return
        engine.set(profile)
        val output = replaceOutputBuffer(inputBuffer.remaining())
        engine.process(inputBuffer, output)
        output.flip()
    }

    override fun onReset() {
        engine = null
        engineFormat = AudioFormat.NOT_SET
    }
}

/** Media3's defaults plus the equalizer. Always 16-bit: with float output Media3 leaves out processors for some files. */
@OptIn(UnstableApi::class)
class EqRenderersFactory(context: Context, private val equalizer: AudioProcessor) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
        DefaultAudioSink.Builder(context)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
            .setAudioProcessors(arrayOf(equalizer))
            // Half of Media3's default. What's in the buffer already went through the equalizer, so a change is heard after it.
            .setAudioTrackBufferSizeProvider(
                DefaultAudioTrackBufferSizeProvider.Builder()
                    .setMinPcmBufferDurationUs(BUFFER_US).setTargetPcmBufferDurationUs(BUFFER_US).setMaxPcmBufferDurationUs(BUFFER_US).build(),
            )
            .build()

    private companion object { const val BUFFER_US = 250_000 }
}
