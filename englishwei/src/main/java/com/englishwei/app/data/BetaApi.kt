package com.englishwei.app.data

import android.content.Context
import com.englishwei.app.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class Access(val binding: String = "", val tester: String = "", val profile: String = "",
                  val revoked: Boolean = false) {
    val active get() = binding.isNotBlank() && !revoked
}
data class DailyQuota(val feature: String, val used: Int, val reserved: Int, val limit: Int, val reset: Long)
class ServiceError(val code: String, val status: Int = 0, val retryAt: Long = 0L) : IOException(code)

fun serverTime(value: String): Long = runCatching {
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).parse(
        value.replace(Regex("[.][0-9]+"), ""))!!.time
}.getOrDefault(0L)

fun recoveryTime(ms: Long): String = if (ms <= 0) "稍后" else
    SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(ms))

fun serviceMessage(e: Throwable, feature: String = ""): String = when (e) {
    is ServiceError -> when (e.code) {
        "LOCAL_ONLY" -> "在线服务已关闭，已保留本机内容。"
        "NO_ENDPOINT" -> "这份安装包尚未接入内测服务，请联系管理员获取已配置的版本。"
        "INVALID_INVITE", "INVITE_EXPIRED" -> "邀请码无效或已过期，请核对或联系管理员重新发放。"
        "INVITE_BOUND" -> "该邀请码已绑定其他设备，请联系管理员换机。"
        "BINDING_REVOKED", "TESTER_DISABLED", "SESSION_REQUIRED", "SESSION_EXPIRED" ->
            "内测资格未激活或已重置，请联系管理员获取新邀请码。"
        "DAILY_QUOTA_EXCEEDED" -> when (feature) {
            "ASR", "TRANSLATE" -> "等待字幕额度恢复 · " + recoveryTime(e.retryAt) + " 后自动继续"
            "ASSESS" -> "今日评分额度已用完 · " + recoveryTime(e.retryAt) + " 后自动补评"
            else -> "今日识图额度已用完。圈选图已保存，请在 " + recoveryTime(e.retryAt) + " 后点重新识图。"
        }
        "RATE_LIMITED" -> "请求较多，请稍后重试。"
        "UNCLEAR", "BAD_IMAGE" -> "看不清圈内物体，请重新拍摄并圈选。"
        "ASSESS_NOT_CONFIGURED" -> "发音评测服务尚未配置。录音已保存在本机，可以继续练习，服务开通后请手动提交评测。"
        "INVALID_AUDIO" -> "录音无效，请补录。"
        "CONSENT_REQUIRED", "CONSENT_REVOKED", "CANCELLED" -> "字幕授权已失效，请检查本条视频的授权。"
        "NO_USABLE_CUES" -> "没有与这条视频时间匹配的字幕，原视频仍可正常播放。"
        "REVISION_LIMIT" -> "本行重译次数已达上限，可以直接编辑中文。"
        "STALE_REVISION" -> "字幕已更新，请查看最新版本。"
        "RESULT_EXPIRED", "JOB_EXPIRED" -> "服务端临时结果已过期，请重新练习。"
        "PROCESSING" -> "服务正在处理这张照片，稍后点重新识图查看结果。"
        "UNKNOWN" -> "服务正在核对上次请求，请稍后查看。"
        else -> "内测服务暂不可用，请稍后再试。"
    }
    is javax.net.ssl.SSLException -> "无法安全连接内测服务，请检查网络和手机时间。"
    is IOException -> "暂时无法连接内测服务，请检查网络。"
    else -> "本次操作未完成，请重试。"
}

internal fun JSONObject.body() = toString().toRequestBody("application/json; charset=utf-8".toMediaType())

