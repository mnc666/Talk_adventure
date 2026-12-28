package com.englishwei.app

import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.englishwei.app.data.ARK_BASE
import com.englishwei.app.data.ArkKeyStore
import com.englishwei.app.data.photoPrompt
import com.englishwei.app.domain.Level
import com.englishwei.app.domain.VisionFailure
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ArkDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun encryptedKeyPersistsAndCanBeReplacedOrRemoved() {
        val alias = "test.ark." + UUID.randomUUID()
        val store = ArkKeyStore(context.noBackupFilesDir, alias)
        val file = File(context.noBackupFilesDir, "$alias.bin")
        val first = UUID.randomUUID().toString()
        val second = UUID.randomUUID().toString()
        try {
            assertFalse(store.configured())
            assertThrows(VisionFailure::class.java) { store.read() }
            store.save(first)
            assertTrue(store.configured())
            assertFalse(file.readText().contains(first))
            val reopened = ArkKeyStore(context.noBackupFilesDir, alias)
            assertEquals(first, reopened.read())
            reopened.save(second)
            assertEquals(second, store.read())
            assertThrows(IllegalArgumentException::class.java) { store.save("Bearer $first") }
            assertEquals(second, reopened.read())
            val broken = file.readBytes()
            broken[broken.lastIndex] = (broken.last().toInt() xor 1).toByte()
            file.writeBytes(broken)
            assertThrows(VisionFailure::class.java) { reopened.read() }
            store.clear()
            assertFalse(reopened.configured())
            assertFalse(file.exists())
        } finally { store.clear() }
    }

    @Test fun threePromptsArePackagedInApp() {
        val prompts = Level.entries.map { level ->
            context.resources.photoPrompt(level).also { text ->
                assertTrue(level.title + "档" in text)
                assertTrue("senseKey" in text && "occurrence" in text && "最后检查画面边界" in text)
            }
        }
        assertEquals(3, prompts.toSet().size)
    }

    @Test fun phoneCanReachArkWithoutSendingCredentialsOrMedia() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("arkProbe") == "yes")
        val client = OkHttpClient.Builder().followRedirects(false).retryOnConnectionFailure(false)
            .callTimeout(18, TimeUnit.SECONDS).build()
        val request = Request.Builder().url(ARK_BASE + "responses").head().build()
        client.newCall(request).execute().use { response ->
            assertTrue(response.handshake != null)
            instrumentation.sendStatus(0, Bundle().apply { putInt("arkHttpsCode", response.code) })
        }
    }
}
