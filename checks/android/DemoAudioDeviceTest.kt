package com.englishwei.app

import android.app.Application
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.AndroidJUnitRunner
import com.englishwei.app.ui.PracticeAudio
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

// The optional demo uses a plain Application so EnglishWei.onCreate cannot schedule work.
class AudioDemoRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader, className: String, context: Context): Application =
        super.newApplication(cl, Application::class.java.name, context)
}

@RunWith(AndroidJUnit4::class)
class DemoAudioDeviceTest {
    @Test fun speakFixedSampleOnly() {
        val test = InstrumentationRegistry.getInstrumentation()
        assumeTrue(test is AudioDemoRunner && InstrumentationRegistry.getArguments().getString("audioDemo") == "apple")
        val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        runBlocking {
            withContext(Dispatchers.Main) {
                val audio = PracticeAudio(test.targetContext, scope) { _, _ -> fail("Unexpected recording") }
                try {
                    audio.resume()
                    withTimeout(12_000) {
                        while (audio.voiceStatus == PracticeAudio.VoiceStatus.LOADING) delay(80)
                    }
                    assertEquals(PracticeAudio.VoiceStatus.READY, audio.voiceStatus)
                    var played = 0
                    audio.say("apple") { played++ }
                    withTimeout(14_000) {
                        while (audio.speaking != null) delay(80)
                    }
                    assertEquals(1, played)
                    assertNull(audio.error)
                    audio.pause()
                    audio.say("apple") { fail("Background speech") }
                    assertNull(audio.speaking)
                    assertNull(audio.recording)
                } finally {
                    audio.close()
                    scope.cancel()
                }
            }
        }
    }
}
