package com.englishwei.app.domain

internal enum class VideoLens {
    FRONT, BACK;

    val other: VideoLens get() = if (this == FRONT) BACK else FRONT
}

/** The old lens is the only fallback. Never alternate indefinitely on a camera error. */
internal data class LensBinding private constructor(
    val lens: VideoLens,
    val dual: Boolean,
    val fallback: Boolean = false,
    val ready: Boolean = false
) {
    companion object {
        fun initial(front: Boolean, back: Boolean, preferred: VideoLens): LensBinding? = when {
            front && back -> LensBinding(preferred, true)
            front -> LensBinding(VideoLens.FRONT, false)
            back -> LensBinding(VideoLens.BACK, false)
            else -> null
        }
    }

    fun streaming() = copy(ready = true)

    fun switchLens(): LensBinding? =
        if (dual && ready) LensBinding(lens.other, true) else null

    fun recover(): LensBinding? =
        if (dual && !ready && !fallback) LensBinding(lens.other, true, fallback = true) else null
}
