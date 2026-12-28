package com.englishwei.app

import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class InkModelTest {
    // Opt in because the first run downloads the English model from ML Kit.
    @Test fun englishRecognizerOnDevice() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("ink") == "download" || args.getString("ink") == "offline")
        val model = DigitalInkRecognitionModel.builder(
            requireNotNull(DigitalInkRecognitionModelIdentifier.fromLanguageTag("en-US"))).build()
        val manager = RemoteModelManager.getInstance()
        if (args.getString("ink") == "download" && !Tasks.await(manager.isModelDownloaded(model)))
            Tasks.await(manager.download(model, DownloadConditions.Builder().build()), 75, TimeUnit.SECONDS)
        assertTrue(Tasks.await(manager.isModelDownloaded(model)))
        val recognizer = DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(model).build())
        try {
            val sample = Ink.Stroke.builder()
            val points = listOf(102 to 48, 86 to 35, 68 to 32, 48 to 43, 35 to 65,
                29 to 88, 35 to 112, 48 to 124, 70 to 128, 90 to 124, 104 to 112)
            for ((i, pair) in points.withIndex())
                sample.addPoint(Ink.Point.create(pair.first.toFloat(), pair.second.toFloat(), 35L * i))
            val result = Tasks.await(recognizer.recognize(Ink.builder().addStroke(sample.build()).build()),
                20, TimeUnit.SECONDS)
            assertTrue(result.candidates.any { it.text.isNotBlank() })
            InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
                putInt("candidateCount", result.candidates.size)
            })
        } finally { recognizer.close() }
    }
}
