package de.hoerraum

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.*
import org.junit.Test

class VoiceBoostTest {
    private fun render(filter: VoiceBoost, data: ShortArray, enabled: Boolean = true): ShortArray {
        val input = ByteBuffer.allocate(data.size * 2).order(ByteOrder.nativeOrder())
        input.asShortBuffer().put(data)
        val output = ByteBuffer.allocate(input.remaining()).order(ByteOrder.nativeOrder())
        filter.process(input, output, enabled)
        assertFalse(input.hasRemaining())
        assertEquals(data.size * 2, output.position())
        output.flip()
        return ShortArray(data.size).also { output.asShortBuffer().get(it) }
    }

    private fun signal(hz: Double, rate: Int, amplitude: Double = 2000.0) =
        ShortArray(rate / 2) { (amplitude * sin(2 * PI * hz * it / rate)).toInt().toShort() }

    private fun rms(pcm: ShortArray): Double {
        val steady = pcm.drop(pcm.size / 2)
        return sqrt(steady.sumOf { it.toDouble() * it } / steady.size)
    }

    @Test fun bypassIsBitExactIncludingExtremes() {
        val pcm = ShortArray(65536) { it.toShort() }
        assertArrayEquals(pcm, render(VoiceBoost(48000, true, false), pcm, false))
    }

    @Test fun speechRangeStandsOutFromRumbleAtCommonSampleRates() {
        for (rate in listOf(8000, 16000, 44100, 48000, 96000)) {
            fun gain(f: Double): Double {
                val pcm = signal(f, rate)
                return rms(render(VoiceBoost(rate, false, true), pcm)) / rms(pcm)
            }
            assertTrue(gain(2350.0) > 1.9)
            assertTrue(gain(2350.0) > gain(450.0) * 1.35)
            assertTrue(gain(35.0) < .35)
        }
    }

    @Test fun stereoSideIsReducedWithoutRemovingItOrReversingDirection() {
        val side = signal(450.0, 48000)
        val input = ShortArray(side.size * 2) {
            if (it % 2 == 0) side[it / 2] else (-side[it / 2]).toShort()
        }
        val output = render(VoiceBoost(48000, true, true), input)
        assertEquals(.5, rms(output) / rms(input), .001)
        for (index in output.indices) assertTrue(abs(output[index] * 2 - input[index]) <= 1)
    }

    @Test fun limitsLoudPeaksAndDoesNotInventAudioInSilence() {
        val boost = VoiceBoost(44100, false, true)
        val silent = ShortArray(3000)
        assertArrayEquals(silent, render(boost, silent))
        val loud = signal(2350.0, 44100, 32767.0)
        val processed = render(boost, loud)
        assertTrue(processed.maxOf { abs(it.toInt()) } < 32114)
        assertTrue(rms(processed) > 8000)
    }

    @Test fun toggleRampsAndReturnsToOriginalSamples() {
        val pcm = ShortArray(4096) { if (it % 2 == 0) 8000 else -8000 }
        val filter = VoiceBoost(48000, true, false)
        val on = render(filter, pcm)
        assertTrue(on.first() in 7990..8000)
        assertEquals(4000, on[2000].toInt())
        val off = render(filter, pcm, false)
        assertTrue(off.first() in 4000..4010)
        assertArrayEquals(pcm.copyOfRange(2000, pcm.size), off.copyOfRange(2000, off.size))
        assertArrayEquals(pcm, render(filter, pcm, false))
    }

    @Test fun chunkingDoesNotResetTheEnvelope() {
        val pcm = signal(600.0, 44100, 23000.0)
        val single = render(VoiceBoost(44100, false, true), pcm)
        val split = VoiceBoost(44100, false, true)
        val blocks = render(split, pcm.copyOfRange(0, 2957)) + render(split, pcm.copyOfRange(2957, pcm.size))
        assertArrayEquals(single, blocks)
    }
}
