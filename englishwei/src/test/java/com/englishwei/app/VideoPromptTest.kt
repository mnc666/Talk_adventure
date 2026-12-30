package com.englishwei.app

import com.englishwei.app.domain.VideoPrompt
import org.junit.Assert.*
import org.junit.Test

class VideoPromptTest {
    @Test fun languagesAreIndependent() {
        for (en in listOf(true, false)) for (zh in listOf(true, false)) {
            val prompt = VideoPrompt("blue sky", "蓝天", en, zh)
            assertEquals(if (en) "blue sky" else null, prompt.english)
            assertEquals(if (zh) "蓝天" else null, prompt.chinese)
            assertEquals(en || zh, prompt.visible)
            assertEquals(en || zh, prompt.autoScroll(true, false, 12f))
        }
    }

    @Test fun noEmptyOverlayWhenOnlyTranslationIsEnabledButMissing() {
        val prompt = VideoPrompt("blue sky", " ", false, true)
        assertFalse(prompt.visible)
        assertNull(prompt.english)
        assertFalse(prompt.autoScroll(true, false, 12f))
    }

    @Test fun chineseOnlyScrollsDuringRecordingAndPausesForCameraSwitch() {
        val prompt = VideoPrompt("blue sky", "蓝天", false, true)
        assertTrue(prompt.autoScroll(true, false, 12f))
        assertFalse(prompt.autoScroll(false, false, 12f))
        assertFalse(prompt.autoScroll(true, true, 12f))
        assertFalse(prompt.autoScroll(true, false, 0f))
    }
}
