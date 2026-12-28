package com.englishwei.app.media

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteOrder

data class SoundTrack(val bytes: ByteArray, val offsetMs: Long)

// Select the microphone track only. Frames are decoded locally to 16 kHz mono PCM.
suspend fun extractSound(file: File): SoundTrack {
    val input = MediaExtractor()
    try {
        input.setDataSource(file.path)
        fun track(prefix: String) = (0 until input.trackCount).first {
            input.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith(prefix) == true
        }
        val video = track("video/")
        input.selectTrack(video)
        val base = input.sampleTime
        input.unselectTrack(video)
        val audio = track("audio/")
        val format = input.getTrackFormat(audio)
        input.selectTrack(audio)
        input.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        val offset = (input.sampleTime - base) / 1000
        val decoder = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
        val output = ByteArrayOutputStream()
        try {
            decoder.configure(format, null, null, 0)
            decoder.start()
            var inputDone = false
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var phase = 0
            val info = MediaCodec.BufferInfo()
            var stalls = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                check(stalls++ < 500)
                if (!inputDone) {
                    val index = decoder.dequeueInputBuffer(10000)
                    if (index >= 0) {
                        val buffer = requireNotNull(decoder.getInputBuffer(index))
                        val n = input.readSampleData(buffer, 0)
                        if (n < 0) {
                            decoder.queueInputBuffer(index, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(index, 0, n, input.sampleTime, 0)
                            input.advance()
                        }
                    }
                }
                val index = decoder.dequeueOutputBuffer(info, 10000)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = decoder.outputFormat
                    rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    require(rate > 0 && channels in 1..8)
                    require(!f.containsKey(MediaFormat.KEY_PCM_ENCODING) ||
                        f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT)
                } else if (index >= 0) {
                    stalls = 0
                    val samples = requireNotNull(decoder.getOutputBuffer(index)).order(ByteOrder.LITTLE_ENDIAN)
                    samples.position(info.offset)
                    samples.limit(info.offset + info.size)
                    while (samples.remaining() >= 2 * channels) {
                        var sum = 0
                        repeat(channels) { sum += samples.short.toInt() }
                        phase += RATE
                        val value = sum / channels
                        while (phase >= rate) {
                            output.write(value and 255)
                            output.write((value shr 8) and 255)
                            phase -= rate
                        }
                    }
                    decoder.releaseOutputBuffer(index, false)
                    check(output.size() <= RATE * 2 * 125)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        } finally {
            decoder.release()
        }
        require(output.size() > 0)
        return SoundTrack(wav(output.toByteArray()), offset)
    } finally { input.release() }
}
