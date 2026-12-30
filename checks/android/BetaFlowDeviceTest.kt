package com.englishwei.app

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.englishwei.app.data.*
import com.englishwei.app.data.Target
import com.englishwei.app.domain.Level
import com.englishwei.app.image.Point
import com.englishwei.app.media.wav
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

// Extra androidTest source for a separate QA application ID, never run against a real installation.
@RunWith(AndroidJUnit4::class)
class BetaFlowDeviceTest {
    @Test fun fixtureFlow() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        check(ctx.packageName == "com.englishwei.app.betaqa")
        check(BuildConfig.SERVICE_URL == "https://localhost:51390/")
        val args = InstrumentationRegistry.getArguments()
        val app = ctx.applicationContext as EnglishWei
        val beta = app.profiles.session
        assertNull(beta.grants.value)
        val code = requireNotNull(args.getString("fixtureInvite"))
        val blocked = runCatching { beta.activate(code) }.exceptionOrNull()
        assertEquals("LOCAL_ONLY", (blocked as? ServiceError)?.code)
        assertFalse(beta.access.value.active)
        beta.setOnline(true)
        beta.activate(code)
        val binding = beta.access.value.binding
        assertEquals(binding, BetaApi(ctx).access.value.binding)
        val profile = app.profiles.current()
        val sync = app.sync.get()
        val t = sync.training
        val photos = profile.photos
        val store = profile.db.store()
        photos.prepare()
        val image = Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val crop = photos.export(image, listOf(Point(4f,4f), Point(120f,4f), Point(120f,120f),
            Point(4f,120f), Point(4f,4f)))
        image.recycle()
        val id = photos.confirm(crop, Level.BASIC)
        val describe = DescribeScene(beta, profile, store)
        describe(id, photos.crop(id))
        val scene = requireNotNull(store.get(id))
        assertEquals(Step.SELECT,scene.step)
        store.toggleChoice(id,scene.choices.first { it.surface == "tea" }.key)
        store.save(id)
        val card = t.open(id).single()
        val voice = File(profile.directory,"audio/" + UUID.randomUUID() + ".wav")
        voice.parentFile!!.mkdirs()
        voice.writeBytes(wav(ByteArray(3200){1}))
        val job = t.record(Target.card(card), voice)
        val oldGrant = requireNotNull(beta.grants.value)
        val pendingJob = requireNotNull(t.dao.job(job))
        sync.setOnline(false)
        assertNull(BetaApi(ctx).grants.value)
        assertTrue(beta.access.value.active)
        assertFalse(sync.matches(binding))
        assertEquals("LOCAL_ONLY", (runCatching { beta.quotas() }.exceptionOrNull() as? ServiceError)?.code)
        assertTrue(sync.process(job, oldGrant))
        assertEquals(pendingJob, t.dao.job(job))
        val line = Target.line(id, 0, scene.english)
        t.recordLocal(line, voice.copyTo(File(voice.parentFile, UUID.randomUUID().toString()+".wav")))
        beta.setOnline(true)
        assertNotEquals(oldGrant, BetaApi(ctx).grants.value)
        assertTrue(sync.process(job, oldGrant))
        assertEquals(pendingJob, t.dao.job(job))
        assertEquals(0, beta.quotas().first { it.feature == "SPEECH" }.used)
        sync.schedule()
        withTimeout(45_000) {
            while (t.dao.active(card.item.id)?.status == "PENDING") delay(250)
        }
        assertEquals("LOCAL", t.dao.active(line.id)!!.status)
        assertTrue(t.dao.queue().isEmpty())
        val result = requireNotNull(t.dao.active(card.item.id))
        assertEquals(66, result.score)
        assertTrue(result.detail.contains("漏读"))
        t.write(card)
        t.confirm(card,0,"tea")
        t.score(card)
        assertEquals(100,t.dao.active(card.item.id,"INK")!!.score)
        t.next(card)
        assertEquals(Step.READ,store.get(id)!!.step)
        val quotas = beta.quotas().associateBy { it.feature }
        assertEquals(1,quotas.getValue("VISION").used)
        assertEquals(1,quotas.getValue("SPEECH").used)
        assertEquals(0,quotas.getValue("CAPTION").used)
        val pending = t.record(Target.passage(requireNotNull(store.get(id))), voice.copyTo(
            File(voice.parentFile, UUID.randomUUID().toString()+".wav")))
        beta.activate(requireNotNull(args.getString("otherInvite")))
        assertFalse(sync.matches(binding))
        val other = app.profiles.current()
        assertNotEquals(profile.directory,other.directory)
        assertNull(other.db.store().get(id))
        assertNull(other.db.practice().job(pending))
        assertNotNull(t.dao.job(pending))
        assertEquals(0,beta.quotas().first { it.feature == "SPEECH" }.used)
    }
}
