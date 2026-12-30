package com.englishwei.app.domain

/** Only the current utterance may deliver completion, even when the same word is replayed. */
internal class DemoPlayback {
    private var sequence = 0L
    private var active: String? = null
    private var onPlayed: (() -> Unit)? = null

    fun begin(played: () -> Unit): String {
        val id = "demo-${++sequence}"
        active = id
        onPlayed = played
        return id
    }

    fun finish(id: String?, success: Boolean): Boolean {
        if (id == null || id != active) return false
        val played = onPlayed
        cancel()
        if (success) played?.invoke()
        return true
    }

    fun cancel() {
        active = null
        onPlayed = null
    }
}

internal fun mayAutoRead(enabled: Boolean, demonstrated: Boolean, ready: Boolean,
                         foreground: Boolean, occupied: Boolean): Boolean =
    enabled && !demonstrated && ready && foreground && !occupied
