package com.englishwei.app.domain

import com.englishwei.app.data.MemoryState
import kotlin.math.ceil

// Days are local calendar day numbers, not elapsed 24-hour periods from a timestamp.
object ReviewScheduler {
    fun queue(states: List<MemoryState>, today: Long, count: Int): List<MemoryState> {
        require(count >= 0)
        val available = states.filter { it.lastReviewDay != today }.distinctBy { it.senseId }
        val due = available.filter { it.dueDay != null && it.dueDay <= today }.sortedBy { it.dueDay }
        val new = available.filter { it.status == "NEW" && it.dueDay == null }
        return (due + new).take(count)
    }

    fun learn(state: MemoryState, today: Long): MemoryState {
        if (state.status != "NEW" || state.dueDay != null) return state
        return state.copy(status = "PENDING", dueDay = today + 1, intervalDays = 1)
    }

    // The persisted first answers must be supplied with the original schedule for this round.
    // A wrong meaning can demote immediately while waiting for a confirmed spelling.
    fun settle(original: MemoryState, today: Long, meaningCorrect: Boolean, spellingCorrect: Boolean?): MemoryState {
        if (original.lastReviewDay == today || original.dueDay == null || original.dueDay > today) return original
        val failed = original.copy(status = "PENDING", intervalDays = 1, dueDay = today + 1,
            repetitions = 0, successDays = 0)
        if (spellingCorrect == null) return if (meaningCorrect) original else failed
        val grade = if (meaningCorrect && spellingCorrect) 4 else if (meaningCorrect || spellingCorrect) 2 else 1
        val gap = 5 - grade
        val ease = maxOf(1.3, original.easeFactor + 0.1 - gap * (0.08 + 0.02 * gap))
        if (grade < 3) return failed.copy(easeFactor = ease, lastReviewDay = today)
        val days = original.successDays + 1
        val interval = when (original.repetitions) {
            0 -> 1
            1 -> 6
            else -> ceil(original.intervalDays * original.easeFactor).toInt()
        }
        return original.copy(status = if (days >= 3) "MASTERED" else "PENDING",
            dueDay = today + interval, intervalDays = interval, easeFactor = ease,
            repetitions = original.repetitions + 1, successDays = days, lastReviewDay = today)
    }
}
