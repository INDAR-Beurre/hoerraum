package de.hoerraum

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** PCM16 speech enhancement. One instance per audio stream, owned by the playback thread. */
internal class VoiceBoost(sampleRate: Int, private val stereo: Boolean, enabled: Boolean) {
    // At low sample rates keep the presence peak away from Nyquist.
    private val rumble = Biquad.highPass(sampleRate, 92.0)
    private val presence = Biquad.peak(sampleRate, min(2350.0, sampleRate * .32), gainDb = 4.0)
    private val attack = 1.0 - exp(-1.0 / (.004 * sampleRate))
    private val release = 1.0 - exp(-1.0 / (.175 * sampleRate))
    private val step = 1.0 / (.018 * sampleRate)
    private var wet = if (enabled) 1.0 else 0.0
    private var envelope = 0.0

    /** Same number of samples in and out. Interpolate live changes instead of restarting the player. */
    fun process(input: ByteBuffer, output: ByteBuffer, enabled: Boolean) {
        if (!enabled && wet == 0.0) {
            output.put(input)
            return
        }
        val bytesPerFrame = if (stereo) 4 else 2
        while (input.remaining() >= bytesPerFrame) {
            val left = input.short / 32768.0
            val right = if (stereo) input.short / 32768.0 else left
            val center = presence.filter(rumble.filter((left + right) * .5))
            // Keep stereo ambience, attenuated relative to the center. Mono has no side signal.
            val side = (left - right) * .25
            val level = abs(center)
            envelope += (level - envelope) * if (level > envelope) attack else release
            val gain = if (envelope <= .20) 1.55 else 1.55 * sqrt(.20 / envelope)
            val voice = center * gain
            wet = (wet + if (enabled) step else -step).coerceIn(0.0, 1.0)
            output.putShort(mix(left, voice + side))
            if (stereo) output.putShort(mix(right, voice - side))
            if (!enabled && wet == 0.0) {
                rumble.clear()
                presence.clear()
                envelope = 0.0
                break
            }
        }
        // Pass through the rest of a bypassed buffer, or an incomplete frame defensively.
        if (input.hasRemaining()) output.put(input)
    }

    private fun mix(original: Double, processed: Double): Short {
        // Smooth knee above 80% of full scale, even on a transient faster than the compressor.
        val magnitude = abs(processed)
        val limited = if (magnitude <= .8) processed else {
            val peak = .8 + .18 * (magnitude - .8) / (.18 + magnitude - .8)
            if (processed < 0.0) -peak else peak
        }
        return ((original + wet * (limited - original)) * 32768.0)
            .roundToInt().coerceIn(-32768, 32767).toShort()
    }
}

/** Normalized second-order IIR section, transposed direct form II. */
private class Biquad(
    private val b0: Double, private val b1: Double, private val b2: Double,
    private val a1: Double, private val a2: Double,
) {
    private var z1 = 0.0
    private var z2 = 0.0

    fun filter(input: Double): Double {
        val result = b0 * input + z1
        z1 = b1 * input - a1 * result + z2
        z2 = b2 * input - a2 * result
        return result
    }

    fun clear() { z1 = 0.0; z2 = 0.0 }

    companion object {
        fun highPass(rate: Int, frequency: Double): Biquad {
            val w = 2 * PI * frequency / rate
            val alpha = sin(w) / sqrt(2.0)
            val a0 = 1 + alpha
            val b = (1 + cos(w)) / (2 * a0)
            return Biquad(b, -2 * b, b, -2 * cos(w) / a0, (1 - alpha) / a0)
        }

        fun peak(rate: Int, frequency: Double, gainDb: Double): Biquad {
            val w = 2 * PI * frequency / rate
            val a = 10.0.pow(gainDb / 40)
            val alpha = sin(w) / (2 * .78)
            val a0 = 1 + alpha / a
            val b1 = -2 * cos(w) / a0
            return Biquad((1 + alpha * a) / a0, b1, (1 - alpha * a) / a0, b1, (1 - alpha / a) / a0)
        }
    }
}
