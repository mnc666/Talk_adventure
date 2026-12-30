package com.englishwei.app.data

import androidx.room.withTransaction
import com.englishwei.app.domain.*
import java.io.File
import java.util.UUID

data class Target(val scene: String, val id: String, val type: String, val text: String,
                  val item: String? = null, val index: Int = -1) {
    companion object {
        fun card(card: Card) = with(card.item) {
            Target(explorationId, id, card.kind.name, surface, id)
        }
        fun passage(scene: Exploration) = Target(scene.id, scene.id + "/all", "PASSAGE", scene.english)
        fun line(scene: String, index: Int, text: String) = Target(scene, "$scene/line/$index", "SENTENCE", text, index = index)
    }
}

class Training(val db: EnglishDatabase, private val binding: String = "") {
    val dao = db.practice()

    suspend fun open(id: String): List<Card> = db.withTransaction {
        val cards = dao.cards(id)
        if (db.store().get(id)?.step == Step.TRAIN && dao.current(id) == null) {
            if (cards.isEmpty()) dao.step(id, Step.READ)
            else dao.put(TrainingProgress(id, cards.first().item.id))
        }
        cards
    }

    private suspend fun change(card: Card, action: suspend (TrainingProgress) -> TrainingProgress) {
        db.withTransaction {
            val id = card.item.explorationId
            val row = dao.current(id) ?: return@withTransaction
            if (row.currentItemId != card.item.id || db.store().get(id)?.step != Step.TRAIN) return@withTransaction
            val next = action(row)
            if (next != row) {
                dao.put(next.copy(updatedAt = System.currentTimeMillis()))
                dao.step(id, Step.TRAIN)
            }
        }
    }

    suspend fun demonstrate(card: Card): Boolean {
        var first = false
        change(card) {
            if (it.phase == Phase.LISTEN && !it.demonstrated) first = true
            it.copy(demonstrated = true)
        }
        return first
    }

    suspend fun write(card: Card) = change(card) {
        val spoken = dao.active(card.item.id)
        require(spoken != null && spoken.status != "INVALID")
        if (it.phase == Phase.WRITTEN) it.copy(phase = Phase.WRITE, hintLevel = 0, confirmedWords = emptyList())
        else it.copy(phase = Phase.WRITE)
    }

    suspend fun hint(card: Card, level: Int) = change(card) {
        require(it.phase == Phase.WRITE && level in 1..3)
        it.copy(hintLevel = maxOf(level, it.hintLevel))
    }

    suspend fun confirm(card: Card, index: Int, word: String) = change(card) {
        val count = tokens(card.item.surface).size
        require(it.phase == Phase.WRITE && index in 0 until count && index <= it.confirmedWords.size)
        require(word.length in 1..64 && tokens(word).singleOrNull()?.text == word)
        val words = it.confirmedWords.toMutableList()
        if (index < words.size) words[index] = word else words.add(word)
        it.copy(confirmedWords = words)
    }

    suspend fun score(card: Card) = change(card) {
        if (it.phase != Phase.WRITE) return@change it
        require(it.confirmedWords.size == tokens(card.item.surface).size)
        val answer = it.confirmedWords.joinToString(" ")
        val result = requireNotNull(spelling(card.item.surface, answer))
        val target = Target.card(card)
        dao.active(target.id, "INK")?.let { old -> dao.update(old.copy(active = false)) }
        dao.add(Attempt(UUID.randomUUID().toString(), target.scene, target.item,
            target.id, target.type, -1, "INK", "READY", result.score, answer, hintLevel = it.hintLevel))
        it.copy(phase = Phase.WRITTEN)
    }

    suspend fun next(card: Card) = db.withTransaction {
        val current = dao.current(card.item.explorationId) ?: return@withTransaction
        val scene = current.explorationId
        if (current.currentItemId != card.item.id || db.store().get(scene)?.step != Step.TRAIN) return@withTransaction
        check(current.phase == Phase.WRITTEN && dao.active(card.item.id, "INK") != null)
        check(dao.active(card.item.id)?.status in setOf("PENDING", "BLOCKED", "READY", "LOCAL"))
        dao.update(ReviewScheduler.learn(dao.memory(card.item.senseId), localDay()))
        val next = dao.cards(scene).getOrNull(card.item.sortOrder + 1)
        if (next == null) dao.step(scene, Step.READ)
        else {
            dao.put(TrainingProgress(scene, next.item.id))
            dao.step(scene, Step.TRAIN)
        }
    }

    suspend fun recordLocal(target: Target, file: File) {
        saveRecording(target, file, submit = false)
    }

    suspend fun record(target: Target, file: File): String =
        requireNotNull(saveRecording(target, file, submit = true))

    // Local-only recordings never get a job, even if this installation later goes online.
    private suspend fun saveRecording(target: Target, file: File, submit: Boolean): String? = db.withTransaction {
        require(file.length() > 44)
        val id = file.nameWithoutExtension
        val scene = requireNotNull(db.store().get(target.scene))
        dao.active(target.id)?.let { old ->
            dao.cancel(old.id)
            dao.update(old.copy(active = false,
                status = if (old.status in listOf("PENDING", "BLOCKED")) "REPLACED" else old.status))
        }
        dao.add(MediaAsset(id, "audio/$id.wav", file.length(), "audio/wav"))
        dao.add(Attempt(id, scene.id, target.item, target.id, target.type, target.index, "SPEECH",
            if (submit) "PENDING" else "LOCAL", audioId = id))
        val job = if (submit) PendingJob(bindingId = binding, type = "ASSESS", owner = scene.id, targetId = id) else null
        if (job != null) dao.add(job)
        val current = dao.current(scene.id)
        if (scene.step == Step.TRAIN && current != null && current.currentItemId == target.item &&
            current.phase == Phase.LISTEN) dao.put(current.copy(phase = Phase.SPOKEN, demonstrated = true))
        dao.step(scene.id, if (target.type == "PASSAGE") Step.COMPLETE else scene.step)
        pruneAudio(target.id)
        job?.id
    }

    private suspend fun pruneAudio(target: String) {
        val rows = dao.recordings(target)
        val lastGood = rows.firstOrNull { it.status == "READY" }
        for (row in rows) {
            if ((row.active && row.status != "INVALID") || row == lastGood) continue
            dao.dropAudio(requireNotNull(row.audioId))
            dao.update(row.copy(audioId = null))
        }
    }

    suspend fun assessed(job: PendingJob, invalid: Boolean, score: Int?, detail: String) =
        db.withTransaction {
            if (dao.job(job.id) != job) return@withTransaction
            val row = dao.attempt(job.targetId)
            if (row != null && row.active) {
                require(invalid || (score != null && score in 0..100))
                dao.update(row.copy(status = if (invalid) "INVALID" else "READY",
                    score = if (invalid) null else score, detail = detail))
                pruneAudio(row.targetId)
            }
            dao.finish(job.id)
        }

    suspend fun lineTranslation(scene: String, index: Int) = db.withTransaction {
        val key = "$scene/line/$index"
        val old = dao.owned(scene).firstOrNull { it.targetId == key }
        if (old != null && old.bindingId != binding) dao.finish(old.id)
        if (old == null || old.bindingId != binding)
            dao.add(PendingJob(bindingId = binding, type = "LINE", owner = scene, targetId = key))
    }
}
