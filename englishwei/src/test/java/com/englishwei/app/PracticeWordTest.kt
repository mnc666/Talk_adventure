package com.englishwei.app

import com.englishwei.app.data.Target
import com.englishwei.app.domain.practiceWordText
import com.englishwei.app.domain.practiceWords
import com.englishwei.app.domain.sentences
import com.englishwei.app.domain.tokens
import com.englishwei.app.domain.toggleWord
import com.englishwei.app.domain.wordTarget
import org.junit.Assert.*
import org.junit.Test

class PracticeWordTest {
    @Test fun markingDuringALongSentenceKeepsItsOriginalTargetAndAllowsReselection() {
        val lines = sentences("Wait. The bright red balloon floated above the bright lights.", "")
        val line = lines.last()
        val target = Target.line("scene", 1, line.en)
        val repeated = line.practiceWords().filter { it.text == "bright" }
        val first = target.toggleWord(lines, repeated.first().start, null)!!
        val next = target.toggleWord(lines, repeated.last().start, first)!!
        assertEquals(target, next.recording)
        assertEquals(line.en, next.recording.text)
        assertEquals(repeated.last(), next.word)
        assertNotEquals(first.word.wordTarget("scene").id, next.word.wordTarget("scene").id)
        assertNull(target.toggleWord(lines, next.word.start, next))
    }

    @Test fun markingCannotCrossSentencesOrSelectASubstring() {
        val lines = sentences("One. Don't blink!", "")
        val line = lines.last()
        val target = Target.line("s", 1, line.en)
        val mark = target.toggleWord(lines, line.start, null)!!
        assertEquals("Don't", mark.word.text)
        assertEquals(mark, target.toggleWord(lines, lines.first().start, mark))
        assertEquals(mark, target.toggleWord(lines, line.start + 2, mark))
        assertNull(target.copy(index = 2).toggleWord(lines, line.start, null))
        assertNull(target.copy(text = "Other.").toggleWord(lines, line.start, null))
        assertNull(mark.word.wordTarget("s").toggleWord(lines, line.start, null))
    }

    @Test fun wholePassageCanMarkWordsAfterTheFirstSentence() {
        val text = "Look!   A well-known bird is here.  Look again."
        val lines = sentences(text, "")
        val passage = Target("s", "s/all", "PASSAGE", text)
        val mark = passage.toggleWord(lines, text.indexOf("well-known"), null)!!
        assertEquals("well-known", mark.word.text)
        val last = passage.toggleWord(lines, text.lastIndexOf("Look"), mark)!!
        assertEquals(text.lastIndexOf("Look"), last.word.start)
        assertEquals("Look", practiceWordText("s", text, last.word.wordTarget("s").id))
        assertNotEquals(passage.id, last.word.wordTarget("s").id)
        assertNull(passage.copy(text = "Look!").toggleWord(lines, last.word.start, null))
    }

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
