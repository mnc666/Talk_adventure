package com.englishwei.app.domain

import java.util.Locale

enum class Level(val title: String, val hint: String) {
    BASIC("基础", "用常见单词和短句认识眼前的物品"),
    INTERMEDIATE("中等", "练习物体的位置和简单的句间关系"),
    ADVANCED("进阶", "用修饰语和从句描述可见细节")
}

enum class Kind { WORD, PHRASE }

data class Token(val text: String, val start: Int, val end: Int)

private val word = Regex("[A-Za-z]+(?:['’-][A-Za-z]+)*")
fun tokens(text: String): List<Token> = word.findAll(text).map {
    Token(it.value, it.range.first, it.range.last + 1)
}.toList()

fun normalized(form: String) = form.trim().replace('’', '\'')
    .replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

data class AnnotationDto(
    val text: String?, val occurrence: Int, val meaningZh: String?,
    val lemma: String?, val pos: String?, val senseKey: String?
)

data class DescriptionDto(
    val level: String?, val english: String?, val chinese: String?,
    val words: List<AnnotationDto?>?, val phrases: List<AnnotationDto?>?
)

data class Choice(
    val kind: Kind, val start: Int, val end: Int, val surface: String,
    val lemma: String, val pos: String, val gloss: String, val senseKey: String
) {
    val key get() = "${kind.name}:$start:$end"
}

data class Description(val english: String, val chinese: String, val choices: List<Choice>)

// Match by complete tokens. Repeated and overlapping occurrences have distinct offsets.
fun locate(text: String, source: List<Token>, annotation: AnnotationDto, kind: Kind): Choice? {
    val surface = annotation.text?.trim()?.takeIf { it.length in 1..160 } ?: return null
    val meaning = annotation.meaningZh?.trim()?.takeIf { it.length in 1..100 } ?: return null
    val length = tokens(surface).size
    if (annotation.occurrence !in 1..source.size || length > source.size ||
        (kind == Kind.WORD && length != 1) || (kind == Kind.PHRASE && length < 2)) return null
    val matches = source.windowed(length).filter {
        text.substring(it.first().start, it.last().end).equals(surface, ignoreCase = true)
    }
    val match = matches.getOrNull(annotation.occurrence - 1) ?: return null
    val start = match.first().start
    val end = match.last().end
    val lemma = normalized(annotation.lemma?.takeIf { it.isNotBlank() } ?: surface)
    val pos = normalized(annotation.pos ?: kind.name)
    val senseKey = annotation.senseKey?.let(::normalized).orEmpty()
    if (lemma.length > 160 || pos.length !in 1..32 || senseKey.length > 100) return null
    return Choice(kind, start, end, text.substring(start, end), lemma, pos, meaning, senseKey)
}

fun DescriptionDto.validate(expected: Level): Description {
    require(level == expected.name)
    val en = requireNotNull(english?.trim()).also { require(it.length in 1..1200) }
    val zh = requireNotNull(chinese?.trim()).also { require(it.length in 1..1200) }
    val source = tokens(en)
    require(source.size in 1..160)
    // The service annotates all occurrences in one call, so selecting a word works offline.
    val singles = words.orEmpty().filterNotNull().mapNotNull { locate(en, source, it, Kind.WORD) }
    require(singles.size == source.size && singles.map { it.start }.toSet().size == source.size)
    val groups = phrases.orEmpty().filterNotNull().take(32)
        .mapNotNull { locate(en, source, it, Kind.PHRASE) }.distinctBy { it.key }
    return Description(en, zh, singles.sortedBy { it.start } + groups)
}

fun List<String>.toggle(key: String) = if (key in this) this - key else this + key
