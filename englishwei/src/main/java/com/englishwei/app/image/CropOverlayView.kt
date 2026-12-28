package com.englishwei.app.image

import android.content.Context
import android.graphics.*
import android.os.Build
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import com.englishwei.app.R
import kotlin.math.min

enum class BrushState { READY, DRAWING, TOO_SMALL }

class CropOverlayView(
    context: Context,
    private val photo: Bitmap,
    initial: List<Point>,
    private val onDrawn: (List<Point>) -> Unit,
    private val onBrushState: (BrushState) -> Unit
) : View(context) {
    private val dp = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val matrix = Matrix()
    private val inverse = Matrix()
    private val photoRect = RectF()
    private val mapped = FloatArray(2)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * dp
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.rgb(199, 255, 108)
    }
    private val border = Paint(stroke).apply {
        color = 0xB0123029.toInt()
        strokeWidth = 5f * dp
    }
    private val shade = Paint().apply { color = 0x82000000.toInt() }
    private val pen = BrushCursor(context)
    private val start = PointF()
    private val tip = PointF()
    private val pendingPath = Path()
    private val displayPath = Path()
    private var points = initial
    private var selection = outline(initial)
    private var drawing: MutableList<Point>? = null
    private var moved = false
    private var zoom = 1f
    private var dx = 0f
    private var dy = 0f
    private var focusX = 0f
    private var focusY = 0f

    init { contentDescription = "按住照片落笔，沿物体边缘画圈，松手闭合。双指缩放或移动照片" }

    fun setContour(contour: List<Point>) {
        if (points != contour) {
            points = contour
            selection = outline(points)
            invalidate()
        }
    }

    private val scale = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            focusX = detector.focusX
            focusY = detector.focusY
            return true
        }
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val next = (zoom * detector.scaleFactor).coerceIn(1f, 6f)
            dx = detector.focusX - width / 2f - (focusX - width / 2f - dx) * next / zoom
            dy = detector.focusY - height / 2f - (focusY - height / 2f - dy) * next / zoom
            zoom = next
            focusX = detector.focusX
            focusY = detector.focusY
            fit()
            return true
        }
    }).apply { isQuickScaleEnabled = false }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (drawing != null) cancelStroke()
        fit()
    }

    private fun fit() {
        val s = min(width.toFloat() / photo.width, height.toFloat() / photo.height) * zoom
        val x = (width - photo.width * s) / 2f
        val y = (height - photo.height * s) / 2f
        dx = dx.coerceIn(min(0f, x), -min(0f, x))
        dy = dy.coerceIn(min(0f, y), -min(0f, y))
        matrix.setScale(s, s)
        matrix.postTranslate(x + dx, y + dy)
        matrix.invert(inverse)
        photoRect.set(0f, 0f, photo.width.toFloat(), photo.height.toFloat())
        matrix.mapRect(photoRect)
        invalidate()
    }

    @Suppress("DEPRECATION")
    override fun onDraw(canvas: Canvas) {
        canvas.drawBitmap(photo, matrix, paint)
        val active = drawing != null
        // Do not close the live path. Its closing chord would cross the untraced subject.
        val path = if (active) pendingPath else selection
        path.transform(matrix, displayPath)
        if (!active && !displayPath.isEmpty) {
            val save = canvas.save()
            if (Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(displayPath)
            else canvas.clipPath(displayPath, Region.Op.DIFFERENCE)
            canvas.drawRect(photoRect, shade)
            canvas.restoreToCount(save)
        }
        canvas.drawPath(displayPath, border)
        canvas.drawPath(displayPath, stroke)
        if (active) pen.draw(canvas, start, tip, width, height)
    }

    private fun sample(x: Float, y: Float, last: Boolean = false) {
        val line = drawing ?: return
        val px = x.coerceIn(photoRect.left, photoRect.right)
        val py = y.coerceIn(photoRect.top, photoRect.bottom)
        if (line.isNotEmpty()) {
            val distance = PointF.length(px - tip.x, py - tip.y)
            if (distance == 0f || (!last && distance < dp)) return
        }
        mapped[0] = px
        mapped[1] = py
        inverse.mapPoints(mapped)
        val p = Point(mapped[0].coerceIn(0f, photo.width.toFloat()),
            mapped[1].coerceIn(0f, photo.height.toFloat()))
        if (line.isEmpty()) {
            start.set(px, py)
            pendingPath.rewind()
            pendingPath.moveTo(p.x, p.y)
        } else {
            pendingPath.lineTo(p.x, p.y)
            if (PointF.length(px - start.x, py - start.y) > touchSlop) moved = true
        }
        line.add(p)
        tip.set(px, py)
    }

    private fun cancelStroke() {
        drawing = null
        onBrushState(BrushState.READY)
    }

    private fun finishStroke() {
        val line = drawing ?: return
        drawing = null
        if (!moved) {
            onBrushState(BrushState.READY)
            performClick()
            return
        }
        val closed = outline(line)
        if (line.size < 3 || cropBounds(photo, closed) == null) {
            onBrushState(BrushState.TOO_SMALL)
            return
        }
        selection = closed
        points = line
        onDrawn(points)
        onBrushState(BrushState.READY)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        scale.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                if (photoRect.contains(event.x, event.y)) {
                    drawing = mutableListOf()
                    moved = false
                    sample(event.x, event.y)
                    onBrushState(BrushState.DRAWING)
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> cancelStroke()
            MotionEvent.ACTION_CANCEL -> {
                cancelStroke()
                parent?.requestDisallowInterceptTouchEvent(false)
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (drawing != null) {
                    // Recover the intermediate samples Android batches during fast turns.
                    for (i in 0 until event.historySize) {
                        sample(event.getHistoricalX(i), event.getHistoricalY(i))
                    }
                    sample(event.x, event.y, last = event.actionMasked == MotionEvent.ACTION_UP)
                }
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    finishStroke()
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
        }
        invalidate()
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}

/** Screen-space cursor. It never becomes part of the source image or mask. */
private class BrushCursor(context: Context) {
    private val dp = context.resources.displayMetrics.density
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(199, 255, 108) }
    private val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(18, 60, 50) }
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val brush = requireNotNull(context.getDrawable(R.drawable.ic_crop_brush)).mutate().apply {
        setBounds((-10 * dp).toInt(), (-63 * dp).toInt(), (10 * dp).toInt(), dp.toInt())
    }

    fun draw(canvas: Canvas, start: PointF, tip: PointF, width: Int, height: Int) {
        val nearStart = PointF.length(tip.x - start.x, tip.y - start.y) < 16 * dp
        canvas.drawCircle(start.x, start.y, (if (nearStart) 10f else 8f) * dp, dark)
        canvas.drawCircle(start.x, start.y, (if (nearStart) 8f else 6f) * dp, white)
        canvas.drawCircle(start.x, start.y, 4 * dp, ink)
        canvas.drawCircle(tip.x, tip.y, 5 * dp, dark)
        canvas.drawCircle(tip.x, tip.y, 3.5f * dp, ink)

        // Angle the handle away from the edge without displacing the nib.
        val save = canvas.save()
        canvas.translate(tip.x, tip.y)
        val right = width - tip.x >= 48 * dp
        val up = tip.y >= 60 * dp || tip.y > height / 2f
        canvas.rotate((if (up) 36f else 144f) * if (right) 1f else -1f)
        brush.draw(canvas)
        canvas.restoreToCount(save)
    }
}
