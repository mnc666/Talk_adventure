package com.englishwei.app.data

import androidx.room.*
import com.englishwei.app.domain.Choice
import com.englishwei.app.domain.Description
import com.englishwei.app.domain.Kind
import com.englishwei.app.domain.Level
import com.englishwei.app.domain.toggle
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import java.util.UUID

enum class Step(val label: String) {
    REQUEST("待识图"), SELECT("选词中"), TRAIN("待练习"), READ("待跟读"), COMPLETE("已完成")
}

@Entity
data class MediaAsset(
    @PrimaryKey val id: String,
    val relativePath: String,
    val size: Long,
    val mime: String = "image/jpeg"
)

@Entity(
    indices = [Index("cropMediaId", unique = true), Index("updatedAt")],
    foreignKeys = [ForeignKey(MediaAsset::class, ["id"], ["cropMediaId"])]
)
data class Exploration(
    @PrimaryKey val id: String,
    val level: Level,
    val cropMediaId: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val step: Step = Step.REQUEST,
    val english: String = "",
    val chinese: String = "",
    val choices: List<Choice> = emptyList(),
    val selected: List<String> = emptyList()
) {
    fun selection(): List<Choice> {
        val byKey = choices.associateBy { it.key }
        return selected.mapNotNull(byKey::get)
    }
}

data class Summary(
    val id: String, val level: Level, val step: Step, val updatedAt: Long,
    val english: String, val relativePath: String, val pending: Boolean = false, val invalid: Boolean = false
)

@Entity(indices = [Index(value = ["kind", "lemma"], unique = true)])
data class Lexeme(@PrimaryKey val id: String, val kind: Kind, val lemma: String)

@Entity(
    indices = [Index(value = ["lexemeId", "pos", "sourceSenseId"], unique = true)],
    foreignKeys = [ForeignKey(Lexeme::class, ["id"], ["lexemeId"])]
)
data class Sense(
    @PrimaryKey val id: String, val lexemeId: String,
    val pos: String, val sourceSenseId: String, val glossZh: String
)

@Entity(
    indices = [Index("senseId"), Index("imageId"),
        Index(value = ["explorationId", "sortOrder"], unique = true)],
    foreignKeys = [
        ForeignKey(Exploration::class, ["id"], ["explorationId"]),
        ForeignKey(Sense::class, ["id"], ["senseId"]),
        ForeignKey(MediaAsset::class, ["id"], ["imageId"])
    ]
)
data class SceneItem(
    @PrimaryKey val id: String, val explorationId: String, val senseId: String,
    val surface: String, val start: Int, val end: Int, val exampleEn: String,
    val exampleZh: String, val imageId: String, val sortOrder: Int
)

@Entity(
    indices = [Index(value = ["status", "dueDay"])],
    foreignKeys = [ForeignKey(Sense::class, ["id"], ["senseId"])]
)
data class MemoryState(
    @PrimaryKey val senseId: String,
    val status: String = "NEW",
    val dueDay: Long? = null,
    val intervalDays: Int = 0,
    val easeFactor: Double = 2.5,
    val repetitions: Int = 0,
    val successDays: Int = 0,
    val lastReviewDay: Long? = null
)

class Lists {
    private val gson = Gson()
    @TypeConverter fun choices(value: List<Choice>): String = gson.toJson(value)
    @TypeConverter fun parseChoices(json: String): List<Choice> =
        gson.fromJson(json, object : TypeToken<List<Choice>>() {}.type)
    @TypeConverter fun keys(value: List<String>): String = gson.toJson(value)
    @TypeConverter fun parseKeys(json: String): List<String> =
        gson.fromJson(json, object : TypeToken<List<String>>() {}.type)
}

@Dao
abstract class Store {
    @Query("""SELECT e.id,e.level,e.step,e.updatedAt,e.english,m.relativePath,
        EXISTS(SELECT 1 FROM Attempt a WHERE a.explorationId=e.id AND a.active=1
            AND (a.sceneItemId IS NOT NULL OR a.targetType='PASSAGE')
            AND a.status IN ('PENDING','BLOCKED')) AS pending,
        EXISTS(SELECT 1 FROM Attempt a WHERE a.explorationId=e.id AND a.active=1
            AND (a.sceneItemId IS NOT NULL OR a.targetType='PASSAGE')
            AND a.status='INVALID') AS invalid
        FROM Exploration e JOIN MediaAsset m ON m.id=e.cropMediaId ORDER BY e.updatedAt DESC""")
    abstract fun history(): Flow<List<Summary>>

