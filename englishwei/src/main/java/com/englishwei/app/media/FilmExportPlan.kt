package com.englishwei.app.media

import com.englishwei.app.data.CaptionCue
import com.englishwei.app.domain.CaptionDisplay
import java.io.File

internal data class ExportCaption(
    val startMs: Long, val endMs: Long, val english: String?, val chinese: String?
)

/** An immutable snapshot of what the viewer chose. A late translation cannot change a running export. */
internal data class FilmExportPlan(
    val source: File,
    val durationMs: Long,
    val track: MusicTrack?,
    val gain: Float,
    val captions: List<ExportCaption>
) {
    init {
        require(durationMs > 0 && durationMs <= Long.MAX_VALUE / 1000 && gain in 0f..1f)
    }

    val mixAudio get() = track != null && gain > 0f
    val renderVideo get() = captions.isNotEmpty()
    val originalOnly get() = !mixAudio && !renderVideo
}

internal fun CaptionDisplay.exportLines(rows: List<CaptionCue>, durationMs: Long): List<ExportCaption> =
    rows.mapNotNull { row ->
        val text = lines(row.english, row.chinese)
        val from = row.startMs.coerceAtLeast(0)
        val to = row.endMs.coerceAtMost(durationMs)
        if (text.empty || from >= to) null else ExportCaption(from, to, text.english, text.chinese)
    }.sortedBy { it.startMs }

internal fun savedPlaybackPosition(position: Long, duration: Long): Long =
    if (position in 0 until duration) position else 0L

/** Keep the original delay between the first video frame and first microphone sample. */
internal fun audioTimestampUs(audioPts: Long, videoStart: Long): Long =
    (audioPts - videoStart).coerceAtLeast(0L)
