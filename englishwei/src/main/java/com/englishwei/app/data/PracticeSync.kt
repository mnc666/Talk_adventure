package com.englishwei.app.data

import android.content.Context
import android.util.Base64
import androidx.room.withTransaction
import androidx.work.*
import com.englishwei.app.BuildConfig
import com.englishwei.app.domain.sentences
import com.englishwei.app.media.*
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface JobAccess { fun sync(): PracticeSync }

class PracticeWorker(context: Context, args: WorkerParameters) : CoroutineWorker(context, args) {
    override suspend fun doWork(): Result {
        val sync = EntryPointAccessors.fromApplication(applicationContext, JobAccess::class.java).sync()
        val id = inputData.getString("id") ?: return Result.failure()
        return if (sync.process(id)) Result.retry() else Result.success()
    }
}

private class Rejected(val reason: String) : Exception()

@Singleton
class PracticeSync @Inject constructor(
    @ApplicationContext private val context: Context, val training: Training, val videos: Videos
) {
    private val dao = training.dao
    private val db = training.db
    private val client = OkHttpClient.Builder().followRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(8, TimeUnit.SECONDS).readTimeout(175, TimeUnit.SECONDS)
        .callTimeout(185, TimeUnit.SECONDS).build()
    private val manager get() = WorkManager.getInstance(context)

    suspend fun schedule() {
        for (job in dao.queue()) {
            val task = OneTimeWorkRequestBuilder<PracticeWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(workDataOf("id" to job.id)).addTag("scene:" + job.owner)
                .setBackoffCriteria(BackoffPolicy.LINEAR, 12, TimeUnit.SECONDS).build()
            manager.enqueueUniqueWork("practice:" + job.id, ExistingWorkPolicy.KEEP, task)
        }
    }

    suspend fun consent(id: String, allow: Boolean) {
        videos.consent(id, allow)
        if (allow) schedule() else manager.cancelAllWorkByTag("scene:$id")
    }

    suspend fun retry(jobId: String) {
        db.withTransaction {
            val job = dao.job(jobId) ?: return@withTransaction
            if (job.state != "BLOCKED") return@withTransaction
            dao.update(job.copy(state = "QUEUED", retryCount = 0, reason = ""))
            if (job.type == "ASSESS") dao.attempt(job.targetId)?.let { dao.update(it.copy(status = "PENDING")) }
        }
        schedule()
    }

    suspend fun cleanup() = withContext(Dispatchers.IO) {
        val dir = context.audioFile("unused").parentFile ?: return@withContext
        val existing = dir.listFiles().orEmpty()
        val used = db.store().paths().toSet()
        existing.filter { it.extension == "wav" && "audio/" + it.name !in used &&
            System.currentTimeMillis() - it.lastModified() > 60000L }.forEach { it.delete() }
    }

    private suspend fun request(job: PendingJob, path: String, body: JSONObject): JSONObject {
        body.put("requestId", job.id).put("revision", job.revision)
        val request = Request.Builder().url(BuildConfig.SERVICE_URL + path)
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        val call = client.newCall(request)
        currentCoroutineContext().ensureActive()
        if (dao.job(job.id) != job) throw CancellationException()
        if (job.type == "ASR" || job.type == "TRANSLATE") {
            if (dao.video(job.owner)?.consentAt == null) throw CancellationException()
        }
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: IOException) {
                    continuation.resumeWith(Result.failure(e))
                }
                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    continuation.resumeWith(runCatching {
                        response.use {
                            val json = JSONObject(requireNotNull(it.body).string())
                            if (it.code == 503 || it.code == 403) throw Rejected("请检查讯飞服务权限和密钥 · " + json.optString("error"))
                            if (it.code == 422 && job.type == "ASSESS")
                                return@use JSONObject().put("status", "INVALID").put("detail", "无有效录音，请补录")
                            if (it.code in listOf(400, 413, 415, 422))
                                throw Rejected("音频或内容无效 · " + json.optString("error"))
                            if (!it.isSuccessful) throw IOException("HTTP " + it.code)
                            json
                        }
                    })
                }
            })
        }
    }

    private suspend fun assessment(job: PendingJob) {
        val a = requireNotNull(dao.attempt(job.targetId))
        val scene = requireNotNull(db.store().get(a.explorationId))
        val text = when (a.targetType) {
            "PASSAGE" -> scene.english
            "SENTENCE" -> sentences(scene.english, scene.chinese)[a.sentenceIndex].en
            else -> dao.cards(scene.id).first { it.item.id == a.sceneItemId }.item.surface
        }
        val file = context.audioFile(requireNotNull(a.audioId))
        if (!file.exists() || file.length() <= 44) {
            training.assessed(job, true, null, "本机录音缺失，请补录")
            return
        }
        val reply = request(job, "v1/pronunciation/assess", JSONObject()
            .put("targetType", a.targetType).put("english", text)
            .put("audio", Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)))
        val invalid = reply.getString("status") == "INVALID"
        check(invalid || reply.getString("status") == "READY")
        val detail = buildString {
            append(reply.optString("detail"))
            val words = reply.optJSONArray("words")
            if (words != null && words.length() > 1) {
                append("\n")
                for (i in 0 until words.length()) {
                    val word = words.getJSONObject(i)
                    if (!word.isNull("score")) append(word.getString("text") + " " + word.getDouble("score").toInt() + "  ")
                }
            }
        }
        training.assessed(job, invalid, if (invalid) null else reply.getInt("score"), detail)
    }

    private suspend fun translate(job: PendingJob) {
        val i = job.targetId.substringAfterLast('/').toInt()
        val text = if (job.type == "LINE") {
            val scene = requireNotNull(db.store().get(job.owner))
            sentences(scene.english, scene.chinese)[i].en
        } else dao.cues(job.owner)[i].english
        val reply = request(job, "v1/captions/translate",
            JSONObject().put("english", text).put("lineId", job.targetId))
        val zh = reply.getString("chinese").also { require(it.isNotBlank()) }
        if (job.type == "LINE") db.withTransaction {
            if (dao.job(job.id) == job) {
                dao.put(LineTranslation(job.owner, i, zh))
                dao.finish(job.id)
            }
        } else videos.translated(job, zh)
    }

    private suspend fun transcribe(job: PendingJob): Boolean {
        val video = requireNotNull(dao.video(job.owner))
        if (video.consentAt == null || video.revision != job.revision) return false
        val body = JSONObject()
        val offset: Long
        if (job.orderId.isEmpty()) {
            val track = extractSound(context.videoFile(video.mediaId))
            offset = track.offsetMs
            body.put("audio", Base64.encodeToString(track.bytes, Base64.NO_WRAP))
        } else {
            val parts = job.orderId.split('|')
            body.put("orderId", parts[0]).put("nonce", parts[1])
            offset = parts[2].toLong()
        }
        val reply = request(job, "v1/captions/transcribe", body)
        if (reply.getString("status") == "PROCESSING") {
            val ticket = reply.getString("orderId") + "|" + reply.getString("nonce") + "|" + offset
            db.withTransaction {
                if (dao.job(job.id) == job) dao.update(job.copy(orderId = ticket, retryCount = job.retryCount + 1))
            }
            return true
        }
        val array = reply.getJSONArray("cues")
        val rows = mutableListOf<CaptionCue>()
        for (i in 0 until array.length()) {
            val row = array.getJSONObject(i)
            val start = maxOf(rows.lastOrNull()?.endMs ?: 0L, row.getLong("startMs") + offset)
            val end = minOf(video.durationMs, row.getLong("endMs") + offset)
            if (end > start) rows.add(CaptionCue(video.id, rows.size, start, end, row.getString("english")))
        }
        videos.applyCues(job, rows)
        schedule()
        return false
    }

    suspend fun process(id: String): Boolean = withContext(Dispatchers.IO) {
        val job = dao.job(id)?.takeIf { it.state == "QUEUED" } ?: return@withContext false
        try {
            if (job.retryCount >= 10) throw Rejected("处理时间过长，请稍后继续。")
            when (job.type) {
                "ASSESS" -> assessment(job)
                "ASR" -> return@withContext transcribe(job)
                else -> translate(job)
            }
            false
        } catch (e: CancellationException) {
            if (!isActive) throw e
            false
        } catch (e: Exception) {
            val again = e !is Rejected && job.retryCount < 5
            db.withTransaction {
                if (dao.job(id) != job) return@withTransaction
                val message = (e as? Rejected)?.reason ?: "服务未连接或响应超时"
                dao.update(job.copy(state = if (again) "QUEUED" else "BLOCKED",
                    retryCount = job.retryCount + 1, reason = message))
                if (!again && job.type == "ASSESS") dao.attempt(job.targetId)?.let {
                    dao.update(it.copy(status = "BLOCKED", detail = message))
                }
            }
            again
        }
    }
}
