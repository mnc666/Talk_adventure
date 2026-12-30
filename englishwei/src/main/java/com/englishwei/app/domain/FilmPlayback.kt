package com.englishwei.app.domain

import kotlin.math.abs
import kotlin.math.min

/** A short soundtrack loops on the original video's clock, even after a seek. */
internal fun musicPosition(videoMs: Long, trackMs: Long): Long {
    require(trackMs > 0)
    return videoMs.coerceAtLeast(0L) % trackMs
}

internal fun musicDrifted(expectedMs: Long, actualMs: Long, trackMs: Long): Boolean {
    val diff = abs(expectedMs - musicPosition(actualMs, trackMs))
    return min(diff, trackMs - diff) > 160L
}

internal data class CaptionDisplay(val english: Boolean, val chinese: Boolean) {
    val visible get() = english || chinese

    fun lines(en: String, zh: String) = CaptionText(
        en.takeIf { english && it.isNotBlank() },
        zh.takeIf { chinese && it.isNotBlank() }
    )
}

internal data class CaptionText(val english: String?, val chinese: String?) {
    val empty get() = english == null && chinese == null
}
