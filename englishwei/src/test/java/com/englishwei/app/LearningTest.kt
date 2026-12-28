package com.englishwei.app

import com.englishwei.app.data.MemoryState
import com.englishwei.app.domain.*
import com.englishwei.app.domain.ReviewScheduler.learn
import com.englishwei.app.domain.ReviewScheduler.queue
import com.englishwei.app.domain.ReviewScheduler.settle
import org.junit.Assert.*
import org.junit.Test

class LearningTest {
    @Test fun threeDueDaysAndFirstSpellingFailure() {
        var state = learn(MemoryState("cup"), 0)
        for ((day, next) in listOf(1L to 2L, 2L to 8L, 8L to 23L)) {
            assertEquals(day, state.dueDay)
            state = settle(state, day, true, true)
            assertEquals(next, state.dueDay)
            assertEquals(if (day == 8L) "MASTERED" else "PENDING", state.status)
        }
        assertEquals(2.5, state.easeFactor, 0.00001)
        val failed = settle(state, 23, true, false)
        assertEquals("PENDING", failed.status)
        assertEquals(0, failed.successDays)
        assertEquals(24L, failed.dueDay)
        assertEquals(failed, settle(failed, 23, true, true))
        val immediate = settle(state, 23, false, null)
        assertEquals("PENDING", immediate.status)
        assertEquals(24L, immediate.dueDay)
        assertEquals(state.easeFactor, immediate.easeFactor, 0.0001)
        assertTrue(settle(state, 23, false, false).easeFactor < failed.easeFactor)
    }

    @Test fun noEarlyOrRepeatedCredit() {
        val scheduled = learn(MemoryState("bank"), 15)
        assertEquals(scheduled, settle(scheduled, 15, true, true))
        val first = settle(scheduled, 16, true, true)
        assertEquals(1, first.successDays)
        repeat(3) { assertEquals(first, settle(first, 16, true, true)) }
        assertEquals(first, learn(first, 16))
    }

    @Test fun dueBeforeNewNeverAdvanceFuture() {
        val new = List(5) { MemoryState("new-$it") }
        val due = List(8) { learn(MemoryState("due-$it"), 0) }
        val future = List(40) { learn(MemoryState("future-$it"), 2) }
        assertEquals(due + new, queue(new + future + due, 1, 20))
        assertEquals(due.take(3), queue(due + due, 1, 3))
    }

    @Test fun spellingFeedback() {
        assertNull(spelling("cup", "   "))
        assertTrue(spelling("It's ice-cold", " IT’S   ice-cold ")!!.correct)
        assertEquals(Correction(1, Edit.MISSING, null, 'u'), spelling("cup", "cp")!!.corrections.single())
        assertEquals(67, spelling("cup", "cap")!!.score)
        assertEquals(Edit.REPLACE, spelling("cup", "cap")!!.corrections.single().edit)
        assertEquals(Edit.EXTRA, spelling("cup", "cups")!!.corrections.single().edit)
        assertFalse(spelling("ice-cold", "ice cold")!!.correct)
    }
}
