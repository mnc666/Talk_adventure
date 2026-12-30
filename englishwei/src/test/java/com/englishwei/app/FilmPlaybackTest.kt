package com.englishwei.app

import com.englishwei.app.domain.CaptionDisplay
import com.englishwei.app.domain.musicDrifted
import com.englishwei.app.domain.musicPosition
import org.junit.Assert.*
import org.junit.Test

class FilmPlaybackTest {
    @Test fun shortTrackRepeatsAndSeeksOnVideoTime() {
        assertEquals(0L, musicPosition(-1, 4000))
        assertEquals(0L, musicPosition(4000, 4000))
        assertEquals(125L, musicPosition(20125, 4000))
        assertEquals(10125L, musicPosition(10125, 120000))
    }

    @Test fun noUnnecessarySeekAtLoopBoundary() {
        assertFalse(musicDrifted(80, 3980, 4000))
        assertFalse(musicDrifted(3980, 80, 4000))
        assertFalse(musicDrifted(450, 500, 4000))
        assertTrue(musicDrifted(1500, 650, 4000))
    }

    @Test fun twoIndependentCaptionControlsAlsoFilterTranscript() {
        for (en in listOf(false, true)) for (zh in listOf(false, true)) {
            val mode = CaptionDisplay(en, zh)
            val lines = mode.lines("Good morning", "早上好")
            assertEquals(en, lines.english != null)
            assertEquals(zh, lines.chinese != null)
            assertEquals(!mode.visible, lines.empty)
        }
    }

    @Test fun chineseOnlyDoesNotRevealEnglishWhileTranslationIsPending() {
        assertTrue(CaptionDisplay(false, true).lines("Good morning", "  ").empty)
        assertFalse(CaptionDisplay(true, true).lines("Good morning", "").empty)
    }
}
