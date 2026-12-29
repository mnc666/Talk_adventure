package com.englishwei.app.data

import com.englishwei.app.domain.PronunciationFeedback
import org.json.JSONObject

internal data class AssessmentResult(val score: Int?, val detail: String)

internal fun decodeAssessment(reply: JSONObject, targetType: String): AssessmentResult {
    val status = reply.getString("status")
    val summary = reply.opt("detail") as? String
    if (status == "INVALID") {
        return AssessmentResult(null, PronunciationFeedback.invalid(targetType, summary))
    }
    check(status == "READY")
    val total = PronunciationFeedback.total(reply.optString("score"))
    val feedback = PronunciationFeedback()
    val words = reply.optJSONArray("words")
    if (words != null) for (i in 0 until words.length()) {
        val row = words.optJSONObject(i) ?: continue
        val word = row.opt("text") as? String ?: continue
        val issues = row.optJSONArray("issues")
        val evidence = if (issues == null) emptyList() else
            (0 until issues.length()).mapNotNull { issues.opt(it) as? String }
        feedback.addWord(row.optInt("index", i + 1), word, row.optString("score"), evidence)
    }
    return AssessmentResult(total, feedback.render(summary))
}
