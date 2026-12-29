package com.englishwei.app.data

import com.englishwei.app.domain.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import javax.inject.Inject

fun visionMessage(e: Exception) = if (e is VisionFailure) e.explanation else serviceMessage(e, "VISION")

internal fun cropRequest(id: String, level: Level, jpeg: ByteArray): MultipartBody {
    require(jpeg.size in 1..5_000_000)
    return MultipartBody.Builder().setType(MultipartBody.FORM)
        .addFormDataPart("clientRequestId", id)
        .addFormDataPart("level", level.name)
        .addFormDataPart("image", "crop.jpg", jpeg.toRequestBody("image/jpeg".toMediaType())).build()
}

class DescribeScene @Inject constructor(
    private val api: BetaApi, private val profile: LearningProfile, private val store: Store
) {
    // Only an explicit local confirmation/retry calls this method. No background photo queue.
    suspend operator fun invoke(id: String, crop: File) {
        val scene = requireNotNull(store.get(id))
        if (scene.step != Step.REQUEST) return
        if (!crop.isFile || crop.length() !in 1..5_000_000)
            throw VisionFailure("本机圈选图不可用，请重新拍摄。")
        val data = api.send(profile.binding, "v1/explorations/describe",
            cropRequest(id, scene.level, crop.readBytes()))
        when (data.optString("status")) {
            "PROCESSING" -> throw ServiceError("PROCESSING")
            "UNKNOWN" -> throw ServiceError("UNKNOWN")
        }
        val text = decodeDescription(data.toString(), scene.level)
        currentCoroutineContext().ensureActive()
        if (api.access.value.binding == profile.binding && api.access.value.active)
            store.applyDescription(id, text)
    }
}
