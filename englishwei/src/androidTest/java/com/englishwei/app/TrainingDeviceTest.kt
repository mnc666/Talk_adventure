package com.englishwei.app

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.englishwei.app.data.*
import com.englishwei.app.data.Target
import com.englishwei.app.domain.localDay
import com.englishwei.app.domain.practiceWords
import com.englishwei.app.domain.sentences
import com.englishwei.app.domain.wordTarget
import com.englishwei.app.media.wav
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class TrainingDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val ctx = instrumentation.targetContext
    private val name = "legacy-${UUID.randomUUID()}.db"
    private fun open() = Room.databaseBuilder(ctx, EnglishDatabase::class.java, name).build()
    private fun voice(): File = File.createTempFile("clip", ".wav", ctx.cacheDir).also {
        it.writeBytes(wav(ByteArray(3200)))
    }

    private fun legacy(version: Int = 1) {
        val source = instrumentation.context.assets.open("com.englishwei.app.data.EnglishDatabase/$version.json")
            .bufferedReader().use { it.readText() }
        val schema = JSONObject(source).getJSONObject("database")
        ctx.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            val tables = schema.getJSONArray("entities")
            for (i in 0 until tables.length()) {
                val t = tables.getJSONObject(i)
                fun execute(q: String) = db.execSQL(q.replace("\${TABLE_NAME}", t.getString("tableName")))
                execute(t.getString("createSql"))
                val indices = t.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) execute(indices.getJSONObject(j).getString("createSql"))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            for (s in listOf("TRAIN", "READ", "REQUEST", "SELECT")) {
                db.execSQL("INSERT INTO MediaAsset VALUES('$s','crops/$s.jpg',42,'image/jpeg')")
                db.execSQL("INSERT INTO Exploration VALUES('$s','BASIC','$s',1,2,'$s','A cup of coffee.','一杯咖啡。','[]','[]')")
            }
            db.execSQL("INSERT INTO Lexeme VALUES('c','WORD','coffee'),('p','PHRASE','a cup of')")
            db.execSQL("INSERT INTO Sense VALUES('c','c','noun','drink','咖啡'),('p','p','phrase','measure','一杯')")
            db.execSQL("INSERT INTO SceneItem VALUES('p','TRAIN','p','A cup of',0,8,'','','TRAIN',1),('c','TRAIN','c','coffee',9,15,'','','TRAIN',0)")
            db.execSQL("INSERT INTO MemoryState VALUES('c','NEW',NULL,1,2.5,0,0,NULL),('p','MASTERED',45,32,2.5,3,3,30)")
            if (version == 2) db.execSQL("INSERT INTO PendingJob VALUES('legacy-request','ASR','movie','movie',1,'QUEUED',0,'old-order','')")
            db.version = version
        }
    }

    @Test fun migrateV2AndKeepOldTasksOutOfNewBinding() = runBlocking {
        legacy(2)
        val db = open()
        try {
            val old = requireNotNull(db.practice().job("legacy-request"))
            assertTrue(old.bindingId.isEmpty())
            assertEquals(0L, old.nextEligibleAt)
            assertEquals(listOf(old), db.practice().foreignQueue("fresh"))
            assertEquals("A cup of coffee.", db.store().get("TRAIN")!!.english)
        } finally { db.close(); ctx.deleteDatabase(name) }
    }

    @Test fun localRecordingCanCompleteTrainingAndCannotBeUploadedLater() = runBlocking {
        legacy()
        var db = open()
        val files = List(3) { voice() }
        try {
            val t = Training(db, "tester")
            val card = t.open("TRAIN").first()
            val prior = requireNotNull(t.dao.job(t.record(Target.card(card), files[0])))
            t.recordLocal(Target.card(card), files[1])
            t.assessed(prior, false, 96, "late response")
            val local = requireNotNull(t.dao.active(card.item.id))
            assertEquals("LOCAL", local.status)
            assertNull(local.score)
            assertEquals(files[1].nameWithoutExtension, local.audioId)
            t.write(card)
            t.confirm(card, 0, "coffee")
            t.score(card)
            t.next(card)
            assertEquals("p", t.dao.current("TRAIN")!!.currentItemId)
            t.recordLocal(Target.passage(db.store().get("READ")!!), files[2])
            assertEquals(Step.COMPLETE, db.store().get("READ")!!.step)
            db.close()
            db = open()
            assertEquals("LOCAL", db.practice().active("READ/all")!!.status)
            assertTrue(db.practice().queue().isEmpty())
            assertFalse(db.store().history().first().first { it.id == "READ" }.pending)
        } finally {
            db.close()
            ctx.deleteDatabase(name)
            files.forEach { it.delete() }
        }
    }

    @Test fun optionalWordDoesNotChangeCardSentenceOrCompletion() = runBlocking {
        legacy()
        val db = open()
        val files = List(6) { voice() }
        try {
            val t = Training(db, "tester")
            val card = t.open("TRAIN").first()
            val line = sentences(db.store().get("TRAIN")!!.english, "").single()
            val coffee = line.practiceWords().last().wordTarget("TRAIN")
            t.recordLocal(coffee, files[0])
            assertEquals("LOCAL", t.dao.active(coffee.id)!!.status)
            assertTrue(t.dao.queue().isEmpty())
            assertNull(t.dao.active(card.item.id))
            assertEquals(Phase.LISTEN, t.dao.current("TRAIN")!!.phase)
            val cardJob = t.dao.job(t.record(Target.card(card), files[1]))!!
            t.assessed(cardJob, false, 92, "card")
            val wordJob = t.dao.job(t.record(coffee, files[2]))!!
            t.assessed(wordJob, false, 78, "practice")
            assertEquals(78, t.dao.active(coffee.id)!!.score)
            assertEquals(92, t.dao.active(card.item.id)!!.score)

            val scene = db.store().get("READ")!!
            val original = Target.line(scene.id, 0, scene.english)
            val sentenceJob = t.dao.job(t.record(original, files[3]))!!
            t.assessed(sentenceJob, false, 84, "sentence")
            t.recordLocal(Target.passage(scene), files[4])
            val extra = line.practiceWords()[1].wordTarget(scene.id)
            assertTrue(t.dao.cards(scene.id).isEmpty())
            val pending = t.dao.job(t.record(extra, files[5]))!!
            assertFalse(db.store().history().first().first { it.id == scene.id }.pending)
            t.assessed(pending, true, null, "invalid practice")
            assertFalse(db.store().history().first().first { it.id == scene.id }.invalid)
            assertEquals(84, t.dao.active(original.id)!!.score)
            assertEquals(files[3].nameWithoutExtension, t.dao.active(original.id)!!.audioId)
            assertEquals(Step.COMPLETE, db.store().get(scene.id)!!.step)
            assertEquals("LOCAL", t.dao.active(Target.passage(scene).id)!!.status)
        } finally {
            db.close()
            ctx.deleteDatabase(name)
            files.forEach { it.delete() }
        }
    }

    @Test fun migrationResumeAndHistoricalScores() = runBlocking {
        legacy()
        var db = open()
        val one = voice()
        val two = voice()
        try {
            var t = Training(db)
            val cards = t.open("TRAIN")
            assertEquals(listOf("coffee", "A cup of"), cards.map { it.item.surface })
            for (s in listOf("TRAIN", "READ", "REQUEST", "SELECT")) {
                assertEquals(s, db.store().get(s)!!.step.name)
                assertTrue("crops/$s.jpg" in db.store().paths())
            }
            assertEquals("一杯咖啡。", db.store().get("TRAIN")!!.chinese)
            assertEquals("咖啡", cards[0].gloss)
            assertTrue(t.demonstrate(cards[0]))
            assertFalse(t.demonstrate(cards[0]))
            val job = t.record(Target.card(cards[0]), one)
            t.write(cards[0])
            db.close()
            db = open()
            t = Training(db)
            assertEquals(Phase.WRITE, t.dao.current("TRAIN")!!.phase)
            assertEquals(one.nameWithoutExtension, t.dao.active("c")!!.audioId)
            assertNull(t.dao.active("c")!!.score)
            val pending = t.dao.job(job)!!
            t.assessed(pending, false, 45, "测试")
            assertEquals(Phase.WRITE, t.dao.current("TRAIN")!!.phase)
            t.hint(cards[0], 2)
            t.confirm(cards[0], 0, "cofee")
            assertNull(t.dao.active("c","INK"))
            t.score(cards[0])
            assertEquals(83, t.dao.active("c","INK")!!.score)
            t.write(cards[0])
            t.confirm(cards[0], 0, "coffee")
            t.score(cards[0])
            assertEquals(listOf(100,83), t.dao.attempts("TRAIN").first().filter { it.kind == "INK" }.map { it.score })
            t.next(cards[0])
            t.next(cards[0])
            assertEquals(localDay() + 1, t.dao.memory("c").dueDay)
            assertEquals(0, t.dao.memory("c").successDays)
            t.record(Target.card(cards[1]), two)
            t.write(cards[1])
            t.confirm(cards[1], 0, "a")
            t.confirm(cards[1], 1, "cut")
            db.close()
            db = open()
            t = Training(db)
            assertEquals("p", t.dao.current("TRAIN")!!.currentItemId)
            assertEquals(listOf("a","cut"), t.dao.current("TRAIN")!!.confirmedWords)
            t.confirm(cards[1], 1, "cup")
            t.confirm(cards[1], 2, "of")
            t.score(cards[1])
            assertEquals(100, t.dao.active("p","INK")!!.score)
            t.next(cards[1])
            assertEquals("MASTERED", t.dao.memory("p").status)
            assertEquals(Step.READ, db.store().get("TRAIN")!!.step)
        } finally {
            db.close()
            ctx.deleteDatabase(name)
            one.delete()
            two.delete()
        }
        Unit
    }

    @Test fun staleScoresConsentAndCaptionIsolation() = runBlocking {
        legacy()
        val db = open()
        val t = Training(db)
        val v = Videos(db)
        val files = List(4) { voice() }
        try {
            val scene = db.store().get("READ")!!
            t.record(Target.line("READ", 0, scene.english), files[0])
            assertEquals(Step.READ, db.store().get("READ")!!.step)
            val old = t.dao.job(t.record(Target.passage(scene), files[1]))!!
            val next = t.dao.job(t.record(Target.passage(scene), files[2]))!!
            t.assessed(old, false, 91, "旧成绩")
            assertNull(t.dao.active("READ/all")!!.score)
            assertTrue(db.store().history().first().first { it.id == "READ" }.pending)
            t.assessed(next, true, null, "无声")
            assertTrue(db.store().history().first().first { it.id == "READ" }.invalid)
            t.record(Target.passage(scene), files[3])
            assertEquals(Step.COMPLETE, db.store().get("READ")!!.step)
            val id = "video"
            t.dao.add(VideoEntry(id, "READ", "asset", 3000))
            assertTrue(t.dao.owned(id).isEmpty())
            v.consent(id, true)
            val job = t.dao.owned(id).single()
            v.applyCues(job, listOf(CaptionCue(id, 0, 10, 1100, "I like it.")))
            val translation = t.dao.owned(id).single()
            v.edit(t.dao.cues(id).single().copy(english = "I love it.", startMs = 60))
            v.translated(translation, "旧译文")
            assertEquals("", t.dao.cues(id).single().chinese)
            val newer = t.dao.owned(id).single()
            v.consent(id, false)
            v.translated(newer, "晚到的翻译")
            assertTrue(t.dao.owned(id).isEmpty())
            assertEquals("I love it.", t.dao.cues(id).single().english)
            assertEquals("", t.dao.cues(id).single().chinese)
            assertEquals(60L, t.dao.cues(id).single().startMs)
            assertEquals(scene.english, db.store().get("READ")!!.english)
        } finally {
            files.forEach { it.delete() }
            db.close()
            ctx.deleteDatabase(name)
        }
        Unit
    }
}
