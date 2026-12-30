package com.englishwei.app.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

internal class ExportSpaceException : IOException()

/** Export entirely on device. Neither the source MP4 nor any caption jobs are modified. */
internal suspend fun exportMovie(
    context: Context,
    plan: FilmExportPlan,
    progress: (String, Float) -> Unit
): String = withContext(Dispatchers.IO) {
    val id = UUID.randomUUID().toString()
    val work = File(context.cacheDir, "movie-export-$id")
    if (!work.mkdir()) throw IOException()
    val name = "拾语味_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) +
        "_" + id.take(8) + ".mp4"
    try {
        val output = prepareMovie(plan, work, progress)
        currentCoroutineContext().ensureActive()
        publishMovie(context, output, name) { progress("正在保存到相册", .9f + .1f * it) }
        name
    } finally {
        // Private, unique directory for this single invocation, never the original video.
        work.deleteRecursively()
    }
}

internal suspend fun prepareMovie(
    plan: FilmExportPlan, work: File, progress: (String, Float) -> Unit
): File {
    val original = plan.source
    if (!original.isFile || original.length() == 0L) throw IOException()
    if (plan.originalOnly) return original
    val duration = plan.durationMs * 1_000L
    val total = (if (plan.mixAudio) 1f else 0f) + (if (plan.renderVideo) 3f else 0f)
    val job = currentCoroutineContext()
    var done = 0f
    val sound = if (plan.mixAudio) {
        val track = requireNotNull(plan.track)
        val music = File(work, "music.audio")
        val audio = File(work, "audio.mp4")
        progress("正在准备配乐", 0f)
        if (work.usableSpace < track.file.length() + plan.durationMs * 420L + 4_000_000L)
            throw ExportSpaceException()
        track.file.inputStream().use { input ->
            music.outputStream().use { output ->
                val bytes = ByteArray(64 * 1024)
                while (true) {
                    job.ensureActive()
                    val n = input.read(bytes)
                    if (n < 0) break
                    output.write(bytes, 0, n)
                }
            }
        }
        renderMixedAudio(original, music, plan.gain, duration, audio) {
            progress("正在混合原声和配乐", .8f * it / total)
        }
        music.delete()
        done = 1f
        audio
    } else original
    job.ensureActive()
    val picture = if (plan.renderVideo) {
        val rendered = File(work, "video.mp4")
        progress("正在写入字幕", .8f * done / total)
        renderCaptionedVideo(original, plan.captions, duration, rendered) {
            progress("正在写入字幕", .8f * (done + 3f * it) / total)
        }
        rendered
    } else original
    job.ensureActive()
    if (work.usableSpace < picture.length() + 1_000_000L) throw ExportSpaceException()
    progress("正在合成视频", .8f)
    val output = File(work, "output.mp4")
    val origin = if (plan.mixAudio) 0L else Track(original, "video/").use { it.start }
    combineTracks(picture, sound, origin, duration, output) { progress("正在合成视频", .8f + .1f * it) }
    check(output.length() > 0L)
    return output
}

private class Track(file: File, prefix: String) : Closeable {
    val reader = MediaExtractor()
    val format: MediaFormat
    val start: Long
    init {
        try {
            reader.setDataSource(file.path)
            val index = (0 until reader.trackCount).first {
                reader.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith(prefix) == true
            }
            format = reader.getTrackFormat(index)
            reader.selectTrack(index)
            start = reader.sampleTime
            check(start >= 0)
        } catch (error: Throwable) {
            reader.release()
            throw error
        }
    }

    val rotation: Int get() = if (format.containsKey(MediaFormat.KEY_ROTATION))
        format.getInteger(MediaFormat.KEY_ROTATION) else 0
    val bufferSize: Int get() = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE))
        format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0
    override fun close() = reader.release()
}

/** Pass compressed packets through untouched on the tracks that do not need rendering. */
private suspend fun combineTracks(
    picture: File, sound: File, audioOrigin: Long, duration: Long, output: File, progress: (Float) -> Unit
) {
    val job = currentCoroutineContext()
    Track(picture, "video/").use { video ->
        Track(sound, "audio/").use { audio ->
            val muxer = MediaMuxer(output.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                muxer.setOrientationHint(video.rotation)
                val v = muxer.addTrack(video.format)
                val a = muxer.addTrack(audio.format)
                muxer.start()
                var bytes = ByteBuffer.allocateDirect(maxOf(video.bufferSize, audio.bufferSize, 2 * 1024 * 1024))
                val info = MediaCodec.BufferInfo()
                val vr = video.reader
                val ar = audio.reader
                var videoWritten = false
                var audioWritten = false
                // Discard encoder priming samples preceding the first image.
                while (ar.sampleTime in 0 until audioOrigin && ar.advance()) job.ensureActive()
                while (true) {
                    job.ensureActive()
                    val vt = if (vr.sampleTime < 0) Long.MAX_VALUE else vr.sampleTime - video.start
                    val at = if (ar.sampleTime < 0) Long.MAX_VALUE else audioTimestampUs(ar.sampleTime, audioOrigin)
                    if (vt == Long.MAX_VALUE && at >= duration) break
                    val isVideo = vt <= at || at >= duration
                    val reader = if (isVideo) vr else ar
                    val time = if (isVideo) vt else at
                    if (Build.VERSION.SDK_INT >= 28 && reader.sampleSize > bytes.capacity()) {
                        require(reader.sampleSize <= 32L * 1024 * 1024)
                        bytes = ByteBuffer.allocateDirect(reader.sampleSize.toInt())
                    }
                    bytes.clear()
                    val size = reader.readSampleData(bytes, 0)
                    check(size > 0)
                    val key = reader.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                    info.set(0, size, time.coerceAtLeast(0L), if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    muxer.writeSampleData(if (isVideo) v else a, bytes, info)
                    if (isVideo) videoWritten = true else audioWritten = true
                    reader.advance()
                    if (isVideo) progress((time.toFloat() / duration).coerceIn(0f, 1f))
                }
                check(videoWritten && audioWritten)
                muxer.stop()
            } finally { muxer.release() }
        }
    }
}
