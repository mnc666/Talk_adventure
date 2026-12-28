package com.englishwei.app

import com.englishwei.app.data.SceneItem
import com.englishwei.app.domain.*
import com.englishwei.app.media.wav
import org.junit.Assert.*
import org.junit.Test

class PracticeTest {
    @Test fun writingDoesNotRevealSpellingInBilingualHints() {
        assertEquals("咖啡（____）", hideTarget("咖啡（Coffee）", "coffee"))
        assertEquals("____，____。", hideTarget("A cup of，a  cup of。", "a cup of"))
        assertEquals("____, cat", hideTarget("a, cat", "a"))
    }

    @Test fun sentencesUseOffsetsAndNeverBorrowTheWholeTranslation() {
        val en = "A cup. There is a cup of coffee on the table."
        val second = sentences(en, "一个杯子。桌上有一杯咖啡。")[1]
        val offset = en.indexOf("a cup of")
        assertEquals("桌上有一杯咖啡。", second.zh)
        val group = SceneItem("g", "s", "sense", "a cup of", offset, offset + 8, en, "", "img", 0)
        assertEquals("There is ____ coffee on the table.", second.gap(group))
        assertTrue(sentences(en, "这是整段。").all { it.zh.isEmpty() })
    }

    @Test fun noEndBeforeOnsetAndNoAutomaticEndForPassages() {
        val gate = SpeechGate(true)
        repeat(230) { assertFalse(gate.accept(30.0)) }
        assertFalse(gate.accept(5000.0))
        repeat(70) { assertFalse(gate.accept(0.0)) }
        assertFalse(gate.heard)
        repeat(8) { assertFalse(gate.accept(1300.0)) }
        assertTrue(gate.heard)
        repeat(41) { assertFalse(gate.accept(32.0)) }
        assertTrue(gate.accept(32.0))
        val manual = SpeechGate(false)
        repeat(10) { manual.accept(1800.0) }
        repeat(100) { assertFalse(manual.accept(20.0)) }
        assertTrue(manual.heard)
    }

    @Test fun spellingAndWav() {
        val result = spelling("coffee", "cofee")!!
        assertEquals(83, result.score)
        assertTrue(result.corrections.single().message().contains("少写了 “f”"))
        assertEquals(100, spelling("coffee", "coffee")!!.score)
        assertEquals(100, spelling("a cup of", "a cup of")!!.score)
        val bytes = wav(ByteArray(32000))
        assertEquals(32044, bytes.size)
        assertEquals("RIFF", String(bytes, 0, 4))
    }

    @Test fun cueLimits() {
        assertFalse(validateTimes(300, 300, 900))
        assertFalse(validateTimes(300, 950, 900))
        assertFalse(validateTimes(300, 800, 900, 350))
        assertFalse(validateTimes(300, 800, 900, 200, 750))
        assertTrue(validateTimes(300, 800, 900, 300, 800))
    }
}
