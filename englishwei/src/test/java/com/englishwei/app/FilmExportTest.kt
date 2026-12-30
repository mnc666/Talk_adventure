package com.englishwei.app

import com.englishwei.app.data.CaptionCue
import com.englishwei.app.domain.CaptionDisplay
import com.englishwei.app.media.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class FilmExportTest {
    private val english = CaptionCue("film", 0, 20, 240, "A cloud.", "一朵云。")
    private val music = MusicTrack(File("beat.audio"), "sample", 500L)
    private val movie = File("original.mp4")

    @Test fun exportTracksOnlyUseTheLanguagesShownInTheViewer() {
        for (en in listOf(true, false)) for (zh in listOf(true, false)) {
            val display = CaptionDisplay(en, zh)
            val cue = display.exportLines(listOf(english), 1000).singleOrNull()
            assertEquals(en || zh, cue != null)
            assertEquals(if (en) english.english else null, cue?.english)
            assertEquals(if (zh) english.chinese else null, cue?.chinese)
        }
    }

    @Test fun hiddenEnglishIsNotSubstitutedForAMissingTranslation() {
        val source = mutableListOf(english, english.copy(ordinal = 1, startMs = 400,
            endMs = 600, chinese = " "))
        val copy = CaptionDisplay(false, true).exportLines(source, 1000)
        source.clear()
        assertEquals(1, copy.size)
        assertNull(copy.first().english)
        assertEquals("一朵云。", copy.first().chinese)
    }

    @Test fun timestampsAreBoundedSortedAndUnaffectedByThePlaybackCursor() {
        val clips = listOf(english.copy(startMs = 800, endMs = 1600),
            english.copy(startMs = 1200, endMs = 2000), english.copy(startMs = -4))
        val copy = CaptionDisplay(true, true).exportLines(clips, 1000)
        assertEquals(listOf(0L, 800L), copy.map { it.startMs })
        assertEquals(listOf(240L, 1000L), copy.map { it.endMs })
    }

    @Test fun silentMusicDoesNotRequireReencodingTheOriginalAudio() {
        val captions = CaptionDisplay(true, true).exportLines(listOf(english), 1000)
        val plan = FilmExportPlan(movie, 1000, music, 0f, captions)
        assertFalse(plan.mixAudio)
        assertTrue(plan.renderVideo)
        assertTrue(plan.copy(captions = emptyList()).originalOnly)
        assertTrue(plan.copy(gain = .2f).mixAudio)
        assertFalse(plan.copy(track = null, gain = .9f).mixAudio)
    }

    @Test fun originalOnlyBypassesBothCodecsAndDoesNotChangeTheInput() = runBlocking {
        val dir = Files.createTempDirectory("film-export-test").toFile()
        try {
            val original = File(dir, "fixture.mp4").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val plan = FilmExportPlan(original, 1000, null, .2f, emptyList())
            assertEquals(original, prepareMovie(plan, dir) { _, _ -> fail("unexpected conversion") })
            assertArrayEquals(byteArrayOf(1, 2, 3), original.readBytes())
        } finally { dir.deleteRecursively() }
    }

    @Test fun playbackRestartsAtEndAndTheAudioClockKeepsItsOffset() {
        assertEquals(953L, savedPlaybackPosition(953, 2000))
        assertEquals(0L, savedPlaybackPosition(2000, 2000))
        assertEquals(0L, savedPlaybackPosition(-1, 2000))
        assertEquals(25_000L, audioTimestampUs(55_000, 30_000))
        assertEquals(0L, audioTimestampUs(29_000, 30_000))
    }
}
