package com.englishwei.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.englishwei.app.data.SessionVault
import com.englishwei.app.domain.VisionFailure
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SessionDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun encryptedKeyPersistsAndCanBeReplacedOrRemoved() {
        val alias = "test.beta." + UUID.randomUUID()
        val store = SessionVault(context.noBackupFilesDir, alias)
        val file = File(context.noBackupFilesDir, "$alias.bin")
        val first = UUID.randomUUID().toString()
        val second = UUID.randomUUID().toString()
        try {
            assertFalse(store.configured())
            assertThrows(VisionFailure::class.java) { store.read() }
            store.save(first)
            assertTrue(store.configured())
            assertFalse(file.readText().contains(first))
            val reopened = SessionVault(context.noBackupFilesDir, alias)
            assertEquals(first, reopened.read())
            reopened.save(second)
            assertEquals(second, store.read())
            assertThrows(IllegalArgumentException::class.java) { store.save("x") }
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

}
