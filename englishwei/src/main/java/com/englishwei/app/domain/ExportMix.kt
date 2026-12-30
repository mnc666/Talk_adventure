package com.englishwei.app.domain

import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val MIX_RATE = 48_000
internal const val MIX_FRAME_BYTES = 4 // signed 16-bit stereo
internal fun framesToUs(frames: Long): Long = frames * 1_000_000L / MIX_RATE
internal fun framesForUs(us: Long): Long = (us * MIX_RATE + if (us < 0) -500_000 else 500_000) / 1_000_000

internal enum class SampleType(val bytes: Int) {
    U8(1), S16(2), S24(3), S32(4), FLOAT(4);

    fun read(pcm: ByteBuffer): Int = when (this) {
        U8 -> ((pcm.get().toInt() and 255) - 128) shl 8
        S16 -> pcm.short.toInt()
        S24 -> { pcm.get(); pcm.short.toInt() }
        S32 -> pcm.int shr 16
        FLOAT -> (pcm.float.coerceIn(-1f, 1f) * 32767f).roundToInt()
    }
}

/**
 * Convert decoder buffers to a bounded 48 kHz stereo stream. Keep interpolation phase between
 * buffers, even at non-integral rates. Only the microphone track uses the video clock.
 */
internal class ExportPcm(
    private val out: OutputStream,
    private val limit: Long,
    private val videoStartUs: Long?
) {
    private val buffer = ByteBuffer.allocate(16384).order(ByteOrder.LITTLE_ENDIAN)
    private var previousL = 0
    private var previousR = 0
    private var phase = 0
    private var rate = 0
    private var next = 0L
    var frames = 0L
        private set
    val full get() = frames >= limit

    fun append(pcm: ByteBuffer, timeUs: Long, sampleRate: Int, channels: Int, type: SampleType) {
        require(sampleRate in 1..384000 && channels in 1..32)
        val stride = type.bytes * channels
        require(pcm.remaining() % stride == 0)
        pcm.order(ByteOrder.LITTLE_ENDIAN)
        if (videoStartUs != null) {
            val target = framesForUs(timeUs - videoStartUs)
            // Ignore sub-millisecond decoder jitter, but preserve real gaps and trim overlaps.
            if (rate == 0 || abs(target - next) > MIX_RATE / 500) {
                next = target
                phase = 0
                while (frames < next && !full) emit(0, 0)
            }
        }
        rate = sampleRate
        while (pcm.hasRemaining() && !full) {
            val l = type.read(pcm)
            val r = if (channels == 1) l else type.read(pcm)
            if (channels > 2) pcm.position(pcm.position() + (channels - 2) * type.bytes)
            while (phase <= 0 && !full) {
                if (next++ >= frames) {
                    val f = phase.toFloat() / MIX_RATE
                    emit((l + (l - previousL) * f).roundToInt(), (r + (r - previousR) * f).roundToInt())
                }
                phase += rate
            }
            phase -= MIX_RATE
            previousL = l
            previousR = r
        }
    }

    fun finish() {
        while (phase < 0 && !full) {
            if (next++ >= frames) emit(previousL, previousR)
            phase += rate
        }
        flush()
    }

    private fun emit(l: Int, r: Int) {
        if (!buffer.hasRemaining()) flush()
        buffer.putShort(l.toShort()).putShort(r.toShort())
        frames++
    }

    private fun flush() {
        out.write(buffer.array(), 0, buffer.position())
        buffer.clear()
    }
}

// Preserve normal speech levels. Roll off peaks softly before converting back to 16-bit PCM.
internal fun mixedSample(voice: Int, music: Int, gain: Float): Short {
    val sum = voice + music * gain
    val excess = abs(sum) - 28_000f
    if (excess <= 0 || gain == 0f) return sum.roundToInt().toShort()
    val limited = 28_000f + 4767f * excess / (4767f + excess)
    return (if (sum < 0) -limited else limited).roundToInt().toShort()
}

/** Read exactly the requested number of frames. Pad a short voice track and loop only music. */
internal class ExportMix(
    private val voice: RandomAccessFile,
    private val music: RandomAccessFile,
    private val gain: Float
) {
    private val source = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN)
    private val bed = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN)

    init {
        require(gain in 0f..1f && music.length() >= MIX_FRAME_BYTES)
    }

    fun fill(input: ByteBuffer, remainingFrames: Long): Int {
        val bytes = minOf(input.remaining(), source.capacity(), (remainingFrames * MIX_FRAME_BYTES).coerceAtMost(4096).toInt())
        val count = bytes / MIX_FRAME_BYTES * MIX_FRAME_BYTES
        require(count > 0)
        val available = minOf(count.toLong(), voice.length() - voice.filePointer).toInt()
        voice.readFully(source.array(), 0, available)
        source.array().fill(0, available, count)
        var filled = 0
        while (filled < count) {
            val n = music.read(bed.array(), filled, count - filled)
            if (n < 0) music.seek(0L) else filled += n
        }
        source.rewind()
        bed.rewind()
        input.order(ByteOrder.LITTLE_ENDIAN)
        repeat(count / 2) { input.putShort(mixedSample(source.short.toInt(), bed.short.toInt(), gain)) }
        return count / MIX_FRAME_BYTES
    }
}
