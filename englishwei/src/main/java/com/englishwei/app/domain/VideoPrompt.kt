package com.englishwei.app.domain

/** Only the on-screen prompt is filtered. The source passage and video captions stay intact. */
internal class VideoPrompt(english: String, chinese: String, showEnglish: Boolean, showChinese: Boolean) {
    val english = english.takeIf { showEnglish && it.isNotBlank() }
    val chinese = chinese.takeIf { showChinese && it.isNotBlank() }
    val visible = this.english != null || this.chinese != null

    fun autoScroll(recording: Boolean, switching: Boolean, speed: Float) =
        visible && recording && !switching && speed >= 1f
}
