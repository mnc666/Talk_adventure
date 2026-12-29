package com.englishwei.app.media

import android.annotation.SuppressLint
import android.content.Context
import com.englishwei.app.learningFiles
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.englishwei.app.domain.SpeechGate
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

const val RATE = 16000

fun wav(data: ByteArray): ByteArray = ByteBuffer.allocate(44 + data.size)
    .order(ByteOrder.LITTLE_ENDIAN)
    .put("RIFF".toByteArray()).putInt(36 + data.size).put("WAVEfmt ".toByteArray())
    .putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2)
    .putShort(2).putShort(16).put("data".toByteArray()).putInt(data.size).put(data).array()

fun Context.audioFile(id: String) = File(learningFiles, "audio/$id.wav")
fun Context.videoFile(id: String) = File(learningFiles, "videos/$id.mp4")

@SuppressLint("MissingPermission")
suspend fun capturePcm(short: Boolean, finished: () -> Boolean, tick: (Int, Boolean) -> Unit): ByteArray? {
    val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    check(min > 0)
    val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min * 2, 6400))
    try {
        check(recorder.state == AudioRecord.STATE_INITIALIZED)
        recorder.startRecording()
        check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING)
        val data = ByteArrayOutputStream()
        val frame = ShortArray(320)
        val gate = SpeechGate(short)
        val bytes = ByteBuffer.allocate(640).order(ByteOrder.LITTLE_ENDIAN)
        var count = 0
        while (!finished() && count < (if (short) 1500 else 6000)) {
            currentCoroutineContext().ensureActive()
            val n = recorder.read(frame, 0, frame.size, AudioRecord.READ_BLOCKING)
            check(n > 0)
            var energy = 0.0
            bytes.clear()
            for (i in 0 until n) {
                bytes.putShort(frame[i])
                energy += frame[i].toDouble() * frame[i]
            }
            data.write(bytes.array(), 0, n * 2)
            count++
            if (gate.accept(sqrt(energy / n))) break
            if (count % 5 == 0) tick(count / 50, gate.heard)
            if (!gate.heard && count >= 500) break
        }
        return if (gate.heard) wav(data.toByteArray()) else null
    } finally {
        runCatching { recorder.stop() }
        recorder.release()
    }
}
