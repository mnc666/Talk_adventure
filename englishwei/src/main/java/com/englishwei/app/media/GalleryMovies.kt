package com.englishwei.app.media

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

private const val ALBUM = "拾语味"
private const val MOVIE_TYPE = "video/mp4"

/** Publish a finished local MP4 without opening or enumerating any existing gallery items. */
internal suspend fun publishMovie(
    context: Context,
    source: File,
    displayName: String,
    progress: (Float) -> Unit
) = withContext(Dispatchers.IO) {
    require(displayName == File(displayName).name && displayName.endsWith(".mp4", ignoreCase = true))
    if (!source.isFile || source.length() <= 0) throw IOException("视频文件为空")
    currentCoroutineContext().ensureActive()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        publishPending(context, source, displayName, progress)
    } else {
        publishLegacy(context, source, displayName, progress)
    }
    progress(1f)
}

private suspend fun copyMovie(source: File, output: FileOutputStream, progress: (Float) -> Unit) {
    val expected = source.length()
    val job = currentCoroutineContext()
    var copied = 0L
    source.inputStream().use { input ->
        val buffer = ByteArray(128 * 1024)
        while (true) {
            job.ensureActive()
            val n = input.read(buffer)
            if (n == -1) break
            if (copied + n > expected) throw IOException("视频文件已改变")
            output.write(buffer, 0, n)
            copied += n
            progress(.99f * copied / expected)
        }
    }
    if (copied <= 0 || copied != expected) throw IOException("视频复制不完整")
    output.flush()
    output.fd.sync()
    if (output.channel.size() != expected) throw IOException("相册视频长度不符")
}

@RequiresApi(Build.VERSION_CODES.Q)
private suspend fun publishPending(context: Context, source: File, name: String, progress: (Float) -> Unit) {
    val resolver = context.contentResolver
    val movies = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, MOVIE_TYPE)
        put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/$ALBUM/")
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = resolver.insert(movies, values) ?: throw IOException("无法创建相册视频")
    var published = false
    try {
        val descriptor = resolver.openFileDescriptor(uri, "w") ?: throw IOException("无法写入相册")
        ParcelFileDescriptor.AutoCloseOutputStream(descriptor).use { copyMovie(source, it, progress) }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        currentCoroutineContext().ensureActive()
        if (resolver.update(uri, values, null, null) != 1) throw IOException("无法发布视频")
        published = true
    } finally {
        if (!published) runCatching { resolver.delete(uri, null, null) }
    }
}

@Suppress("DEPRECATION")
private suspend fun publishLegacy(context: Context, source: File, name: String, progress: (Float) -> Unit) {
    val directory = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), ALBUM)
    if (!directory.isDirectory && !directory.mkdirs()) throw IOException("无法创建相册目录")
    val target = File(directory, name)
    val pending = File.createTempFile(".export-", ".tmp", directory)
    var reserved = false
    var published = false
    try {
        pending.outputStream().use { copyMovie(source, it, progress) }
        currentCoroutineContext().ensureActive()
        // Reserve this exact name only after copying. Never replace an unrelated gallery item.
        reserved = target.createNewFile()
        if (!reserved) throw IOException("相册已有同名文件")
        published = pending.renameTo(target)
        if (!published) throw IOException("无法发布视频")
    } finally {
        if (!published) {
            runCatching { pending.delete() }
            if (reserved) runCatching { target.delete() }
        }
    }
    // Publication is complete. A delayed scanner must never invalidate the finished file.
    runCatching {
        MediaScannerConnection.scanFile(context.applicationContext, arrayOf(target.path), arrayOf(MOVIE_TYPE), null)
    }
}
