package com.englishwei.app.media

import android.content.ContentResolver
import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import android.system.Os
import com.englishwei.app.learningFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID

data class MusicTrack(val file: File, val name: String, val durationMs: Long)
data class VideoSettings(val english: Boolean, val chinese: Boolean, val gain: Float, val positionMs: Long)

/** Local soundtracks are deliberately separate from the MP4 used for captioning. */
class VideoMusic(context: Context, mediaId: String) {
    private val resolver = context.applicationContext.contentResolver
    private val files = MusicFiles(context.learningFiles, mediaId)

    suspend fun load(): MusicTrack? = withContext(Dispatchers.IO) {
        lock.withLock { files.load() }
    }

    suspend fun loadSettings(): VideoSettings? = withContext(Dispatchers.IO) {
        lock.withLock { files.loadSettings() }
    }

    suspend fun saveSettings(settings: VideoSettings) = withContext(Dispatchers.IO) {
        lock.withLock { files.saveSettings(settings) }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        lock.withLock { files.clear() }
    }

    suspend fun replace(uri: Uri): MusicTrack = withContext(Dispatchers.IO) {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT) { "请从文件选择器选择音频。" }
        val name = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull().orEmpty().filterNot(Char::isISOControl).trim().take(100).ifBlank { "背景音乐" }
        lock.withLock {
            files.replace(name, { resolver.openInputStream(uri) ?: throw IOException() }, ::inspect)
        }
    }

    // Prepare a local file descriptor only. Never play the import or interpret its name as a URL.
    private fun inspect(file: File): Long {
        val probe = MediaPlayer()
        try {
            file.inputStream().use { probe.setDataSource(it.fd) }
            probe.prepare()
            val tracks = probe.trackInfo
            if (tracks.none { it.trackType == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO } ||
                tracks.any { it.trackType == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_VIDEO }) throw IOException()
            return probe.duration.toLong()
        } catch (_: Exception) {
            throw IllegalArgumentException("请选择可播放的纯音频文件。")
        } finally {
            probe.release()
        }
    }

    private companion object {
        val lock = Mutex()
    }
}

internal class MusicFiles(
    profile: File,
    private val mediaId: String,
    private val publish: (File, File) -> Unit = { from, to -> Os.rename(from.path, to.path) }
) {
    private val videos = File(profile, "videos")
    private val root = File(profile, "video-music")
    private val dir = File(root, mediaId)
    private val current = File(dir, "current")
    private val pending = File(dir, "pending")
    private val settingsFile = File(dir, "settings")
    private val pendingSettings = File(dir, "settings.pending")
    private val safeId = Regex("[A-Za-z0-9_-]{1,128}")

    init { require(mediaId.matches(safeId)) }

    // Keep playback preferences independent of music selection, including videos with no music.
    fun loadSettings(): VideoSettings? {
        if (!settingsFile.isFile || !File(videos, "$mediaId.mp4").isFile) return null
        return try {
            DataInputStream(settingsFile.inputStream()).use { input ->
                if (input.readUnsignedByte() != 1) return null
                val flags = input.readUnsignedByte()
                val gain = input.readFloat()
                val position = input.readLong()
                if (flags > 3 || gain !in 0f..1f || position < 0 || input.read() != -1) return null
                VideoSettings(flags and 1 != 0, flags and 2 != 0, gain, position)
            }
        } catch (_: EOFException) {
            null
        }
    }

    suspend fun saveSettings(settings: VideoSettings) {
        require(settings.gain in 0f..1f && settings.positionMs >= 0)
        val original = File(videos, "$mediaId.mp4")
        if (!original.isFile || (!dir.isDirectory && !dir.mkdirs())) throw IOException()
        try {
            currentCoroutineContext().ensureActive()
            pendingSettings.outputStream().use { stream ->
                val output = DataOutputStream(stream)
                output.writeByte(1) // Format version
                output.writeByte((if (settings.english) 1 else 0) or (if (settings.chinese) 2 else 0))
                output.writeFloat(settings.gain)
                output.writeLong(settings.positionMs)
                output.flush()
                stream.fd.sync()
            }
            currentCoroutineContext().ensureActive()
            if (!original.isFile) throw IOException()
            publish(pendingSettings, settingsFile)
        } finally {
            pendingSettings.delete()
        }
    }

    private fun track(): MusicTrack? {
        if (!current.isFile) return null
        return DataInputStream(current.inputStream()).use {
            val file = File(dir, UUID.fromString(it.readUTF()).toString() + ".audio")
            MusicTrack(file, it.readUTF(), it.readLong()).takeIf { file.isFile }
        }
    }

    fun load(): MusicTrack? {
        // Recover interrupted copies and discard only music whose original video has gone away.
        val originals = videos.list()?.toSet() ?: return track()
        root.listFiles()?.filter { it.isDirectory && it.name.matches(safeId) &&
            it.name + ".mp4" !in originals }?.forEach { orphan ->
            orphan.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
            orphan.delete()
        }
        val selected = track()
        dir.listFiles()?.filter { it == pending || it == pendingSettings || it.extension == "audio" && it != selected?.file }
            ?.forEach { it.delete() }
        return selected
    }

    suspend fun replace(name: String, open: () -> InputStream, inspect: (File) -> Long): MusicTrack {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException()
        val old = track()
        val key = UUID.randomUUID().toString()
        val next = File(dir, "$key.audio")
        var committed = false
        try {
            val job = currentCoroutineContext()
            open().use { input ->
                next.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        job.ensureActive()
                        val n = input.read(buffer)
                        if (n == -1) break
                        if (n == 0) throw IOException()
                        total += n
                        require(total <= 32L * 1024 * 1024) { "音频大小不能超过 32 MB。" }
                        output.write(buffer, 0, n)
                    }
                    require(total > 0) { "请选择非空的音频文件。" }
                }
            }
            job.ensureActive()
            val duration = inspect(next)
            require(duration in 1L..900_000L) { "请选择时长有效且不超过 15 分钟的音频。" }
            DataOutputStream(pending.outputStream()).use {
                it.writeUTF(key)
                it.writeUTF(name)
                it.writeLong(duration)
            }
            job.ensureActive()
            if (!File(videos, "$mediaId.mp4").isFile) throw IOException()
            // One atomic same-directory rename publishes both the new file and its metadata.
            publish(pending, current)
            committed = true
            old?.file?.delete()
            return MusicTrack(next, name, duration)
        } finally {
            if (!committed) next.delete()
            pending.delete()
        }
    }

    fun clear() {
        val old = track()
        if (old != null && !old.file.delete()) throw IOException()
        current.delete()
        dir.delete()
    }
}
