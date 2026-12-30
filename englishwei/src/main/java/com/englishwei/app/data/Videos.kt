package com.englishwei.app.data

import androidx.room.withTransaction
import com.englishwei.app.domain.validateTimes
import java.io.File

class Videos(val db: EnglishDatabase, private val binding: String = "") {
    private val dao = db.practice()

    suspend fun save(scene: String, file: File, duration: Long) = db.withTransaction {
        check(file.length() > 0 && duration > 0 && db.store().get(scene)?.step == Step.COMPLETE)
        val id = file.nameWithoutExtension
        dao.add(MediaAsset(id, "videos/$id.mp4", file.length(), "video/mp4"))
        dao.add(VideoEntry(id, scene, id, duration))
    }

    suspend fun consent(id: String, allow: Boolean) = db.withTransaction {
        val v = requireNotNull(dao.video(id))
        if ((v.consentAt != null) == allow) return@withTransaction
        val revision = v.revision + 1
        val cues = dao.cues(id)
        dao.owned(id).filter { it.type != "REVOKE" }.forEach { dao.finish(it.id) }
        val state = when {
            !allow -> "LOCAL"
            cues.isEmpty() -> "PENDING"
            else -> "READY"
        }
        dao.update(v.copy(consentAt = if (allow) System.currentTimeMillis() else null,
            revision = revision, captionState = state))
        if (!allow && binding.isNotEmpty()) dao.add(PendingJob(bindingId = binding, type = "REVOKE",
            owner = id, targetId = id, consentVersion = revision, revision = revision))
        if (allow && cues.isEmpty()) dao.add(PendingJob(bindingId = binding, consentVersion = revision, type = "ASR", owner = id, targetId = id, revision = revision))
        if (allow) cues.filter { it.chinese.isBlank() }.forEach { translate(it) }
    }

    private suspend fun translate(cue: CaptionCue) {
        val video = requireNotNull(dao.video(cue.videoId))
        dao.add(PendingJob(bindingId = binding, consentVersion = video.revision, type = "TRANSLATE", owner = cue.videoId,
            targetId = cue.videoId + "/" + cue.ordinal, revision = cue.revision))
    }

    suspend fun applyCues(job: PendingJob, lines: List<CaptionCue>) = db.withTransaction {
        val v = dao.video(job.owner) ?: return@withTransaction
        if (job.type != "ASR" || job.bindingId != binding || v.consentAt == null ||
            v.revision != job.revision || v.revision != job.consentVersion ||
            dao.job(job.id) != job) return@withTransaction
        require(lines.isNotEmpty() && dao.cues(v.id).isEmpty())
        var previous = 0L
        lines.forEachIndexed { i, line ->
            require(line.english.isNotBlank() && line.videoId == v.id && line.ordinal == i)
            require(validateTimes(line.startMs, line.endMs, v.durationMs, previous))
            previous = line.endMs
            dao.add(line)
            translate(line)
        }
        dao.update(v.copy(captionState = "READY"))
        dao.finish(job.id)
    }

    suspend fun edit(cue: CaptionCue, translateOnline: Boolean = true) = db.withTransaction {
        val video = requireNotNull(dao.video(cue.videoId))
        val lines = dao.cues(cue.videoId)
        val old = lines[cue.ordinal]
        require(old.revision == cue.revision && cue.english.isNotBlank())
        require(validateTimes(cue.startMs, cue.endMs, video.durationMs,
            lines.getOrNull(cue.ordinal - 1)?.endMs ?: 0L,
            lines.getOrNull(cue.ordinal + 1)?.startMs ?: video.durationMs))
        val changed = cue.english != old.english
        val manual = cue.chinese != old.chinese && cue.chinese.isNotBlank()
        val updateText = changed || cue.chinese != old.chinese
        val next = cue.copy(edited = true, revision = if (updateText) old.revision + 1 else old.revision,
            chinese = if (manual) cue.chinese else if (updateText) "" else old.chinese)
        dao.update(next)
        if (updateText) {
            dao.cancel(cue.videoId + "/" + cue.ordinal)
            if (translateOnline && video.consentAt != null && next.chinese.isBlank()) translate(next)
        }
    }

    suspend fun translated(job: PendingJob, text: String) = db.withTransaction {
        if (job.type != "TRANSLATE" || job.bindingId != binding || dao.job(job.id) != job) return@withTransaction
        val video = dao.video(job.owner) ?: return@withTransaction
        if (video.consentAt == null || video.revision != job.consentVersion) return@withTransaction
        val index = job.targetId.substringAfterLast('/').toIntOrNull() ?: return@withTransaction
        val cue = dao.cues(job.owner).getOrNull(index)
        if (cue != null && cue.ordinal == index && cue.revision == job.revision &&
            cue.chinese.isBlank() && text.isNotBlank()) dao.update(cue.copy(chinese = text))
        dao.finish(job.id)
    }
}
