package com.englishwei.app.data

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.englishwei.app.R
import com.englishwei.app.domain.*
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import okio.ByteString.Companion.toByteString
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Streaming
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import javax.inject.Inject

const val ARK_MODEL = "doubao-seed-evolving"
const val ARK_BASE = "https://ark.cn-beijing.volces.com/api/v3/"

interface VisionApi {
    @Streaming
    @POST("responses")
    suspend fun generate(@Header("Authorization") bearer: String, @Body request: RequestBody): Response<ResponseBody>
}

// Separate from the audio gateway. Never forward the phone's token on a redirect.
fun arkApi(builder: OkHttpClient.Builder = OkHttpClient.Builder()): VisionApi {
    val client = builder.connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(80, TimeUnit.SECONDS).callTimeout(95, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false).followRedirects(false).followSslRedirects(false).build()
    return Retrofit.Builder().baseUrl(ARK_BASE).client(client).build().create(VisionApi::class.java)
}

fun Resources.photoPrompt(level: Level): String {
    fun read(id: Int) = openRawResource(id).bufferedReader(Charsets.UTF_8).use { it.readText().trim() }
    val rules = when (level) {
        Level.BASIC -> R.raw.vision_basic
        Level.INTERMEDIATE -> R.raw.vision_intermediate
        Level.ADVANCED -> R.raw.vision_advanced
    }
    return listOf(read(R.raw.vision_task), read(R.raw.vision_format),
        "本次英文写作要求\n" + read(rules), read(R.raw.vision_partial_view)).joinToString("\n\n")
}

private fun requestBody(jpeg: ByteArray, prompt: String): RequestBody {
    val parts = JsonArray().apply {
        add(JsonObject().apply {
            addProperty("type", "input_image")
            addProperty("image_url", "data:image/jpeg;base64," + jpeg.toByteString().base64())
        })
        add(JsonObject().apply {
            addProperty("type", "input_text")
            addProperty("text", prompt)
        })
    }
    val data = JsonObject().apply {
        addProperty("model", ARK_MODEL)
        addProperty("store", false)
        addProperty("max_output_tokens", 4500)
        add("thinking", JsonObject().apply { addProperty("type", "disabled") })
        add("input", JsonArray().apply {
            add(JsonObject().apply { addProperty("role", "user"); add("content", parts) })
        })
    }
    return data.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
}

private fun failure(code: Int) = VisionFailure(when (code) {
    401 -> "方舟 API Key 无效或已过期，请在「豆包识图」中更换。"
    403, 404 -> "方舟拒绝访问模型，请确认此密钥所属项目已开通 $ARK_MODEL。"
    400, 422 -> "豆包未接受本次图片或请求，请检查模型权限或重新圈选。"
    413 -> "图片过大，请缩小圈选范围后再试。"
    429 -> "已达方舟调用频率或额度限制，请稍后重试或检查可用额度。"
    408, 504 -> "豆包响应超时，请稍后重试。"
    in 500..599 -> "豆包暂时不可用，请稍后重试。"
    else -> "方舟识图请求失败（$code），请检查手机网络和模型权限。"
})

fun visionMessage(e: Exception): String = when (e) {
    is VisionFailure -> e.explanation
    is SocketTimeoutException -> "豆包识图超时，请检查网络后重试。"
    is javax.net.ssl.SSLException -> "无法与方舟建立安全连接，请检查手机时间和网络。"
    is IOException -> "手机无法连接火山方舟，请检查 Wi-Fi 或移动网络后重试。"
    else -> "本次识图未完成，请检查图片和本机存储后再试。"
}

suspend fun VisionApi.recognize(token: String, jpeg: ByteArray, prompt: String, level: Level): Description {
    require(validArkToken(token) && jpeg.size in 1..5_000_000)
    currentCoroutineContext().ensureActive()
    val response = generate("Bearer $token", requestBody(jpeg, prompt))
    if (!response.isSuccessful) {
        response.errorBody()?.close()
        throw failure(response.code())
    }
    val text = response.body()?.use {
        val source = it.source()
        if (source.request(512L * 1024 + 1)) throw VisionFailure("豆包返回内容过长，请重试。")
        source.readUtf8()
    } ?: throw VisionFailure("豆包没有返回描述，请重试。")
    currentCoroutineContext().ensureActive()
    return decodeArkResponse(text, level)
}

class DescribeScene @Inject constructor(
    @ApplicationContext private val context: Context, private val api: VisionApi,
    private val store: Store, private val keys: ArkKeyStore
) {
    private suspend fun describe(jpeg: ByteArray, level: Level) =
        api.recognize(keys.read(), jpeg, context.resources.photoPrompt(level), level)

    suspend operator fun invoke(id: String, crop: File) {
        val scene = requireNotNull(store.get(id))
        if (scene.step != Step.REQUEST) return
        if (!crop.isFile || crop.length() !in 1..5_000_000)
            throw VisionFailure("本机圈选图不可用，请重新拍摄。")
        val result = describe(crop.readBytes(), scene.level)
        currentCoroutineContext().ensureActive()
        store.applyDescription(id, result)
    }

    // An explicit connectivity test never touches the camera, history or user's photos.
    suspend fun test(): Description {
        val bitmap = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
        val jpeg = try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            canvas.drawCircle(160f, 160f, 112f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.RED })
            ByteArrayOutputStream().use { bytes ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, bytes))
                bytes.toByteArray()
            }
        } finally { bitmap.recycle() }
        return describe(jpeg, Level.BASIC)
    }
}
