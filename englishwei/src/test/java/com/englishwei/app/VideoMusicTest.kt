package com.englishwei.app

import com.englishwei.app.media.MusicFiles
import com.englishwei.app.media.VideoSettings
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class VideoMusicTest {
    @get:Rule val temp = TemporaryFolder()

    private fun files(id: String = "v1", root: File = temp.root) = MusicFiles(root, id) { from, to ->
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun original(id: String = "v1", root: File = temp.root) =
        File(root, "videos/$id.mp4").apply {
            parentFile!!.mkdirs()
            writeText("untouched")
        }

    private suspend fun MusicFiles.add(name: String) =
        replace(name, { name.byteInputStream() }) { 3_000L }

    @Test fun settingsSurviveReopeningWithoutMusicAndStayWithinOneVideoAndProfile() = runBlocking {
        val video = original()
        original("v2")
        val other = temp.newFolder("other")
        original(root = other)
        val privateSettings = VideoSettings(false, true, 0f, 0L)
        files(root = other).saveSettings(privateSettings)
        assertNull(files().loadSettings())
        for (en in listOf(false, true)) for (zh in listOf(false, true)) {
            val current = VideoSettings(en, zh, 1f, 23_456L)
            files().saveSettings(current)
            assertNull(files().load())
            assertEquals(current, files().loadSettings())
        }
        assertNull(files("v2").loadSettings())
        assertEquals(privateSettings, files(root = other).loadSettings())
        assertEquals("untouched", video.readText())
    }

    @Test fun replacingAndRemovingMusicDoesNotResetCaptionPreferences() = runBlocking {
        original()
        val old = files().add("original")
        assertNull(files().loadSettings())
        val settings = VideoSettings(true, false, .3f, 423L)
        files().saveSettings(settings)
        assertEquals(old, files().load())
        files().add("new")
        assertEquals(settings, files().loadSettings())
        files().clear()
        assertNull(files().load())
        assertEquals(settings, files().loadSettings())
    }

    @Test fun failedSettingsWriteKeepsOldPreferencesAndTrack() = runBlocking {
        val video = original()
        val old = files().add("original")
        val settings = VideoSettings(true, true, .25f, 500L)
        files().saveSettings(settings)
        val broken = MusicFiles(temp.root, "v1") { _, _ -> throw IOException() }
        val error = runCatching { broken.saveSettings(settings.copy(gain = .4f)) }.exceptionOrNull()
        assertTrue(error is IOException)
        assertFalse(File(old.file.parentFile, "settings.pending").exists())
        for (bad in listOf(settings.copy(gain = Float.NaN), settings.copy(gain = 1.1f),
            settings.copy(gain = -.1f), settings.copy(positionMs = -1L))) {
            assertTrue(runCatching { files().saveSettings(bad) }.exceptionOrNull() is IllegalArgumentException)
        }
        assertEquals(settings, files().loadSettings())
        assertEquals(old, files().load())
        assertEquals("untouched", video.readText())
    }

    @Test fun incompleteSettingsAreIgnoredAndDeletedVideosCannotBeResaved() = runBlocking {
        val video = original()
        val settings = VideoSettings(false, false, 0f, 0L)
        files().saveSettings(settings)
        val dir = File(temp.root, "video-music/v1")
        File(dir, "settings").writeBytes(byteArrayOf(1, 0))
        assertNull(files().loadSettings())
        files().saveSettings(settings)
        File(dir, "settings.pending").writeText("interrupted")
        files().load()
        assertFalse(File(dir, "settings.pending").exists())
        assertEquals(settings, files().loadSettings())
        assertTrue(video.delete())
        assertTrue(runCatching { files().saveSettings(settings) }.exceptionOrNull() is IOException)
        assertNull(files().loadSettings())
        files().load()
        assertFalse(dir.exists())
    }

    @Test fun replacementUpdatesOnlyTheSelectedVideoAndPersists() = runBlocking {
        val video = original()
        original("v2")
        val other = files("v2").add("other")
        val one = files().add("one")
        val two = files().add("two")
        assertFalse(one.file.exists())
        assertNotEquals(one.file, two.file)
        assertEquals(two, files().load())
        assertEquals("two", two.file.readText())
        files().clear()
        assertNull(files().load())
        assertFalse(two.file.exists())
        assertEquals(other, files("v2").load())
        assertEquals("untouched", video.readText())
    }

    @Test fun badInputOrFailedCommitKeepsExistingTrackAndRemovesTemporaryFiles() = runBlocking {
        original()
        val old = files().add("original")
        for (duration in listOf(0L, -1L, 900_001L)) {
            val failure = runCatching {
                files().replace("bad", { "sample".byteInputStream() }) { duration }
            }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException)
        }
        assertTrue(runCatching { files().add("") }.exceptionOrNull() is IllegalArgumentException)
        val broken = MusicFiles(temp.root, "v1") { _, _ -> throw IOException() }
        assertTrue(runCatching { broken.add("bad") }.exceptionOrNull() is IOException)
        assertEquals(setOf("current", old.file.name), old.file.parentFile!!.list()!!.toSet())
        assertEquals(old, files().load())
        assertEquals("original", old.file.readText())
    }

    @Test fun cancellingDuringValidationDoesNotPublishTheNewTrack() = runBlocking {
        original()
        val old = files().add("original")
        val task = launch {
            files().replace("cancelled", { "new".byteInputStream() }) {
                cancel()
                5_000L
            }
        }
        task.join()
        assertTrue(task.isCancelled)
        assertEquals(setOf("current", old.file.name), old.file.parentFile!!.list()!!.toSet())
        assertEquals(old, files().load())
    }

    @Test fun cleanupIsScopedToThisProfileAndLeavesLiveVideosAlone() = runBlocking {
        val removed = original()
        original("v2")
        val otherProfile = temp.newFolder("other")
        original(root = otherProfile)
        val orphan = files().add("deleted")
        val current = files("v2").add("keep")
        val other = files(root = otherProfile).add("private")
        assertTrue(removed.delete())
        assertEquals(current, files("v2").load())
        assertFalse(orphan.file.exists())
        assertEquals(other, files(root = otherProfile).load())
        assertThrows(IllegalArgumentException::class.java) { files("../v2") }
        Unit
    }
}
