package com.englishwei.app

import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.englishwei.app.media.VideoMusic
import com.englishwei.app.media.videoFile
import com.englishwei.app.media.wav
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class VideoMusicDeviceTest {
    @Test fun selectedFileIsPrivateAndSurvivesSourceRemoval() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = UUID.randomUUID().toString()
        val original = context.videoFile(id)
        val fixture = File(context.cacheDir, "exports/$id.wav")
        val videoData = byteArrayOf(20, 10, 30)
        val audioData = wav(ByteArray(32000))
        val store = VideoMusic(context, id)
        try {
            original.parentFile!!.mkdirs()
            original.writeBytes(videoData)
            fixture.parentFile!!.mkdirs()
            fixture.writeBytes(audioData)
            val uri = FileProvider.getUriForFile(context, context.packageName + ".shared", fixture)
            val track = store.replace(uri)
            assertTrue(track.durationMs in 950L..1050L)
            assertTrue(fixture.delete())
            val saved = requireNotNull(VideoMusic(context, id).load())
            assertArrayEquals(audioData, saved.file.readBytes())
            assertArrayEquals(videoData, original.readBytes())
            store.clear()
            assertFalse(saved.file.exists())
            assertNull(store.load())
            assertArrayEquals(videoData, original.readBytes())
        } finally {
            store.clear()
            fixture.delete()
            original.delete()
        }
    }
}
