package com.englishwei.app.data

import android.content.Context
import android.util.Base64
import androidx.room.withTransaction
import androidx.work.*
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.englishwei.app.domain.PracticeRetry
import com.englishwei.app.domain.PronunciationFeedback
import com.englishwei.app.domain.CaptionTimeline
import com.englishwei.app.domain.practiceWordText
import com.englishwei.app.domain.sentences
import com.englishwei.app.media.extractSound
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@EntryPoint
@InstallIn(SingletonComponent::class)
interface JobAccess { fun sync(): PracticeSync }

class PracticeWorker(context: Context, args: WorkerParameters) : CoroutineWorker(context, args) {
    override suspend fun doWork(): Result {
        val sync = EntryPointAccessors.fromApplication(applicationContext, JobAccess::class.java).sync()
        val id = inputData.getString("id") ?: return Result.failure()
        val grant = inputData.getString("grant") ?: return Result.success()
        if (!sync.matches(inputData.getString("binding"), grant)) return Result.success()
        return try {
            if (sync.process(id, grant)) Result.success() else Result.retry()
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { if (runAttemptCount < 4) Result.retry() else Result.failure() }
    }
}

class PracticeSync @Inject constructor(
    @ApplicationContext private val context: Context, val training: Training, val videos: Videos,
    private val api: BetaApi, private val profile: LearningProfile
) {
    private val dao = training.dao
    private val db = training.db
    private val manager get() = WorkManager.getInstance(context)
    private val binding = profile.binding
    val online get() = matches(binding)

    suspend fun setOnline(enabled: Boolean) {
        val old = api.grants.value
        api.setOnline(enabled)
        if (!enabled && old != null) manager.cancelAllWorkByTag("grant:$old")
        if (enabled) schedule()
    }

    fun matches(id: String?, grant: String? = api.grants.value) =
        grant != null && grant == api.grants.value && !id.isNullOrEmpty() && id == binding &&
        api.access.value.active && api.access.value.binding == id

    private fun enqueue(job: PendingJob) {
        val grant = api.grants.value ?: return
        if (!matches(job.bindingId, grant) || job.state != "QUEUED") return
        val delay = (job.nextEligibleAt - System.currentTimeMillis()).coerceAtLeast(0L)
        val task = OneTimeWorkRequestBuilder<PracticeWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("id" to job.id, "binding" to binding, "grant" to grant))
            .addTag("grant:$grant")
            .addTag("binding:$binding").addTag(if (job.type == "REVOKE") "withdraw" else "scene:" + job.owner)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS).build()
        // Use a new work name for the next deadline, so finishing this worker cannot cancel its successor.
        val name = "practice:$grant:" + job.id + ":" + job.nextEligibleAt
        manager.enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, task)
    }

    suspend fun schedule() {
        if (!matches(binding)) return
        // Never attach a legacy recording, an order nonce or another installation's work to this session.
        db.withTransaction {
            dao.foreignQueue(binding).forEach { old ->
                val reason = "这条记录来自旧绑定，已停止上传。请重新录音或授权。"
                dao.update(old.copy(state = "PAUSED", reason = reason, orderId = "", remoteId = ""))
                if (old.type == "ASSESS") dao.attempt(old.targetId)?.let {
                    dao.update(it.copy(status = "BLOCKED", detail = reason))
                }
                if (old.type == "ASR" || old.type == "TRANSLATE") dao.video(old.owner)?.let {
                    dao.update(it.copy(consentAt = null, captionState = "LOCAL"))
                }
            }
        }
        dao.queue().forEach(::enqueue)
    }

    suspend fun consent(id: String, allow: Boolean) {
        if (allow && !matches(binding)) throw ServiceError("SESSION_REQUIRED")
        videos.consent(id, allow)
        if (!allow) manager.cancelAllWorkByTag("scene:$id")
        schedule()
    }

    suspend fun retry(jobId: String) {
        db.withTransaction {
            val job = dao.job(jobId) ?: return@withTransaction
            if (job.state != "BLOCKED" || !matches(job.bindingId)) return@withTransaction
            // A positive deadline marks even manual resubmission as recovery of an existing request.
            dao.update(job.copy(state = "QUEUED", retryCount = 0, reason = "", nextEligibleAt = System.currentTimeMillis()))
            if (job.type == "ASSESS") dao.attempt(job.targetId)?.let {
                dao.update(it.copy(status = "PENDING", detail = ""))
            }
        }
        schedule()
    }

    suspend fun cleanup() = withContext(Dispatchers.IO) {
        val dir = File(profile.directory, "audio")
        val existing = dir.listFiles().orEmpty()
        val used = db.store().paths().toSet()
        existing.filter { it.extension == "wav" && "audio/" + it.name !in used &&
            System.currentTimeMillis() - it.lastModified() > 60000L }.forEach { it.delete() }
    }

    private suspend fun current(job: PendingJob, grant: String): Boolean {
        if (!matches(job.bindingId, grant) || dao.job(job.id) != job) return false
        return when (job.type) {
            "ASR", "TRANSLATE" -> {
                val v = dao.video(job.owner) ?: return false
                v.consentAt != null && v.revision == job.consentVersion &&
                    (job.type == "ASR" || dao.cues(job.owner).getOrNull(job.targetId.substringAfterLast('/').toInt())
                        ?.revision == job.revision)
            }
            "ASSESS" -> dao.attempt(job.targetId)?.active == true
            else -> true
        }
    }

    private suspend fun submit(initial: PendingJob, grant: String, prepared: (PendingJob) -> Unit): JSONObject {
        var job = initial
        val path: String
        val data = JSONObject().put("requestId", job.id).put("revision", job.revision)
        if (job.type == "REVOKE") {
            val video = UUID.fromString(job.owner)
            return api.send(binding, "v1/jobs/$video?videoId=$video&consentVersion=" + job.consentVersion,
                delete = true, grant = grant) { current(job, grant) }
        }
        if (job.remoteId.isNotBlank())
            return api.send(binding, "v1/jobs/" + UUID.fromString(job.remoteId), grant = grant) { current(job, grant) }
        if (PracticeRetry.shouldLookUp(job.type, job.nextEligibleAt, job.retryCount)) {
            // No audio or text is read if the previous result can be recovered.
            try {
                val route = "v1/jobs/by-request/" + job.type + "/" + UUID.fromString(job.id)
                return api.send(binding, route, grant = grant) { current(job, grant) }
            } catch (e: ServiceError) {
                if (!PracticeRetry.maySubmitAfterLookup(e.status, e.code)) throw e
            }
        }
        if (job.type in setOf("ASR", "TRANSLATE"))
            data.put("videoId", job.owner).put("consentVersion", job.consentVersion)
        when (job.type) {
            "ASSESS" -> {
                path = "v1/pronunciation/assess"
                val a = requireNotNull(dao.attempt(job.targetId))
                val scene = requireNotNull(db.store().get(a.explorationId))
                val text = when {
                    a.targetType == "PASSAGE" -> scene.english
                    a.targetType == "SENTENCE" -> sentences(scene.english, scene.chinese)[a.sentenceIndex].en
                    a.targetType == "WORD" && a.sceneItemId == null ->
                        practiceWordText(scene.id, scene.english, a.targetId)
                    else -> dao.cards(scene.id).first { it.item.id == a.sceneItemId }.item.surface
                }
                val file = File(profile.directory, "audio/" + requireNotNull(a.audioId) + ".wav")
                if (file.length() <= 44) throw ServiceError("INVALID_AUDIO", 422)
                data.put("targetType", a.targetType).put("english", text)
                    .put("audio", Base64.encodeToString(file.readBytes(), Base64.NO_WRAP))
            }
            "ASR" -> {
                path = "v1/captions/transcribe"
                val video = requireNotNull(dao.video(job.owner))
                if (!current(job, grant)) throw CancellationException()
                val track = extractSound(File(profile.directory, "videos/" + video.mediaId + ".mp4"))
                if (track.offsetMs != job.audioOffsetMs) {
                    // Save the track origin before dispatch, including across a phone restart.
                    val saved = job.copy(audioOffsetMs = track.offsetMs)
                    db.withTransaction {
                        if (!current(job, grant)) throw CancellationException("Superseded")
                        dao.update(saved)
                    }
                    job = saved
                    prepared(saved)
                }
                data.put("audio", Base64.encodeToString(track.bytes, Base64.NO_WRAP))
            }
            else -> {
                path = "v1/captions/translate"
                val i = job.targetId.substringAfterLast('/').toInt()
                val text = if (job.type == "LINE") {
                    val scene = requireNotNull(db.store().get(job.owner))
                    sentences(scene.english, scene.chinese)[i].en
                } else dao.cues(job.owner)[i].english
                data.put("source", job.type).put("line", i).put("english", text)
            }
        }
        // Record the dispatch boundary before sending. After a pause or process death, look
        // up the original request first, even if we never received its job ID.
        if (job.nextEligibleAt == 0L) {
            val sent = job.copy(nextEligibleAt = 1L)
            db.withTransaction {
                if (!current(job, grant)) throw CancellationException("Superseded")
                dao.update(sent)
            }
            job = sent
            prepared(sent)
        }
        return api.send(binding, path, data.body(), grant = grant) { current(job, grant) }
    }

    private suspend fun writeBack(job: PendingJob, reply: JSONObject, grant: String) {
        if (!current(job, grant)) return
        val offset = job.audioOffsetMs
        if (reply.optString("status") in setOf("PROCESSING", "UNKNOWN")) {
            val remote = UUID.fromString(reply.getString("jobId")).toString()
            val unknown = reply.getString("status") == "UNKNOWN"
            val reason = if (unknown) "服务正在核对订单，稍后自动查询" else "处理中，稍后自动查询"
            save(grant, job, job.copy(remoteId = remote, reason = reason, audioOffsetMs = offset,
                nextEligibleAt = PracticeRetry.pollAt(System.currentTimeMillis(),
                    serverTime(reply.optString("retryAt")), unknown)))
            return
        }
        when (job.type) {
            "REVOKE" -> dao.finish(job.id)
            "ASSESS" -> {
                val attempt = dao.attempt(job.targetId) ?: return
                val result = decodeAssessment(reply, attempt.targetType)
                if (current(job, grant)) training.assessed(job, result.score == null, result.score, result.detail)
            }
            "ASR" -> {
                val video = requireNotNull(dao.video(job.owner))
                val array = reply.getJSONArray("cues")
                val rows = mutableListOf<CaptionCue>()
                val timeline = CaptionTimeline(video.durationMs, offset)
                for (i in 0 until array.length()) {
                    val row = array.optJSONObject(i) ?: continue
                    val cue = timeline.append(row.optLong("startMs", -1L), row.optLong("endMs", -1L),
                        row.opt("english") as? String) ?: continue
                    rows.add(CaptionCue(video.id, rows.size, cue.startMs, cue.endMs, cue.english))
                }
                if (rows.isEmpty()) throw ServiceError("NO_USABLE_CUES", 422)
                if (!current(job, grant)) return
                videos.applyCues(job, rows)
                schedule()
            }
            else -> {
                val zh = reply.getString("chinese").also { require(it.isNotBlank()) }
                if (job.type == "LINE") db.withTransaction {
                    if (current(job, grant)) {
                        dao.put(LineTranslation(job.owner, job.targetId.substringAfterLast('/').toInt(), zh))
                        dao.finish(job.id)
                    }
                } else if (current(job, grant)) videos.translated(job, zh)
            }
        }
    }

    private suspend fun save(grant: String, old: PendingJob, next: PendingJob) {
        val valid = db.withTransaction {
            if (dao.job(old.id) != old || !matches(old.bindingId, grant)) return@withTransaction false
            dao.update(next)
            if (old.type == "ASSESS") dao.attempt(old.targetId)?.let {
                dao.update(it.copy(status = if (next.state == "BLOCKED") "BLOCKED" else "PENDING",
                    detail = next.reason))
            }
            true
        }
        if (valid) enqueue(next)
    }

    private fun disconnected(): Boolean = runCatching {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching false
        val network = connectivity.activeNetwork ?: return@runCatching true
        connectivity.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == false
    }.getOrDefault(false)

    // A clock change can make WorkManager fire early. Keep the worker alive until its deadline.
    suspend fun process(id: String, expectedGrant: String? = api.grants.value): Boolean = withContext(Dispatchers.IO) {
        val grant = expectedGrant ?: return@withContext true
        var job = dao.job(id)?.takeIf { it.state == "QUEUED" } ?: return@withContext true
        if (!current(job, grant)) return@withContext true
        if (job.nextEligibleAt > System.currentTimeMillis()) return@withContext false
        try {
            val reply = submit(job, grant) { job = it }
            writeBack(job, reply, grant)
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
        } catch (e: Exception) {
            if (!matches(job.bindingId, grant)) return@withContext true
            val failure = e as? ServiceError
            if (job.type == "ASSESS" && failure?.code == "INVALID_AUDIO") {
                val type = dao.attempt(job.targetId)?.targetType
                if (current(job, grant)) training.assessed(job, true, null, PronunciationFeedback.invalid(type, null))
                return@withContext true
            }
            val retry = PracticeRetry.failure(System.currentTimeMillis(), job.retryCount,
                failure?.status ?: 0, failure?.code, failure?.retryAt ?: 0L, e,
                e is IOException && failure == null && disconnected())
            val reason = when (retry.reason) {
                PracticeRetry.Reason.OFFLINE -> "等待网络恢复，已保存在本机"
                PracticeRetry.Reason.TEMPORARY -> "本次未收到结果，稍后自动重试（" + retry.failures + "/5）"
                else -> serviceMessage(e, job.type)
            }
            // A retryable provider refusal may have released the reservation. Check by request
            // before deciding to send again, even if the original job ID was known.
            val lookUpAgain = failure?.status == 503 &&
                failure.code in setOf("SERVICE_UNAVAILABLE", "JOB_EXPIRED", "ASSESS_NOT_CONFIGURED")
            save(grant, job, job.copy(reason = reason, state = if (retry.automatic()) "QUEUED" else "BLOCKED",
                nextEligibleAt = retry.eligibleAt, retryCount = retry.failures,
                remoteId = if (lookUpAgain) "" else job.remoteId))
        }
        true
    }
}
