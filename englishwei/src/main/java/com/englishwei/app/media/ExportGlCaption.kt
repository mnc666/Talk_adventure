package com.englishwei.app.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/** Build just the current caption band, and only on a cue change. */
internal fun captionBand(width: Int, height: Int, cue: ExportCaption): Bitmap {
    val shortSide = min(width, height)
    val textWidth = (width * .86f).roundToInt().coerceAtLeast(1)
    val padding = (shortSide * .022f).roundToInt().coerceAtLeast(2)
    val gap = padding / 2
    val maxTextHeight = (height * .42f).coerceAtLeast(1f)
    fun layout(text: String, size: Float, color: Int): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            textSize = size
            this.color = color
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, textWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(true)
            .setLineSpacing(0f, 1.04f)
            .build()
    }
    fun layouts(size: Float) = listOfNotNull(
        cue.english?.takeIf(String::isNotBlank)?.let { layout(it, size, Color.WHITE) },
        cue.chinese?.takeIf(String::isNotBlank)?.let { layout(it, size * .93f, 0xffd7f79b.toInt()) }
    )

    var size = shortSide * .052f
    var blocks = layouts(size)
    fun totalHeight() = blocks.sumOf { it.height } + gap * (blocks.size - 1)
    while (totalHeight() > maxTextHeight && size > shortSide * .02f) {
        size *= .89f
        blocks = layouts(size)
    }
    if (blocks.isEmpty()) return Bitmap.createBitmap(width, 1, Bitmap.Config.ARGB_8888)
    val scale = min(1f, maxTextHeight / totalHeight().coerceAtLeast(1))
    val bandHeight = ceil(totalHeight() * scale).toInt() + 2 * padding
    val bitmap = Bitmap.createBitmap(width, bandHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val edge = (width - textWidth * scale) / 2f - padding
    val radius = padding * .9f
    canvas.drawRoundRect(edge, 0f, width - edge, bandHeight.toFloat(), radius, radius,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xb8000000.toInt() })
    canvas.translate(edge + padding, padding.toFloat())
    canvas.scale(scale, scale)
    for (block in blocks) {
        block.draw(canvas)
        canvas.translate(0f, (block.height + gap).toFloat())
    }
    return bitmap
}
