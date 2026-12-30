package com.englishwei.app

import com.englishwei.app.data.Target
import com.englishwei.app.domain.practiceWordText
import com.englishwei.app.domain.practiceWords
import com.englishwei.app.domain.sentences
import com.englishwei.app.domain.tokens
import com.englishwei.app.domain.wordTarget
import org.junit.Assert.*
import org.junit.Test

class PracticeWordTest {
    @Test fun keepsWholeWordsAndRestoresOnlyTheChosenWord() {
        val english = "Wait!   Don’t miss the well-known song, it's good."
        val sentence = sentences(english, "").last()
        val words = sentence.practiceWords()
        assertEquals(listOf("Don’t", "miss", "the", "well-known", "song", "it's", "good"),
            words.map { it.text })
        assertEquals(tokens(english).drop(1), words)
        for (token in words) {
            val target = token.wordTarget("scene")
            assertEquals("WORD", target.type)
            assertNull(target.item)
            assertEquals(english.substring(token.start, token.end), target.text)
            assertEquals(target.text, practiceWordText("scene", english, target.id))
        }
    }

    @Test fun repeatedWordsHaveStableIndependentTargets() {
        val english = "Go, go! Go now."
        val words = sentences(english, "").flatMap { it.practiceWords() }
        val targets = words.map { it.wordTarget("scene") }
        assertEquals(targets.size, targets.map { it.id }.distinct().size)
        assertEquals(tokens(english).map { it.wordTarget("scene") }, targets)
        assertFalse(targets.any { it.id == Target.line("scene", 0, "Go, go!").id })
        assertNotEquals(targets.first().id, words.first().wordTarget("other").id)
    }

    @Test fun staleOffsetsAndUnrelatedTargetsNeverBecomeAnUpload() {
        val word = tokens("Blue sky").last().wordTarget("scene")
        for (bad in listOf("other/word/5-8", "scene/line/0", "scene/word/5-6", "scene/all")) {
            assertTrue(runCatching { practiceWordText("scene", "Blue sky", bad) }.isFailure)
        }
        assertTrue(runCatching { practiceWordText("scene", "Blue", word.id) }.isFailure)
    }
}
