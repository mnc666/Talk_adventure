package com.englishwei.app.media

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.CoroutineContext

/** Render the user's selected captions onto an upright, silent video track. */
internal suspend fun renderCaptionedVideo(
    video: File,
    captions: List<ExportCaption>,
    durationUs: Long,
    destination: File,
    progress: (Float) -> Unit
) = withContext(Dispatchers.IO) {
    require(durationUs > 0 && video.isFile && video.canonicalFile != destination.canonicalFile)
    val extractor = MediaExtractor()
    var complete = false
    try {
        extractor.setDataSource(video.path)
        val index = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
        }
        extractor.selectTrack(index)
        val input = extractor.getTrackFormat(index)
        val mime = requireNotNull(input.getString(MediaFormat.KEY_MIME))
        val rotation = rotationOf(input, video)
        val w = input.getInteger(MediaFormat.KEY_WIDTH)
        val h = input.getInteger(MediaFormat.KEY_HEIGHT)
        val width = if (rotation % 180 == 0) w else h
        val height = if (rotation % 180 == 0) h else w
        val fps = runCatching { input.getInteger(MediaFormat.KEY_FRAME_RATE) }.getOrDefault(30)
        // Rotate once in the texture coordinates. Both the pixels and the text are upright.
        input.setInteger(MediaFormat.KEY_ROTATION, 0)
        val output = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, (width * height * 6).coerceIn(1_200_000, 18_000_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, if (fps in 1..120) fps else 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            if (Build.VERSION.SDK_INT >= 29) setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
        }

        val job = currentCoroutineContext()
        // The EGL context must stay on this thread throughout the non-suspending codec loop.
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        try {
            encoder.configure(output, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = encoder.createInputSurface()
            try {
                encoder.start()
                ExportGl(width, height, rotation).use { gl ->
                    val decoderSurface = gl.open(inputSurface)
                    val decoder = MediaCodec.createDecoderByType(mime)
                    try {
                        decoder.configure(input, decoderSurface, null, 0)
                        decoder.start()
                        val muxer = MediaMuxer(destination.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                        try {
                            transcode(job, extractor, decoder, gl, encoder, muxer, captions, durationUs, progress)
                            muxer.stop()
                        } finally { muxer.release() }
                    } finally { decoder.release() }
                }
            } finally { inputSurface.release() }
        } finally { encoder.release() }
        job.ensureActive()
        check(destination.length() > 0)
        progress(1f)
        complete = true
    } finally {
        extractor.release()
        if (!complete) destination.delete()
    }
}

private fun rotationOf(format: MediaFormat, video: File): Int {
    val angle = if (format.containsKey(MediaFormat.KEY_ROTATION)) {
        format.getInteger(MediaFormat.KEY_ROTATION)
    } else {
        val metadata = MediaMetadataRetriever()
        try {
            metadata.setDataSource(video.path)
            metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        } finally { metadata.release() }
    }
    return ((angle % 360) + 360) % 360
}

private fun transcode(
    job: CoroutineContext,
    input: MediaExtractor,
    decoder: MediaCodec,
    gl: ExportGl,
    encoder: MediaCodec,
    muxer: MediaMuxer,
    captions: List<ExportCaption>,
    durationUs: Long,
    progress: (Float) -> Unit
) {
    val frame = MediaCodec.BufferInfo()
    val encoded = MediaCodec.BufferInfo()
    var inputDone = false
    var decoderDone = false
    var track = -1
    var written = 0
    var firstUs: Long? = null
    var lastUs = -1L
    var cueIndex = 0
    var lastActivity = SystemClock.elapsedRealtime()

    while (true) {
        job.ensureActive()
        check(SystemClock.elapsedRealtime() - lastActivity < 20_000) { "Video codec timed out" }
        // Empty the encoder before pushing another surface buffer to avoid backpressure.
        val out = encoder.dequeueOutputBuffer(encoded, if (decoderDone) 10_000L else 0L)
        if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            check(track == -1)
            track = muxer.addTrack(encoder.outputFormat)
            muxer.start()
            continue
        }
        if (out >= 0) {
            try {
                if (encoded.size > 0 && encoded.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    check(track >= 0)
                    muxer.writeSampleData(track, requireNotNull(encoder.getOutputBuffer(out)), encoded)
                    written++
                }
            } finally { encoder.releaseOutputBuffer(out, false) }
            if (encoded.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                check(written > 0)
                return
            }
            lastActivity = SystemClock.elapsedRealtime()
            continue
        }
        if (decoderDone) continue

        if (!inputDone) {
            val slot = decoder.dequeueInputBuffer(0L)
            if (slot >= 0) {
                val buffer = requireNotNull(decoder.getInputBuffer(slot))
                val count = input.readSampleData(buffer, 0)
                if (count < 0) {
                    inputDone = true
                    decoder.queueInputBuffer(slot, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                } else {
                    decoder.queueInputBuffer(slot, 0, count, input.sampleTime, 0)
                    input.advance()
                }
                lastActivity = SystemClock.elapsedRealtime()
            }
        }
        val slot = decoder.dequeueOutputBuffer(frame, 5_000L)
        if (slot < 0) continue
        val data = frame.size > 0 && frame.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0
        if (data && firstUs == null) firstUs = frame.presentationTimeUs
        val us = frame.presentationTimeUs - (firstUs ?: 0L)
        val render = data && us > lastUs
        decoder.releaseOutputBuffer(slot, render)
        if (render) {
            lastUs = us
            val ms = us / 1000
            while (cueIndex < captions.size && captions[cueIndex].endMs <= ms) cueIndex++
            val cue = captions.getOrNull(cueIndex)?.takeIf { ms >= it.startMs }
            gl.render(job, us, cue)
            progress((us.toFloat() / durationUs).coerceIn(0f, .99f))
        }
        if (frame.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
            check(lastUs >= 0)
            encoder.signalEndOfInputStream()
            decoderDone = true
        }
        lastActivity = SystemClock.elapsedRealtime()
    }
}
