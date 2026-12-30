package com.englishwei.app.domain

import com.englishwei.app.data.Target

// Offsets are relative to the immutable exploration text, even inside a single sentence.
internal fun Sentence.practiceWords(): List<Token> = tokens(en).map {
    it.copy(start = start + it.start, end = start + it.end)
}

/** A mark belongs to the current recording only. It never changes the text being assessed. */
internal data class MarkedWord(val recording: Target, val word: Token)

internal fun Target.toggleWord(
    lines: List<Sentence>, offset: Int, previous: MarkedWord?
): MarkedWord? {
    val line = when (type) {
        "SENTENCE" -> lines.getOrNull(index)?.takeIf { it.en == text }
        "PASSAGE" -> lines.firstOrNull { offset in it.start until it.end }
        else -> null
    } ?: return previous
    val word = line.practiceWords().firstOrNull { it.start == offset } ?: return previous
    if (type == "PASSAGE" && !text.startsWith(word.text, word.start)) return previous
    val mark = MarkedWord(this, word)
    return mark.takeUnless { it == previous }
}

private fun Token.practiceId(scene: String) = "$scene/word/$start-$end"

// An optional exercise has no SceneItem. Repeating it cannot replace a required card.
internal fun Token.wordTarget(scene: String) = Target(scene, practiceId(scene), "WORD", text)

// A deferred job may outlive the UI. Only recover a whole word from this same scene.
internal fun practiceWordText(scene: String, english: String, targetId: String): String =
    requireNotNull(tokens(english).firstOrNull { it.practiceId(scene) == targetId }).text
