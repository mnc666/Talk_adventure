package com.englishwei.app.domain

import com.englishwei.app.data.Target

// Offsets are relative to the immutable exploration text, even inside a single sentence.
internal fun Sentence.practiceWords(): List<Token> = tokens(en).map {
    it.copy(start = start + it.start, end = start + it.end)
}

private fun Token.practiceId(scene: String) = "$scene/word/$start-$end"

// An optional exercise has no SceneItem. Repeating it cannot replace a required card.
internal fun Token.wordTarget(scene: String) = Target(scene, practiceId(scene), "WORD", text)

// A deferred job may outlive the UI. Only recover a whole word from this same scene.
internal fun practiceWordText(scene: String, english: String, targetId: String): String =
    requireNotNull(tokens(english).firstOrNull { it.practiceId(scene) == targetId }).text
