package com.englishwei.app

import com.englishwei.app.domain.LensBinding
import com.englishwei.app.domain.VideoLens.BACK
import com.englishwei.app.domain.VideoLens.FRONT
import org.junit.Assert.*
import org.junit.Test

class VideoLensTest {
    @Test fun missingOrSingleCameraNeverOffersAnInvalidSwitch() {
        assertNull(LensBinding.initial(false, false, FRONT))
        val front = LensBinding.initial(true, false, BACK)!!.streaming()
        val back = LensBinding.initial(false, true, FRONT)!!.streaming()
        assertEquals(FRONT, front.lens)
        assertEquals(BACK, back.lens)
        assertNull(front.switchLens())
        assertNull(back.switchLens())
        assertNull(LensBinding.initial(false, true, BACK)!!.recover())
    }

    @Test fun requirePreviewFramesBeforeSwitchingAgain() {
        val initial = LensBinding.initial(true, true, BACK)!!
        assertEquals(BACK, initial.lens)
        assertNull(initial.switchLens())
        val front = initial.streaming().switchLens()!!
        assertEquals(FRONT, front.lens)
        assertFalse(front.ready)
        assertNull(front.switchLens())
        assertEquals(BACK, front.streaming().switchLens()!!.lens)
    }

    @Test fun failedSwitchTriesOriginalLensOnceAndDoesNotLoop() {
        val original = LensBinding.initial(true, true, FRONT)!!.streaming()
        val recovery = original.switchLens()!!.recover()!!
        assertEquals(FRONT, recovery.lens)
        assertTrue(recovery.fallback)
        assertNull(recovery.recover())
        assertNull(recovery.switchLens())
        assertNull(recovery.streaming().recover())
        assertEquals(BACK, recovery.streaming().switchLens()!!.lens)
    }
}
