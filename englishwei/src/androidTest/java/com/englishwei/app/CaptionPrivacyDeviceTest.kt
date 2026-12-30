package com.englishwei.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.englishwei.app.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class CaptionPrivacyDeviceTest {
    private fun isolated(test: suspend (Videos, PracticeDao, String) -> Unit) = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, EnglishDatabase::class.java).build()
        try {
            val id = UUID.randomUUID().toString()
            db.practice().add(VideoEntry(id, "scene", id, 10_000L))
            test(Videos(db, "fixture"), db.practice(), id)
        } finally {
            db.close()
        }
    }

    @Test fun revokingOneVideoNeverUploadsTheOtherTwo() = isolated { videos, dao, first ->
        val second = UUID.randomUUID().toString()
        val third = UUID.randomUUID().toString()
        dao.add(VideoEntry(second, "scene", second, 10_000L))
        dao.add(VideoEntry(third, "scene", third, 10_000L))
        videos.consent(first, true)
        videos.consent(third, true)
        val stale = dao.owned(third).single()
        videos.consent(third, false)
        videos.applyCues(stale, listOf(CaptionCue(third, 0, 50, 900, "Too late.")))
        assertTrue(dao.cues(third).isEmpty())
        assertEquals(listOf(first), dao.queue().filter { it.type == "ASR" }.map { it.owner })
        assertTrue(dao.owned(second).isEmpty())
        assertEquals("REVOKE", dao.owned(third).single().type)
        assertNull(dao.video(third)!!.consentAt)
    }

    @Test fun anotherBindingCannotWriteAnExistingJob() = isolated { videos, dao, id ->
        videos.consent(id, true)
        val job = dao.owned(id).single()
        val row = CaptionCue(id, 0, 10, 500, "I love coffee.")
        Videos(videos.db, "other").applyCues(job, listOf(row))
        assertTrue(dao.cues(id).isEmpty())
        videos.applyCues(job, listOf(row))
        val local = dao.owned(id).single()
        Videos(videos.db, "other").translated(local, "迟到结果")
        assertEquals("", dao.cues(id).single().chinese)
        assertEquals(local, dao.job(local.id))
    }

    @Test fun manualTranslationBeatsDelayedResponses() = isolated { videos, dao, id ->
        videos.consent(id, true)
        val row = CaptionCue(id, 0, 200, 1400, "I love coffee.")
        videos.applyCues(dao.owned(id).single(), listOf(row))
        val stale = dao.owned(id).single()
        videos.edit(row.copy(chinese = "我爱喝咖啡。", startMs = 120))
        videos.translated(stale, "旧译文")
        val latest = dao.cues(id).single()
        assertEquals("我爱喝咖啡。", latest.chinese)
        assertEquals(120L, latest.startMs)
        assertEquals(row.english, latest.english)
        assertTrue(dao.owned(id).isEmpty())
    }

    @Test fun editsMadeWhilePausedStayOnDevice() = isolated { videos, dao, id ->
        videos.consent(id, true)
        val line = CaptionCue(id, 0, 20, 1300, "Original")
        videos.applyCues(dao.owned(id).single(), listOf(line))
        val old = dao.owned(id).single()
        videos.edit(line.copy(english = "Local edit"), translateOnline = false)
        videos.translated(old, "迟到的翻译")
        assertTrue(dao.owned(id).isEmpty())
        assertEquals("Local edit", dao.cues(id).single().english)
        assertEquals("", dao.cues(id).single().chinese)
        videos.consent(id, false)
        assertEquals("REVOKE", dao.owned(id).single().type)
    }

    @Test fun oldGrantCannotUpdateTheSameLineAfterReauthorization() = isolated { videos, dao, id ->
        videos.consent(id, true)
        val row = CaptionCue(id, 0, 100, 1500, "Hello.")
        videos.applyCues(dao.owned(id).single(), listOf(row))
        val stale = dao.owned(id).single()
        videos.consent(id, false)
        videos.consent(id, true)
        val fresh = dao.owned(id).single { it.type == "TRANSLATE" }
        assertTrue(fresh.consentVersion > stale.consentVersion)
        // A recovered old row must still fail authorization, even though this line is unchanged.
        dao.add(stale)
        videos.translated(stale, "过期")
        assertEquals("", dao.cues(id).single().chinese)
        videos.translated(fresh, "你好。")
        assertEquals("你好。", dao.cues(id).single().chinese)
    }
}
