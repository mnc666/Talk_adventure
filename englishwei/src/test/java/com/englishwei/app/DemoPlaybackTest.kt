package com.englishwei.app

import com.englishwei.app.domain.DemoPlayback
import com.englishwei.app.domain.mayAutoRead
import org.junit.Assert.*
import org.junit.Test

class DemoPlaybackTest {
    @Test fun onlySuccessfulCompletionCountsAndOnlyOnce() {
        val playback = DemoPlayback()
        var count = 0
        val id = playback.begin { count++ }
        assertEquals(0, count)
        assertTrue(playback.finish(id, true))
        assertFalse(playback.finish(id, true))
        assertEquals(1, count)
    }

    @Test fun errorsAndTimeoutsNeverCount() {
        val playback = DemoPlayback()
        val id = playback.begin { fail("failed utterance") }
        assertTrue(playback.finish(id, false))
        assertFalse(playback.finish(id, true))
        assertFalse(playback.finish(null, true))
    }

    @Test fun navigatingAwayOrRecordingCancelsTheCallback() {
        val playback = DemoPlayback()
        val id = playback.begin { fail("cancelled utterance") }
        playback.cancel()
        assertFalse(playback.finish(id, true))
        assertFalse(playback.finish(id, false))
    }

    @Test fun staleEventsCannotCompleteOrStopTheNextUtterance() {
        val playback = DemoPlayback()
        var done = false
        val old = playback.begin { fail("replaced") }
        val next = playback.begin { done = true }
        assertNotEquals(old, next)
        assertFalse(playback.finish(old, false))
        assertFalse(playback.finish(old, true))
        assertFalse(done)
        assertTrue(playback.finish(next, true))
        assertTrue(done)
    }

    @Test fun autoReadingRequiresEveryCondition() {
        assertTrue(mayAutoRead(true, false, true, true, false))
        assertFalse(mayAutoRead(false, false, true, true, false))
        assertFalse(mayAutoRead(true, true, true, true, false))
        assertFalse(mayAutoRead(true, false, false, true, false))
        assertFalse(mayAutoRead(true, false, true, false, false))
        assertFalse(mayAutoRead(true, false, true, true, true))
    }
}
