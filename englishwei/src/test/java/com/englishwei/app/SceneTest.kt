package com.englishwei.app

import com.englishwei.app.domain.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class SceneTest {
    private fun fixture() = Gson().fromJson(requireNotNull(javaClass.getResource("/scene.json")).readText(),
        DescriptionDto::class.java)

    @Test fun alignsRepeatedWordsAndOverlappingPhrase() {
        val result = fixture().validate(Level.BASIC)
        assertEquals(7, result.choices.size)
        val cups = result.choices.filter { it.surface == "cup" }
        assertEquals(listOf(2, 16), cups.map { it.start })
        assertEquals(listOf("measure", "vessel"), cups.map { it.senseKey })
        val group = result.choices.last()
        assertEquals(Kind.PHRASE, group.kind)
        assertEquals("A cup of", result.english.substring(group.start, group.end))
        assertNotEquals(group.key, cups.first().key)
    }

    @Test fun ignoresUnknownPhrasesAndDuplicateHighlights() {
        val dto = fixture()
        val phrase = requireNotNull(dto.phrases!!.first())
        val result = dto.copy(phrases = listOf(null, phrase, phrase, phrase.copy(text = "up of"),
            phrase.copy(occurrence = 2), phrase.copy(text = "cup of coffee"))).validate(Level.BASIC)
        assertEquals(1, result.choices.count { it.kind == Kind.PHRASE })
    }

    @Test fun mismatchAndMissingWordsAreRetryableErrors() {
        val dto = fixture()
        assertThrows(IllegalArgumentException::class.java) { dto.validate(Level.ADVANCED) }
        assertThrows(IllegalArgumentException::class.java) { dto.copy(words = null).validate(Level.BASIC) }
        val words = requireNotNull(dto.words)
        val missing = words.dropLast(1) + words[1]
        assertThrows(IllegalArgumentException::class.java) { dto.copy(words = missing).validate(Level.BASIC) }
    }

    @Test fun togglesInSelectionOrderAndKeepsPunctuationOutside() {
        assertEquals(listOf("it’s", "ice-cold", "isn't", "it"),
            tokens("…it’s ice-cold, isn't it?").map { it.text })
        assertEquals("it's nice", normalized("  IT’S    Nice "))
        val items = emptyList<String>().toggle("one").toggle("two").toggle("one").toggle("one")
        assertEquals(listOf("two", "one"), items)
    }
}
