package de.hoerraum.ai

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Stream the first audio track, one decoder buffer at a time. No full-size WAV copy.
 * The callback borrows the PCM array until it returns.
 */
internal suspend fun decodeAudio(
    context: Context,
    uri: Uri,
    emit: (pcm: ShortArray, length: Int, rate: Int, durationUs: Long) -> Unit,
) {
    require(uri.scheme == "file" || uri.scheme == "content")
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(context, uri, null)
        val track = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        }
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        val duration = if (format.containsKey(MediaFormat.KEY_DURATION)) {
            format.getLong(MediaFormat.KEY_DURATION)
        } else 0L
        val mime = requireNotNull(format.getString(MediaFormat.KEY_MIME))
        val mono = MonoPcm()
        fun read(buffer: ByteBuffer, output: MediaFormat) {
            val rate = output.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val encoding = if (output.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                output.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else AudioFormat.ENCODING_PCM_16BIT
            val length = mono.convert(buffer, channels, encoding, rate)
            if (length > 0) emit(mono.samples, length, maxOf(rate, 16_000), duration)
        }

        if (mime == MediaFormat.MIMETYPE_AUDIO_RAW) {
            val raw = ByteBuffer.allocateDirect(1024 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                raw.clear()
                val count = extractor.readSampleData(raw, 0)
                if (count < 0) break
                raw.position(0).limit(count)
                read(raw, format)
                if (!extractor.advance()) break
            }
        } else {
            val decoder = MediaCodec.createDecoderByType(mime)
            try {
                decoder.configure(format, null, null, 0)
                decoder.start()
                val info = MediaCodec.BufferInfo()
                var endOfInput = false
                var lastOutput = format
                var idle = 0
                while (true) {
                    currentCoroutineContext().ensureActive()
                    if (!endOfInput) {
                        val index = decoder.dequeueInputBuffer(5_000)
                        if (index >= 0) {
                            val input = requireNotNull(decoder.getInputBuffer(index))
                            val count = extractor.readSampleData(input, 0)
                            if (count < 0) {
                                decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                endOfInput = true
                            } else {
                                decoder.queueInputBuffer(index, 0, count, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                            idle = 0
                        }
                    }
                    when (val index = decoder.dequeueOutputBuffer(info, 5_000)) {
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> lastOutput = decoder.outputFormat
                        MediaCodec.INFO_TRY_AGAIN_LATER -> check(++idle < 2_000)
                        else -> if (index >= 0) {
                            idle = 0
                            try {
                                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                                    val output = requireNotNull(decoder.getOutputBuffer(index))
                                    output.position(info.offset).limit(info.offset + info.size)
                                    read(output, lastOutput)
                                }
                            } finally {
                                decoder.releaseOutputBuffer(index, false)
                            }
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                        }
                    }
                }
            } finally {
                decoder.release()
            }
        }
    } finally {
        extractor.release()
    }
}

/** Vosk down-samples to 16 kHz internally. Only lower input rates need conversion here. */
internal class MonoPcm {
    var samples = ShortArray(4096)
        private set
    private var phase = 0

    fun convert(buffer: ByteBuffer, channels: Int, encoding: Int, rate: Int): Int {
        require(rate in 4_000..384_000 && channels in 1..32)
        buffer.order(ByteOrder.nativeOrder())
        val bytes = when (encoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_DEFAULT -> 2
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4
            else -> error("PCM")
        }
        val frames = buffer.remaining() / (bytes * channels)
        val outputRate = maxOf(rate, 16_000)
        val needed = ((frames.toLong() * outputRate + phase) / rate).toInt()
        if (needed > samples.size) samples = ShortArray(needed)
        var count = 0
        repeat(frames) {
            var sum = 0
            repeat(channels) {
                sum += when (encoding) {
                    AudioFormat.ENCODING_PCM_8BIT -> ((buffer.get().toInt() and 255) - 128) shl 8
                    AudioFormat.ENCODING_PCM_FLOAT -> (buffer.float.coerceIn(-1f, 1f) * 32767).toInt()
                    AudioFormat.ENCODING_PCM_32BIT -> buffer.int shr 16
                    AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                        buffer.get()
                        buffer.short.toInt()
                    }
                    else -> buffer.short.toInt()
                }
            }
            phase += outputRate
            while (phase >= rate) {
                phase -= rate
                samples[count++] = (sum / channels).toShort()
            }
        }
        return count
    }
}
