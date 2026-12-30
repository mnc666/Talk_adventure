package com.englishwei.app.media

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import com.englishwei.app.domain.ExportMix
import com.englishwei.app.domain.ExportPcm
import com.englishwei.app.domain.MIX_FRAME_BYTES
import com.englishwei.app.domain.MIX_RATE
import com.englishwei.app.domain.SampleType
import com.englishwei.app.domain.framesForUs
import com.englishwei.app.domain.framesToUs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * Produce a private audio-only MP4. The caller owns the returned file and muxes it with video.
 * Use bounded disk-backed scratch tracks so long recordings do not fill the Java heap.
 */
internal suspend fun renderMixedAudio(
    video: File, music: File, gain: Float, durationUs: Long, destination: File,
    progress: (Float) -> Unit
) = withContext(Dispatchers.IO) {
    require(video.isFile && music.isFile && gain in 0f..1f)
    require(destination.canonicalFile != video.canonicalFile && destination.canonicalFile != music.canonicalFile)
    require(durationUs in 1L..130_000_000L)
    val frames = framesForUs(durationUs).coerceAtLeast(1L)
    val dir = requireNotNull(destination.parentFile)
    val voice = File.createTempFile("voice-", ".pcm", dir)
    var complete = false
    try {
        val bed = File.createTempFile("music-", ".pcm", dir)
        try {
            decodeToPcm(video, voice, frames, true) { progress(it * .35f) }
            decodeToPcm(music, bed, frames, false) { progress(.35f + it * .30f) }
            RandomAccessFile(voice, "r").use { speech ->
                RandomAccessFile(bed, "r").use { song ->
                    encodeMix(ExportMix(speech, song, gain), frames, destination) {
                        progress(.65f + it * .35f)
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            progress(1f)
            complete = true
        } finally { bed.delete() }
    } finally {
        voice.delete()
        if (!complete) destination.delete()
    }
}

@SuppressLint("InlinedApi")
private fun MediaFormat.sampleType(): SampleType {
    if (!containsKey(MediaFormat.KEY_PCM_ENCODING)) return SampleType.S16
    return when (getInteger(MediaFormat.KEY_PCM_ENCODING)) {
        AudioFormat.ENCODING_PCM_8BIT -> SampleType.U8
        AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_DEFAULT -> SampleType.S16
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> SampleType.S24
        AudioFormat.ENCODING_PCM_32BIT -> SampleType.S32
        AudioFormat.ENCODING_PCM_FLOAT -> SampleType.FLOAT
        else -> error("Unsupported PCM encoding")
    }
}

private suspend fun decodeToPcm(
    source: File, destination: File, frames: Long, alignVideo: Boolean, progress: (Float) -> Unit
) {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(source.path)
        fun track(prefix: String) = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith(prefix) == true
        }
        val origin = if (alignVideo) {
            val videoTrack = track("video/")
            extractor.selectTrack(videoTrack)
            val start = extractor.sampleTime
            extractor.unselectTrack(videoTrack)
            start
        } else null
        val index = track("audio/")
        val format = extractor.getTrackFormat(index)
        val mime = requireNotNull(format.getString(MediaFormat.KEY_MIME))
        extractor.selectTrack(index)
        extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        destination.outputStream().use { file ->
            val sink = ExportPcm(file, frames, origin)
            var lastTick = -1
            fun consume(bytes: ByteBuffer, pts: Long, pcm: MediaFormat) {
                sink.append(bytes, pts, pcm.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                    pcm.getInteger(MediaFormat.KEY_CHANNEL_COUNT), pcm.sampleType())
                val tick = (sink.frames * 100 / frames).toInt()
                if (tick != lastTick) {
                    progress(tick / 100f)
                    lastTick = tick
                }
            }
            if (mime == MediaFormat.MIMETYPE_AUDIO_RAW) {
                // WAV may have no registered raw decoder on some Android devices.
                val raw = ByteBuffer.allocateDirect(1024 * 1024)
                while (!sink.full) {
                    currentCoroutineContext().ensureActive()
                    raw.clear()
                    val size = extractor.readSampleData(raw, 0)
                    if (size < 0) break
                    raw.position(0)
                    raw.limit(size)
                    consume(raw, extractor.sampleTime, format)
                    if (!extractor.advance()) break
                }
            } else {
                val codec = MediaCodec.createDecoderByType(mime)
                try {
                    codec.configure(format, null, null, 0)
                    codec.start()
                    pump(codec, { input, buffer ->
                        val n = extractor.readSampleData(buffer, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(input, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            false
                        } else {
                            codec.queueInputBuffer(input, 0, n, extractor.sampleTime, 0)
                            extractor.advance()
                            true
                        }
                    }, onSample = { bytes, info ->
                        consume(bytes, info.presentationTimeUs, codec.outputFormat)
                        !sink.full
                    })
                } finally { codec.release() }
            }
            sink.finish()
            check(sink.frames > 0) { "Empty audio track" }
        }
    } finally { extractor.release() }
}

private suspend fun encodeMix(mix: ExportMix, frames: Long, output: File, progress: (Float) -> Unit) {
    val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, MIX_RATE, 2).apply {
        setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
    }
    val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    try {
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val mux = MediaMuxer(output.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            var track = -1
            var position = 0L
            var lastTick = -1
            var packets = 0L
            pump(codec, { input, buffer ->
                val time = framesToUs(position)
                if (position == frames) {
                    codec.queueInputBuffer(input, 0, 0, time, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    false
                } else {
                    val n = mix.fill(buffer, frames - position)
                    codec.queueInputBuffer(input, 0, n * MIX_FRAME_BYTES, time, 0)
                    position += n
                    val tick = (position * 100 / frames).toInt()
                    if (tick != lastTick) {
                        progress(tick / 100f)
                        lastTick = tick
                    }
                    true
                }
            }, onFormat = {
                check(track == -1)
                track = mux.addTrack(it)
                mux.start()
            }, onSample = { bytes, info ->
                check(track >= 0)
                // AAC-LC delivers 1024 samples per access unit. Ignore codec priming and trailing padding.
                if (info.presentationTimeUs >= 0 && packets * 1024L < frames) {
                    info.presentationTimeUs = framesToUs(packets++ * 1024L)
                    mux.writeSampleData(track, bytes, info)
                }
                true
            })
            check(packets > 0)
            mux.stop()
        } finally { mux.release() }
    } finally { codec.release() }
}

/** Feed one input and drain one output per iteration. No unbounded wait for a vendor codec. */
private suspend fun pump(
    codec: MediaCodec, feed: (Int, ByteBuffer) -> Boolean, onFormat: (MediaFormat) -> Unit = {},
    onSample: (ByteBuffer, MediaCodec.BufferInfo) -> Boolean
) {
    val info = MediaCodec.BufferInfo()
    val job = currentCoroutineContext()
    var more = true
    var stalls = 0
    while (true) {
        job.ensureActive()
        check(stalls++ < 1000) { "Audio codec timed out" }
        var fed = false
        if (more) {
            val input = codec.dequeueInputBuffer(0)
            if (input >= 0) {
                val buffer = requireNotNull(codec.getInputBuffer(input))
                buffer.clear()
                more = feed(input, buffer)
                fed = true
                stalls = 0
            }
        }
        val output = codec.dequeueOutputBuffer(info, if (fed) 0L else 10_000L)
        if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            onFormat(codec.outputFormat)
        } else if (output >= 0) {
            stalls = 0
            try {
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    val bytes = requireNotNull(codec.getOutputBuffer(output))
                    bytes.position(info.offset)
                    bytes.limit(info.offset + info.size)
                    if (!onSample(bytes, info)) return
                }
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            } finally { codec.releaseOutputBuffer(output, false) }
        }
    }
}