@Singleton
class BetaApi @Inject constructor(@ApplicationContext context: Context) {
    private val vault = SessionVault(context.noBackupFilesDir)
    private val url = BuildConfig.SERVICE_URL
    private val prefs = context.getSharedPreferences("online-service", Context.MODE_PRIVATE)
    private val permission = OnlinePermission(url, prefs.getString("grant", null))
    val grants = permission.grants
    private val lock = Mutex()
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS).callTimeout(190, TimeUnit.SECONDS).build()
    private val file = runCatching { if (vault.configured()) JSONObject(vault.read()) else JSONObject() }
        .getOrElse {
            // A damaged vault must not silently associate the first tester's history with someone else.
            JSONObject().put("revoked", true).put("profile", "locked").put("firstTester", "unavailable")
        }
    private val mutable = MutableStateFlow(state())
    val access = mutable.asStateFlow()
    val configured get() = url.isNotBlank()
    @Volatile private var token = file.optString("token")

    suspend fun setOnline(enabled: Boolean) = withContext(Dispatchers.IO) {
        permission.change(enabled, { grant ->
            if (!prefs.edit().putString("grant", grant).commit()) throw IOException("Cannot save choice")
        }, http.dispatcher::cancelAll)
    }

    private fun state() = Access(file.optString("bindingId"), file.optString("testerId"),
        file.optString("profile"), file.optBoolean("revoked") || file.optString("origin", url) != url)

    private fun credentials(): JSONObject {
        if (!file.has("installSecret") || file.optString("secretOrigin", url) != url) {
            val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            file.put("secretOrigin", url).put("installationId", UUID.randomUUID().toString())
                .put("installSecret", android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP))
            vault.save(file.toString())
        }
        return JSONObject().put("installationId", file.getString("installationId"))
            .put("installSecret", file.getString("installSecret"))
    }

    suspend fun activate(code: String, grant: String? = grants.value) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!configured) throw ServiceError("NO_ENDPOINT")
            permission.checkGrant(grant)
            val reply = call(grant, "v1/beta/activate", credentials().put("code", code.trim()).body())
            val tester = UUID.fromString(reply.getString("testerId")).toString()
            val binding = UUID.fromString(reply.getString("bindingId")).toString()
            val first = file.optString("firstTester", tester)
            val next = JSONObject(file.toString()).put("firstTester", first)
                .put("profile", if (tester == first) "" else tester)
                .put("origin", url).put("revoked", false).put("testerId", tester)
                .put("bindingId", binding).put("token", reply.getString("token"))
            vault.save(next.toString())
            http.dispatcher.cancelAll()
            next.keys().forEach { file.put(it, next.get(it)) }
            token = reply.getString("token")
            mutable.value = state()
        }
    }

    private fun requireBinding(binding: String) {
        if (!access.value.active || binding != access.value.binding) throw ServiceError("BINDING_REVOKED", 401)
    }

    private suspend fun renew(binding: String, used: String, expired: Boolean, grant: String?) = lock.withLock {
        permission.checkGrant(grant)
        requireBinding(binding)
        if (token != used) return@withLock
        try {
            if (!expired) throw ServiceError("BINDING_REVOKED", 401)
            val reply = call(grant, "v1/beta/refresh", credentials().put("bindingId", binding).body())
            if (reply.getString("bindingId") != binding) throw ServiceError("BINDING_REVOKED", 401)
            token = reply.getString("token")
            vault.save(file.put("token", token).toString())
        } catch (e: ServiceError) {
            if (e.status == 401) {
                file.put("revoked", true).remove("token")
                mutable.value = state()
                token = ""
                vault.save(file.toString())
            }
            throw e
        }
    }

    suspend fun send(binding: String, path: String, body: RequestBody? = null, delete: Boolean = false,
                     grant: String? = grants.value, valid: suspend () -> Boolean = { true }): JSONObject {
        permission.checkGrant(grant)
        repeat(2) { n ->
            val used = token
            requireBinding(binding)
            if (!valid()) throw CancellationException("Superseded")
            requireBinding(binding)
            try {
                val result = call(grant, path, body, used, delete)
                requireBinding(binding)
                return result
            } catch (e: ServiceError) {
                if (e.status != 401 || n > 0) throw e
                renew(binding, used, e.code == "SESSION_EXPIRED", grant)
            }
        }
        throw ServiceError("SESSION_REQUIRED")
    }

    suspend fun quotas() = withContext(Dispatchers.IO) {
        val array = send(access.value.binding, "v1/me").getJSONArray("quotas")
        List(array.length()) { i ->
            val row = array.getJSONObject(i)
            DailyQuota(row.getString("feature"), row.getInt("used"), row.getInt("reserved"),
                row.getInt("limit"), serverTime(row.getString("resetAt")))
        }
    }

    private suspend fun call(grant: String?, path: String, data: RequestBody?, bearer: String? = null,
                             delete: Boolean = false): JSONObject {
        if (!configured) throw ServiceError("NO_ENDPOINT")
        require(path.startsWith("v1/") && !path.contains(".."))
        val request = Request.Builder().url(url + path).apply {
            if (bearer != null) header("Authorization", "Bearer " + bearer)
            if (delete) delete() else if (data != null) post(data)
        }.build()
        val call = http.newCall(request)
        val response = suspendCancellableCoroutine<Result<JSONObject>> { result ->
            result.invokeOnCancellation { call.cancel() }
            val callback = object : Callback {
                override fun onFailure(call: Call, e: IOException) = result.resume(Result.failure(e))
                override fun onResponse(call: Call, response: Response) {
                    val reply = runCatching {
                        response.use {
                            if (it.code == 204) return@use JSONObject()
                            val raw = it.body?.source() ?: throw IOException()
                            if (raw.request(1024L * 1024 + 1)) throw IOException()
                            val json = runCatching { JSONObject(raw.readUtf8()) }.getOrElse { JSONObject() }
                            if (!it.isSuccessful) {
                                val next = serverTime(json.optString("resetAt"))
                                val wait = it.header("Retry-After")?.toLongOrNull()?.coerceIn(1L, 86400L)
                                throw ServiceError(json.optString("error"), it.code,
                                    if (next > 0) next else wait?.let { delay ->
                                        System.currentTimeMillis() + delay * 1000L } ?: 0)
                            }
                            json
                        }
                    }
                    result.resume(reply)
                }
            }
            permission.dispatch(grant) { call.enqueue(callback) }
        }
        permission.checkGrant(grant)
        return response.getOrThrow()
    }
}
