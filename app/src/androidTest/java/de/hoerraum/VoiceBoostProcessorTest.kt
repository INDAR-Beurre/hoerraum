package de.hoerraum

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import de.hoerraum.ai.decodeAudio
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(UnstableApi::class)
class VoiceBoostProcessorTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private fun buffer(bytes: Int) = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())

    @Test fun germanSpeechAgainstStereoNoise() = runBlocking {
        val file = File(context.cacheDir, "boost-test.mp3")
        val noise = Random(23)
        val processor = VoiceBoostProcessor(true)
        var sourceSpeech = 0.0
        var sourceSide = 0.0
        var boostedSpeech = 0.0
        var boostedSide = 0.0
        var configuredRate = 0
        try {
            instrumentation.context.assets.open("GermanSample.mp3").use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            decodeAudio(context, Uri.fromFile(file)) { pcm, count, rate, _ ->
                if (configuredRate != rate) {
                    configuredRate = rate
                    val format = AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT)
                    assertEquals(format, processor.configure(format))
                    processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
                }
                val input = buffer(count * 4)
                repeat(count) { i ->
                    val voice = pcm[i].toInt() / 2
                    val side = noise.nextInt(-2000, 2001)
                    sourceSpeech += voice.toDouble() * voice
                    sourceSide += side.toDouble() * side
                    input.putShort((voice + side).toShort()).putShort((voice - side).toShort())
                }
                input.flip()
                processor.queueInput(input)
                val output = processor.output
                assertEquals(4 * count, output.remaining())
                repeat(count) {
                    val left = output.short
                    val right = output.short
                    val voice = (left + right) * .5
                    val side = (left - right) * .5
                    boostedSpeech += voice * voice
                    boostedSide += side * side
                }
            }
            val changeDb = 10 * log10((boostedSpeech / boostedSide) / (sourceSpeech / sourceSide))
            android.util.Log.i("VoiceBoostTest", "Center to side change (dB) = $changeDb")
            assertTrue("Center to side change $changeDb", changeDb > 4)
        } finally {
            processor.reset()
            file.delete()
        }
    }

    @Test fun sharedEmptyBufferAtStartupAndAfterReset() {
        val processor = VoiceBoostProcessor(false)
        for (startEnabled in listOf(false, true, false)) {
            processor.enabled = startEnabled
            processor.configure(AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_16BIT))
            processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
            processor.queueInput(AudioProcessor.EMPTY_BUFFER)
            assertFalse(processor.output.hasRemaining())
            processor.queueInput(buffer(256))
            assertEquals(256, processor.output.remaining())
            processor.reset()
        }
    }

    @Test fun liveToggleAndSeekClearStateAndUnsupportedFormatsBypass() {
        val processor = VoiceBoostProcessor(false)
        val mono = AudioProcessor.AudioFormat(44100, 1, C.ENCODING_PCM_16BIT)
        processor.configure(mono)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val input = buffer(4096)
        repeat(2048) { input.putShort(if (it % 2 == 0) 12000 else -12000) }
        input.flip()
        processor.queueInput(input.duplicate().order(ByteOrder.nativeOrder()))
        assertEquals(input, processor.output)
        processor.enabled = true
        processor.queueInput(input.duplicate().order(ByteOrder.nativeOrder()))
        assertNotEquals(input, processor.output)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        processor.queueInput(buffer(4096))
        assertEquals(buffer(4096), processor.output)
        processor.reset()
        assertEquals(AudioProcessor.AudioFormat.NOT_SET, processor.configure(
            AudioProcessor.AudioFormat(48000, 6, C.ENCODING_PCM_16BIT)))
        assertEquals(AudioProcessor.AudioFormat.NOT_SET, processor.configure(
            AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT)))
    }
}