    @Query("SELECT * FROM Exploration WHERE id=:id")
    abstract fun observe(id: String): Flow<Exploration?>

    @Query("SELECT * FROM Exploration WHERE id=:id")
    abstract suspend fun get(id: String): Exploration?

    @Query("SELECT relativePath FROM MediaAsset")
    abstract suspend fun paths(): List<String>

    @Query("SELECT COUNT(*) FROM MemoryState WHERE dueDay <= :day")
    abstract fun due(day: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM MemoryState WHERE status='NEW'")
    abstract fun fresh(): Flow<Int>

    @Insert protected abstract suspend fun add(media: MediaAsset)
    @Insert protected abstract suspend fun add(scene: Exploration)
    @Update protected abstract suspend fun update(scene: Exploration)
    @Insert protected abstract suspend fun add(lexeme: Lexeme)
    @Insert protected abstract suspend fun add(sense: Sense)
    @Insert protected abstract suspend fun add(item: SceneItem)
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun begin(memory: MemoryState): Long

    @Query("SELECT id FROM Lexeme WHERE kind=:kind AND lemma=:lemma")
    protected abstract suspend fun lexeme(kind: Kind, lemma: String): String?

    @Query("SELECT id FROM Sense WHERE lexemeId=:lexeme AND pos=:pos AND sourceSenseId=:key")
    protected abstract suspend fun sense(lexeme: String, pos: String, key: String): String?

    @Transaction
    open suspend fun draft(media: MediaAsset, level: Level) {
        add(media)
        add(Exploration(media.id, level, media.id))
    }

    @Transaction
    open suspend fun applyDescription(id: String, text: Description) {
        val scene = get(id) ?: return
        if (scene.step != Step.REQUEST) return
        update(scene.copy(step = Step.SELECT, english = text.english, chinese = text.chinese,
            choices = text.choices, updatedAt = System.currentTimeMillis()))
    }

    @Transaction
    open suspend fun toggleChoice(id: String, key: String) {
        val scene = get(id) ?: return
        if (scene.step != Step.SELECT || scene.choices.none { it.key == key }) return
        update(scene.copy(selected = scene.selected.toggle(key), updatedAt = System.currentTimeMillis()))
    }

    // A transaction serializes retries. A saved scene cannot reset a previously learned sense.
    @Transaction
    open suspend fun save(id: String) {
        val scene = requireNotNull(get(id))
        if (scene.step != Step.SELECT) return
        val selected = scene.selection()
        check(selected.size == scene.selected.size)
        for ((index, word) in selected.withIndex()) {
            val lexeme = lexeme(word.kind, word.lemma) ?: UUID.randomUUID().toString().also {
                add(Lexeme(it, word.kind, word.lemma))
            }
            // Missing provider IDs are isolated by position instead of merging on gloss alone.
            val source = word.senseKey.ifBlank { "$id:${word.key}" }
            val sense = sense(lexeme, word.pos, source) ?: UUID.randomUUID().toString().also {
                add(Sense(it, lexeme, word.pos, source, word.gloss))
            }
            add(SceneItem("$id:${word.key}", id, sense, word.surface, word.start, word.end,
                scene.english, scene.chinese, scene.cropMediaId, index))
            begin(MemoryState(sense))
        }
        update(scene.copy(step = if (selected.isEmpty()) Step.READ else Step.TRAIN,
            updatedAt = System.currentTimeMillis()))
    }
}

@Database(entities = [MediaAsset::class, Exploration::class, Lexeme::class, Sense::class,
    SceneItem::class, MemoryState::class, TrainingProgress::class, Attempt::class, PendingJob::class,
    VideoEntry::class, CaptionCue::class, LineTranslation::class], version = 3, exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)])
@TypeConverters(Lists::class)
abstract class EnglishDatabase : RoomDatabase() {
    abstract fun store(): Store
    abstract fun practice(): PracticeDao
}
