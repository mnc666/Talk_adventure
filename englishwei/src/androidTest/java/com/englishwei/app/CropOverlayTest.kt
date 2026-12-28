package com.englishwei.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.englishwei.app.image.BrushState
import com.englishwei.app.image.CropOverlayView
import com.englishwei.app.image.Point
import com.englishwei.app.image.maskedBitmap
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CropOverlayTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private inner class Editor {
        val source = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        val screen = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888)
        val outlines = mutableListOf<List<Point>>()
        var state = BrushState.READY
        val view = CropOverlayView(instrumentation.targetContext, source, emptyList(),
            { outlines.add(it) }, { state = it }).apply { layout(0, 0, 600, 800) }
        var time = SystemClock.uptimeMillis()
        private var down = time

        fun send(action: Int, x: Int, y: Int, batch: Pair<Int, Int>? = null) {
            time += 10
            if (action == MotionEvent.ACTION_DOWN) down = time
            val e = MotionEvent.obtain(down, time, action, x.toFloat(), y.toFloat(), 0)
            if (batch != null) {
                time += 10
                e.addBatch(time, batch.first.toFloat(), batch.second.toFloat(), 1f, 1f, 0)
            }
            view.onTouchEvent(e)
            e.recycle()
        }

        fun secondFinger() {
            val pointers = Array(2) { MotionEvent.PointerProperties().apply { id = it } }
            val coords = Array(2) { MotionEvent.PointerCoords().apply { x = 120f + it * 200; y = 300f } }
            time += 10
            val e = MotionEvent.obtain(down, time, MotionEvent.ACTION_POINTER_DOWN or
                (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, pointers, coords,
                0, 0, 1f, 1f, 0, 0, 0, 0)
            view.onTouchEvent(e)
            e.recycle()
        }

        fun render() = view.draw(Canvas(screen))
    }

    @Test fun strokeIsOpenUntilLiftAndNeverPaintsOnThePhoto() = instrumentation.runOnMainSync {
        with(Editor()) {
            send(MotionEvent.ACTION_DOWN, 150, 250)
            render()
            assertEquals(BrushState.DRAWING, state)
            assertNotEquals(Color.BLUE, screen.getPixel(150, 250))
            // The handle is visible beyond the contact point, even before the first move.
            val dp = view.resources.displayMetrics.density
            assertNotEquals(Color.BLUE, screen.getPixel(150 + (24 * dp).toInt(), 250 - (33 * dp).toInt()))
            send(MotionEvent.ACTION_MOVE, 450, 250, 450 to 550)
            render()
            assertTrue(outlines.isEmpty())
            assertNotEquals(Color.BLUE, screen.getPixel(150, 250))
            assertNotEquals(Color.BLUE, screen.getPixel(300, 250))
            assertNotEquals(Color.BLUE, screen.getPixel(450, 550))
            assertEquals(Color.BLUE, screen.getPixel(300, 400)) // no premature diagonal
            assertEquals(Color.BLUE, screen.getPixel(80, 400)) // no premature mask
            send(MotionEvent.ACTION_UP, 150, 550)
            render()
            assertEquals(BrushState.READY, state)
            assertEquals(listOf(Point(150f, 150f), Point(450f, 150f), Point(450f, 450f),
                Point(150f, 450f)), outlines.single())
            assertNotEquals(Color.BLUE, screen.getPixel(150, 400))
            assertNotEquals(Color.BLUE, screen.getPixel(80, 400))
            assertEquals(Color.BLUE, screen.getPixel(300, 400))
            val crop = maskedBitmap(source, outlines.single())
            assertEquals(300, crop.width)
            assertEquals(Color.BLUE, crop.getPixel(0, 0))
            assertEquals(Color.BLUE, crop.getPixel(299, 299))
            view.setContour(emptyList())
            render()
            assertEquals(Color.BLUE, screen.getPixel(150, 400))
        }
    }

    @Test fun marginsTapsInterruptedStrokesAndLinesKeepTheLastSelection() = instrumentation.runOnMainSync {
        with(Editor()) {
            send(MotionEvent.ACTION_DOWN, 100, 200)
            send(MotionEvent.ACTION_MOVE, 500, 200)
            send(MotionEvent.ACTION_UP, 300, 600)
            send(MotionEvent.ACTION_DOWN, 90, 40) // letterbox, outside the photo
            assertEquals(BrushState.READY, state)
            send(MotionEvent.ACTION_MOVE, 500, 230)
            send(MotionEvent.ACTION_UP, 300, 400)
            send(MotionEvent.ACTION_DOWN, 140, 300)
            send(MotionEvent.ACTION_UP, 140, 300)
            send(MotionEvent.ACTION_DOWN, 120, 300)
            send(MotionEvent.ACTION_MOVE, 500, 220)
            send(MotionEvent.ACTION_CANCEL, 300, 400)
            assertEquals(BrushState.READY, state)
            send(MotionEvent.ACTION_DOWN, 120, 300)
            send(MotionEvent.ACTION_MOVE, 420, 220)
            secondFinger()
            assertEquals(BrushState.READY, state)
            send(MotionEvent.ACTION_UP, 260, 480)
            send(MotionEvent.ACTION_DOWN, 120, 300)
            send(MotionEvent.ACTION_MOVE, 200, 300)
            send(MotionEvent.ACTION_UP, 430, 300)
            assertEquals(BrushState.TOO_SMALL, state)
            assertEquals(1, outlines.size)
            render()
            assertNotEquals(Color.BLUE, screen.getPixel(300, 200))
            assertEquals(Color.BLUE, screen.getPixel(300, 300))
        }
    }
}
