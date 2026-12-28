package com.englishwei.app.domain

import com.englishwei.app.data.SceneItem
import java.util.TimeZone

data class Sentence(val en: String, val zh: String, val start: Int, val end: Int) {
    fun gap(item: SceneItem): String {
        if (item.start < start || item.end > end) return "____"
        val hidden = en.replaceRange(item.start - start, item.end - start, "____")
        // Hide another occurrence too, including one repeated in another phrase.
        return hideTarget(hidden, item.surface)
    }
}

fun hideTarget(text: String, target: String): String {
    if (target.isBlank()) return text
    val match = target.trim().split(Regex("\\s+")).joinToString("\\s+") { Regex.escape(it) }
    return Regex("(?<![A-Za-z])$match(?![A-Za-z])", RegexOption.IGNORE_CASE).replace(text, "____")
}

fun sentences(en: String, zh: String): List<Sentence> {
    val english = Regex("""[^.!?]+[.!?]*""").findAll(en).filter { it.value.isNotBlank() }.toList()
    val chinese = Regex("""[^。！？!?]+[。！？!?]*""").findAll(zh)
        .map { it.value.trim() }.filter { it.isNotBlank() }.toList()
    return english.mapIndexed { index, match ->
        val offset = match.range.first + match.value.takeWhile { it.isWhitespace() }.length
        val line = match.value.trim()
        Sentence(line, if (chinese.size == english.size) chinese[index] else "", offset, offset + line.length)
    }
}

fun localDay(now: Long = System.currentTimeMillis()) =
    (now + TimeZone.getDefault().getOffset(now)) / 86_400_000L

fun Correction.message(): String = when (edit) {
    Edit.MISSING -> "第 ${position + 1} 位少写了 ${expected.letter()}"
    Edit.EXTRA -> "第 ${position + 1} 位多写了 ${typed.letter()}"
    Edit.REPLACE -> "第 ${position + 1} 位把 ${expected.letter()} 写成了 ${typed.letter()}"
}

private fun Char?.letter() = if (this == ' ') "空格" else "“$this”"

fun validateTimes(start: Long, end: Long, duration: Long, before: Long = 0, after: Long = duration) =
    start >= before && start >= 0 && start < end && end <= duration && end <= after

// Each frame is 20 ms. Wait for a sustained onset before a pause may stop capture.
class SpeechGate(private val automatic: Boolean) {
    private var onset = 0
    private var silent = 0
    private var ambient = 65.0
    var heard = false
        private set

    fun accept(rms: Double): Boolean {
        val voiced = rms > maxOf(190.0, ambient * 2.5)
        if (!heard && !voiced) ambient = ambient * .95 + rms * .05
        onset = if (voiced) onset + 1 else maxOf(0, onset - 1)
        if (onset >= 4) heard = true
        silent = if (heard && !voiced) silent + 1 else 0
        return automatic && heard && silent >= 42
    }
}
