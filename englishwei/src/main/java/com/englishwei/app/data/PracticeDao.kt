package com.englishwei.app.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.util.UUID

enum class Phase { LISTEN, SPOKEN, WRITE, WRITTEN }

@Entity
data class TrainingProgress(
    @PrimaryKey val explorationId: String,
    val currentItemId: String, val phase: Phase = Phase.LISTEN, val hintLevel: Int = 0,
    val confirmedWords: List<String> = emptyList(), val demonstrated: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(indices = [Index("explorationId"), Index("targetId", "active")])
data class Attempt(
    @PrimaryKey val id: String, val explorationId: String, val sceneItemId: String?,
    val targetId: String, val targetType: String, val sentenceIndex: Int,
    val kind: String, val status: String, val score: Int? = null, val detail: String = "",
    val audioId: String? = null, val hintLevel: Int = 0, val active: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(indices = [Index("targetId"), Index("owner")])
data class PendingJob(
    @PrimaryKey val id: String = UUID.randomUUID().toString(), val type: String,
    val owner: String, val targetId: String, val revision: Long = 1L,
    val state: String = "QUEUED", val retryCount: Int = 0, val orderId: String = "",
    val reason: String = "",
    @ColumnInfo(defaultValue = "''") val bindingId: String = "",
    @ColumnInfo(defaultValue = "0") val nextEligibleAt: Long = 0L,
    @ColumnInfo(defaultValue = "0") val consentVersion: Long = 0L,
    @ColumnInfo(defaultValue = "''") val remoteId: String = "",
    @ColumnInfo(defaultValue = "0") val audioOffsetMs: Long = 0L
)

@Entity(indices = [Index("explorationId")])
data class VideoEntry(
    @PrimaryKey val id: String, val explorationId: String, val mediaId: String, val durationMs: Long,
    val captionState: String = "LOCAL", val consentAt: Long? = null, val revision: Long = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(primaryKeys = ["videoId", "ordinal"])
data class CaptionCue(
    val videoId: String, val ordinal: Int, val startMs: Long, val endMs: Long,
    val english: String, val chinese: String = "", val revision: Long = 1, val edited: Boolean = false
)

@Entity(primaryKeys = ["explorationId", "ordinal"])
data class LineTranslation(val explorationId: String, val ordinal: Int, val chinese: String)

data class Card(@Embedded val item: SceneItem, val gloss: String, val kind: com.englishwei.app.domain.Kind)

@Dao
abstract class PracticeDao {
    @Query("""SELECT SceneItem.*, Sense.glossZh AS gloss, Lexeme.kind AS kind FROM SceneItem
        JOIN Sense ON Sense.id=SceneItem.senseId JOIN Lexeme ON Lexeme.id=Sense.lexemeId
        WHERE explorationId=:scene ORDER BY sortOrder""")
    abstract suspend fun cards(scene: String): List<Card>

    @Query("SELECT * FROM TrainingProgress WHERE explorationId=:scene")
    abstract fun progress(scene: String): Flow<TrainingProgress?>
    @Query("SELECT * FROM TrainingProgress WHERE explorationId=:scene")
    abstract suspend fun current(scene: String): TrainingProgress?
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun put(row: TrainingProgress)
    @Query("UPDATE Exploration SET step=:step, updatedAt=:now WHERE id=:scene")
    abstract suspend fun step(scene: String, step: Step, now: Long = System.currentTimeMillis())
    @Query("SELECT * FROM MemoryState WHERE senseId=:id")
    abstract suspend fun memory(id: String): MemoryState
    @Update abstract suspend fun update(row: MemoryState)

    @Query("SELECT * FROM Attempt WHERE explorationId=:scene ORDER BY createdAt DESC, rowid DESC")
    abstract fun attempts(scene: String): Flow<List<Attempt>>
    @Query("SELECT * FROM Attempt WHERE id=:id")
    abstract suspend fun attempt(id: String): Attempt?
    @Query("SELECT * FROM Attempt WHERE targetId=:target AND active=1 AND kind=:kind LIMIT 1")
    abstract suspend fun active(target: String, kind: String = "SPEECH"): Attempt?
    @Query("SELECT * FROM Attempt WHERE targetId=:target AND audioId IS NOT NULL ORDER BY createdAt DESC, rowid DESC")
    abstract suspend fun recordings(target: String): List<Attempt>
    @Insert abstract suspend fun add(row: Attempt)
    @Update abstract suspend fun update(row: Attempt)
    @Insert abstract suspend fun add(row: MediaAsset)
    @Query("DELETE FROM MediaAsset WHERE id=:id AND mime='audio/wav'")
    abstract suspend fun dropAudio(id: String)

    @Query("SELECT * FROM PendingJob WHERE state='QUEUED'")
    abstract suspend fun queue(): List<PendingJob>
    @Query("SELECT * FROM PendingJob WHERE bindingId != :binding AND state IN ('QUEUED','BLOCKED')")
    abstract suspend fun foreignQueue(binding: String): List<PendingJob>
    @Query("SELECT * FROM PendingJob WHERE id=:id")
    abstract suspend fun job(id: String): PendingJob?
    @Query("SELECT * FROM PendingJob WHERE owner=:owner")
    abstract fun jobs(owner: String): Flow<List<PendingJob>>
    @Query("SELECT * FROM PendingJob WHERE owner=:owner")
    abstract suspend fun owned(owner: String): List<PendingJob>
    @Query("DELETE FROM PendingJob WHERE owner=:owner")
    abstract suspend fun cancelAll(owner: String)
    @Query("DELETE FROM PendingJob WHERE targetId=:target")
    abstract suspend fun cancel(target: String)
    @Query("DELETE FROM PendingJob WHERE id=:id")
    abstract suspend fun finish(id: String)
    @Insert abstract suspend fun add(row: PendingJob)
    @Update abstract suspend fun update(row: PendingJob)
    @Query("SELECT * FROM LineTranslation WHERE explorationId=:scene")
    abstract fun translations(scene: String): Flow<List<LineTranslation>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun put(row: LineTranslation)

    @Query("SELECT * FROM VideoEntry WHERE explorationId=:scene ORDER BY createdAt DESC")
    abstract fun videos(scene: String): Flow<List<VideoEntry>>
    @Query("SELECT * FROM VideoEntry WHERE id=:id")
    abstract suspend fun video(id: String): VideoEntry?
    @Query("SELECT * FROM VideoEntry WHERE id=:id")
    abstract fun watchVideo(id: String): Flow<VideoEntry?>
    @Insert abstract suspend fun add(row: VideoEntry)
    @Update abstract suspend fun update(row: VideoEntry)
    @Query("SELECT * FROM CaptionCue WHERE videoId=:video ORDER BY ordinal")
    abstract fun captions(video: String): Flow<List<CaptionCue>>
    @Query("SELECT * FROM CaptionCue WHERE videoId=:video ORDER BY ordinal")
    abstract suspend fun cues(video: String): List<CaptionCue>
    @Insert abstract suspend fun add(row: CaptionCue)
    @Update abstract suspend fun update(row: CaptionCue)
}
