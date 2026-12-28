package com.englishwei.app.domain

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.Locale

class VisionFailure(val explanation: String) : Exception(explanation)

private val han = Regex("[\u3400-\u9fff]")
private val englishLine = Regex("[A-Za-z'’.,!?\\s-]+")
private val identifier = Regex("[a-z0-9]+(?:[-_ ][a-z0-9]+)*")

private fun JsonObject.string(name: String): String? =
    get(name)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString

private fun JsonObject.field(name: String, limit: Int): String =
    requireNotNull(string(name)?.trim()?.takeIf { it.length in 1..limit })

private fun JsonObject.tag(defaultOccurrence: Int? = null): AnnotationDto {
    val order = get("occurrence")?.let {
        require(it.isJsonPrimitive && it.asJsonPrimitive.isNumber)
        it.asString.toInt()
    } ?: requireNotNull(defaultOccurrence)
    val sense = field("senseKey", 100)
    val meaning = field("meaningZh", 100)
    require(identifier.matches(sense) && han.containsMatchIn(meaning))
    return AnnotationDto(field("text", 160), order, meaning, field("lemma", 160), field("pos", 32), sense)
}

// Responses may contain reasoning and tool records. Only assistant output_text is a lesson.
fun decodeArkResponse(json: String, level: Level): Description {
    try {
        val root = JsonParser.parseString(json).asJsonObject
        if (root.has("status") && root.string("status") != "completed")
            throw VisionFailure("豆包未完成识图，圈选图已保留。请稍后重试。")
        val body = buildString {
            for (record in root.getAsJsonArray("output")) {
                val message = record.asJsonObject
                if (message.string("type") != "message" || message.string("role") != "assistant") continue
                for (part in message.getAsJsonArray("content")) {
                    val block = part.asJsonObject
                    if (block.string("type") == "output_text") append(block.string("text").orEmpty())
                }
            }
        }.trim().replace(Regex("^```(?:json)?\\s*|\\s*```$", RegexOption.IGNORE_CASE), "")
        val scene = JsonParser.parseString(body).asJsonObject
        if (scene.get("unclear")?.asBoolean == true)
            throw VisionFailure("看不清圈内物体，请重新拍摄并圈选。")
        val en = scene.field("english", 1200)
        val zh = scene.field("chinese", 1200)
        require(englishLine.matches(en) && han.containsMatchIn(zh))
        val source = tokens(en)
        val words = scene.getAsJsonArray("words")
        require(source.size in 1..160 && words.size() == source.size)
        val counts = mutableMapOf<String, Int>()
        val singles = source.mapIndexed { index, token ->
            val key = token.text.lowercase(Locale.ROOT)
            val occurrence = (counts[key] ?: 0) + 1
            counts[key] = occurrence
            val item = words[index].asJsonObject.tag(occurrence)
            require(item.text.equals(token.text, true) && item.occurrence == occurrence)
            item
        }
        val groups = scene.get("phrases")?.takeIf { it.isJsonArray }?.asJsonArray
            ?.take(32)?.mapNotNull { item ->
                try { item.asJsonObject.tag() } catch (_: RuntimeException) { null }
            }.orEmpty()
        val lesson = DescriptionDto(level.name, en, zh, singles, groups).validate(level)
        val sentences = en.split(Regex("[.!?]+")).map { it.trim() }
        val choices = lesson.choices.filter { choice ->
            if (choice.kind == Kind.WORD) return@filter true
            if (choice.surface.any { it in ".,!?" } || choice.surface in sentences) return@filter false
            val span = lesson.choices.filter {
                it.kind == Kind.WORD && it.start >= choice.start && it.end <= choice.end
            }
            span.size >= 2 && !(normalized(span.last().surface) in setOf("with", "without") &&
                span[span.lastIndex - 1].pos == "noun" && span.none { it.pos == "verb" })
        }
        return lesson.copy(choices = choices)
    } catch (e: VisionFailure) {
        throw e
    } catch (_: RuntimeException) {
        throw VisionFailure("豆包返回的原文或逐词释义不完整，圈选图已保留，请重试。")
    }
}
