package com.englishwei.app.domain

import kotlin.math.roundToInt

enum class Edit { MISSING, EXTRA, REPLACE }
data class Correction(val position: Int, val edit: Edit, val typed: Char?, val expected: Char?)
data class Spelling(val score: Int, val correct: Boolean, val corrections: List<Correction>)

// This accepts confirmed text only. Empty input is a rewrite, never a scored attempt.
fun spelling(expected: String, confirmed: String): Spelling? {
    val target = normalized(expected)
    val typed = normalized(confirmed)
    if (typed.isEmpty() || target.isEmpty()) return null
    require(target.length <= 160 && typed.length <= 512)
    val cost = Array(typed.length + 1) { i -> IntArray(target.length + 1) { j -> i + j } }
    for (i in 1..typed.length) for (j in 1..target.length) {
        cost[i][j] = minOf(cost[i - 1][j] + 1, cost[i][j - 1] + 1,
            cost[i - 1][j - 1] + if (typed[i - 1] == target[j - 1]) 0 else 1)
    }
    var i = typed.length
    var j = target.length
    val score = (100.0 * (1.0 - cost[i][j].toDouble() / maxOf(i, j))).roundToInt()
    val edits = mutableListOf<Correction>()
    while (i > 0 || j > 0) {
        when {
            i > 0 && j > 0 && typed[i - 1] == target[j - 1] -> { i--; j-- }
            i > 0 && j > 0 && cost[i][j] == cost[i - 1][j - 1] + 1 -> {
                i--; j--
                edits.add(Correction(i, Edit.REPLACE, typed[i], target[j]))
            }
            i > 0 && cost[i][j] == cost[i - 1][j] + 1 -> {
                i--
                edits.add(Correction(i, Edit.EXTRA, typed[i], null))
            }
            else -> {
                j--
                edits.add(Correction(i, Edit.MISSING, null, target[j]))
            }
        }
    }
    return Spelling(score, target == typed, edits.asReversed())
}
