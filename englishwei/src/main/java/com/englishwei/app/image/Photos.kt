package com.englishwei.app.image

import android.content.Context
import android.graphics.*
import androidx.exifinterface.media.ExifInterface
import com.englishwei.app.data.MediaAsset
import com.englishwei.app.data.Store
import com.englishwei.app.domain.Level
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil
import kotlin.math.floor

data class Point(val x: Float, val y: Float)

fun outline(points: List<Point>): Path = Path().apply {
    if (points.isNotEmpty()) {
        moveTo(points.first().x, points.first().y)
        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
        close()
    }
}

// The editor and the exported JPEG must agree on which outlines can be cropped.
internal fun cropBounds(source: Bitmap, path: Path): Rect? {
    val bounds = RectF()
    path.computeBounds(bounds, true)
    val left = floor(bounds.left).toInt().coerceAtLeast(0)
    val top = floor(bounds.top).toInt().coerceAtLeast(0)
    val right = ceil(bounds.right).toInt().coerceAtMost(source.width)
    val bottom = ceil(bounds.bottom).toInt().coerceAtMost(source.height)
    if (right - left < 12 || bottom - top < 12) return null
    if (!Region().setPath(path, Region(left, top, right, bottom))) return null
    return Rect(left, top, right, bottom)
}

fun maskedBitmap(source: Bitmap, points: List<Point>): Bitmap {
    require(points.size >= 3)
    val path = outline(points)
    val bounds = requireNotNull(cropBounds(source, path))
    val output = Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888)
    Canvas(output).apply {
        drawColor(Color.WHITE)
        translate(-bounds.left.toFloat(), -bounds.top.toFloat())
        clipPath(path)
        drawBitmap(source, 0f, 0f, null)
    }
    return output
}

fun decode(file: File, maxSide: Int = 2048): Bitmap {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, opts)
    if (opts.outWidth <= 0 || opts.outHeight <= 0) throw IOException("Unreadable image")
    opts.inJustDecodeBounds = false
    while (maxOf(opts.outHeight, opts.outWidth) / opts.inSampleSize.coerceAtLeast(1) > maxSide) {
        opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
    }
    val raw = BitmapFactory.decodeFile(file.path, opts) ?: throw IOException("Decode failed")
    val exif = ExifInterface(file)
    val transform = Matrix().apply {
        if (exif.isFlipped) postScale(-1f, 1f)
        postRotate(exif.rotationDegrees.toFloat())
    }
    if (transform.isIdentity) return raw
    return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, transform, true).also {
        if (it !== raw) raw.recycle()
    }
}

@Singleton
class Photos @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: Store
) {
    private val temporary = File(context.cacheDir, "capture")
    private val saved = File(context.filesDir, "crops")
    private val mutex = Mutex()
    private var prepared = false

    // Called once per process before enabling the shutter. Never sweep live files on rotation.
    suspend fun prepare() = mutex.withLock {
        if (!prepared) {
            temporary.mkdirs()
            saved.mkdirs()
            temporary.listFiles()?.forEach { it.delete() }
            val known = store.paths().toHashSet()
            saved.listFiles()?.filter { "crops/${it.name}" !in known }?.forEach { it.delete() }
            prepared = true
        }
    }

    fun capture() = File(temporary, "${UUID.randomUUID()}.jpg")
    fun crop(id: String) = File(saved, "$id.jpg")

    fun export(bitmap: Bitmap, points: List<Point>): File {
        val mask = maskedBitmap(bitmap, points)
        val target = capture()
        try {
            target.outputStream().use {
                if (!mask.compress(Bitmap.CompressFormat.JPEG, 94, it)) throw IOException()
            }
            if (target.length() !in 1..5_000_000) throw IOException("Invalid output size")
            return target
        } finally {
            mask.recycle()
        }
    }

    suspend fun confirm(file: File, level: Level): String = withContext(NonCancellable) {
        mutex.withLock {
            val id = UUID.randomUUID().toString()
            val destination = crop(id)
            try {
                file.copyTo(destination)
                decode(destination, 128).recycle()
                store.draft(MediaAsset(id, "crops/$id.jpg", destination.length()), level)
                id
            } catch (e: Exception) {
                destination.delete()
                throw e
            }
        }
    }
}
