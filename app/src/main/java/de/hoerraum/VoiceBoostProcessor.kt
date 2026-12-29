package de.hoerraum

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Stay in the Media3 chain even while bypassed so the toggle works during playback. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class VoiceBoostProcessor(@Volatile var enabled: Boolean) : BaseAudioProcessor() {
    private var filter: VoiceBoost? = null

    override fun onConfigure(input: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (input.encoding == C.ENCODING_PCM_16BIT && input.channelCount in 1..2 && input.sampleRate >= 8000)
            input else AudioProcessor.AudioFormat.NOT_SET

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        val format = inputAudioFormat
        filter = if (format == AudioProcessor.AudioFormat.NOT_SET) null
            else VoiceBoost(format.sampleRate, format.channelCount == 2, enabled)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        // Media3 may pump the chain with its shared EMPTY_BUFFER before the first PCM frame.
        // BaseAudioProcessor initially uses that same instance as its output buffer.
        if (!inputBuffer.hasRemaining()) return
        val output = replaceOutputBuffer(inputBuffer.remaining())
        val active = filter
        if (active == null) output.put(inputBuffer)
        else active.process(inputBuffer.order(ByteOrder.nativeOrder()), output, enabled)
        output.flip()
    }

    override fun onReset() { filter = null }
}
