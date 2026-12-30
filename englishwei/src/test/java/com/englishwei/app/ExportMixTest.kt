package com.englishwei.app

import com.englishwei.app.domain.ExportMix
import com.englishwei.app.domain.ExportPcm
import com.englishwei.app.domain.MIX_RATE
import com.englishwei.app.domain.SampleType
import com.englishwei.app.domain.framesForUs
import com.englishwei.app.domain.framesToUs
import com.englishwei.app.domain.mixedSample
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ExportMixTest {
    private fun pcm(vararg values: Int): ByteBuffer {
        val data = ByteBuffer.allocate(values.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (v in values) data.putShort(v.toShort())
        data.rewind()
        return data
    }

    private fun samples(bytes: ByteArray): List<Int> {
        val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return List(bytes.size / 2) { data.short.toInt() }
    }

    @Test fun stereoMixLoopsOnlyMusicAndPadsMissingVoice() {
        val a = File.createTempFile("voice", ".pcm")
        val b = File.createTempFile("music", ".pcm")
        try {
            a.writeBytes(pcm(20, 10, -20, -10, 80, 60).array())
            b.writeBytes(pcm(100, -200, 200, -100).array())
            RandomAccessFile(a, "r").use { voice ->
                RandomAccessFile(b, "r").use { music ->
                    val mix = ExportMix(voice, music, .5f)
                    val out = ByteBuffer.allocate(12)
                    assertEquals(3, mix.fill(out, 5))
                    assertEquals(listOf(70, -90, 80, -60, 130, -40), samples(out.array()))
                    out.clear()
                    assertEquals(2, mix.fill(out, 2))
                    assertEquals(listOf(100, -50, 50, -100), samples(out.array().copyOf(8)))
                }
            }
        } finally { a.delete(); b.delete() }
    }

    @Test fun limiterKeepsSpeechWhenMutedAndDoesNotWrapPeaks() {
        assertEquals(32767, mixedSample(32767, 32767, 0f).toInt())
        assertEquals(-32768, mixedSample(-32768, 1234, 0f).toInt())
        assertTrue(mixedSample(32767, 32767, 1f).toInt() in 28_000..32_767)
        assertTrue(mixedSample(-32768, -32768, 1f).toInt() in -32_768..-28_000)
        assertEquals(0, mixedSample(12000, -12000, 1f).toInt())
    }

    @Test fun microphoneOffsetPadsAndTrimsAgainstFirstVideoFrame() {
        val delayed = ByteArrayOutputStream()
        val late = ExportPcm(delayed, 4, 1_000_000L)
        late.append(pcm(6, 8, 9), 1_000_042L, MIX_RATE, 1, SampleType.S16)
        late.finish()
        assertEquals(listOf(0, 0, 0, 0, 6, 6, 8, 8), samples(delayed.toByteArray()))
        val early = ByteArrayOutputStream()
        val lead = ExportPcm(early, 4, 1_000_000L)
        lead.append(pcm(6, 8, 9), 999_958L, MIX_RATE, 1, SampleType.S16)
        lead.finish()
        assertEquals(listOf(9, 9), samples(early.toByteArray()))
    }

    @Test fun resamplingContinuesBetweenBuffersAndIgnoresMusicStartTimestamp() {
        val out = ByteArrayOutputStream()
        val sink = ExportPcm(out, 100, null)
        sink.append(pcm(0), 900_000L, 16000, 1, SampleType.S16)
        sink.append(pcm(300), 900_063L, 16000, 1, SampleType.S16)
        sink.finish()
        assertEquals(listOf(0, 0, 100, 100, 200, 200, 300, 300, 300, 300, 300, 300),
            samples(out.toByteArray()))
    }

    @Test fun fractionalResamplingAndClockDoNotAccumulateDrift() {
        val out = ByteArrayOutputStream()
        val sink = ExportPcm(out, 60_000, 0L)
        val data = ByteBuffer.allocate(441 * 4)
        repeat(100) {
            data.rewind()
            sink.append(data, it * 10_000L, 44100, 2, SampleType.S16)
        }
        sink.finish()
        assertEquals(48_000L, sink.frames)
        assertEquals(120_000_000L, framesToUs(48_000L * 120L))
        for (frame in listOf(0L, 1L, 1024L, 5_759_999L)) {
            assertEquals(frame, framesForUs(framesToUs(frame)))
        }
    }

    @Test fun gapInRecordedSpeechDoesNotShiftFollowingWords() {
        val out = ByteArrayOutputStream()
        val sink = ExportPcm(out, 1000, 100L)
        sink.append(pcm(8), 100L, MIX_RATE, 1, SampleType.S16)
        sink.append(pcm(9), 10_100L, MIX_RATE, 1, SampleType.S16)
        sink.finish()
        val result = samples(out.toByteArray())
        assertEquals(481L, sink.frames)
        assertEquals(8, result.first())
        assertTrue(result.subList(2, 960).all { it == 0 })
        assertEquals(9, result.last())
    }
}
