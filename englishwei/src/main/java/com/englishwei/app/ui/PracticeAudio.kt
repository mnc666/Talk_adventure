package com.englishwei.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.englishwei.app.data.Target
import com.englishwei.app.domain.DemoPlayback
import com.englishwei.app.media.audioFile
import com.englishwei.app.media.capturePcm
import kotlinx.coroutines.*
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

@Stable
class PracticeAudio(private val context: Context, private val scope: CoroutineScope,
                    private val save: (Target, ByteArray) -> Unit) {
    var recording by mutableStateOf<Target?>(null)
        private set
    var timer by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
    enum class VoiceStatus { LOADING, READY, MISSING, FAILED }
    var voiceStatus by mutableStateOf(VoiceStatus.LOADING)
        private set
    var foreground by mutableStateOf(false)
        private set
    var speaking by mutableStateOf<String?>(null)
        private set
    var replaying by mutableStateOf<String?>(null)
        private set
    var askPermission: (Target) -> Unit = {}
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private val playback = DemoPlayback()
    private var engineVersion = 0L
    private var readyTimeout: Job? = null
    private var speechTimeout: Job? = null
    private var capture: Job? = null
    private val finish = AtomicBoolean()

    fun resume() {
        foreground = true
        if (tts == null || voiceStatus != VoiceStatus.READY) checkVoice()
    }

    fun checkVoice() {
        if (!foreground || recording != null) return
        stop()
        releaseVoice()
        error = null
        voiceStatus = VoiceStatus.LOADING
        val version = engineVersion
        readyTimeout = scope.launch {
            delay(7_000)
            if (engineVersion == version && voiceStatus == VoiceStatus.LOADING) {
                voiceStatus = VoiceStatus.FAILED
                releaseVoice()
            }
        }
        try {
            tts = TextToSpeech(context) { status ->
                // Some vendors report initialization failure before the constructor returns.
                scope.launch(Dispatchers.Main) {
                    if (engineVersion != version) return@launch
                    val engine = tts ?: return@launch
                    readyTimeout?.cancel()
                    voiceStatus = runCatching {
                        when {
                            status != TextToSpeech.SUCCESS -> VoiceStatus.FAILED
                            !engine.selectEnglishVoice() -> VoiceStatus.MISSING
                            engine.setOnUtteranceProgressListener(listener) != TextToSpeech.SUCCESS -> VoiceStatus.FAILED
                            else -> VoiceStatus.READY
                        }
                    }.getOrDefault(VoiceStatus.FAILED)
                    if (voiceStatus != VoiceStatus.READY) releaseVoice()
                }
            }
        } catch (_: Exception) {
            voiceStatus = VoiceStatus.FAILED
            releaseVoice()
        }
    }

    private fun TextToSpeech.selectEnglishVoice(): Boolean {
        fun Voice.offlineEnglish() = locale.language == "en" && !isNetworkConnectionRequired &&
            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in features.orEmpty()
        val candidates = voices.orEmpty().filter { it.offlineEnglish() }
            .sortedByDescending { it.locale == Locale.US }
        for (candidate in candidates) {
            if (setVoice(candidate) == TextToSpeech.SUCCESS) return true
        }
        // Some engines only expose their active voice after a locale is selected.
        return listOf(Locale.US, Locale.UK, Locale.ENGLISH).any { locale ->
            setLanguage(locale) >= TextToSpeech.LANG_AVAILABLE && voice?.offlineEnglish() == true
        }
    }

    private fun releaseVoice() {
        engineVersion++
        readyTimeout?.cancel()
        readyTimeout = null
        runCatching { tts?.shutdown() }
        tts = null
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit
        override fun onDone(utteranceId: String?) = completed(utteranceId, true)
        @Deprecated("Required by older speech engines")
        override fun onError(utteranceId: String?) = completed(utteranceId, false)
        override fun onError(utteranceId: String?, errorCode: Int) = completed(utteranceId, false)
        override fun onStop(utteranceId: String?, interrupted: Boolean) = completed(utteranceId, false)
        private fun completed(id: String?, played: Boolean) {
            scope.launch(Dispatchers.Main) { finishSpeech(id, played) }
        }
    }

    private fun finishSpeech(id: String?, played: Boolean) {
        if (!playback.finish(id, played)) return
        speechTimeout?.cancel()
        speechTimeout = null
        speaking = null
        if (!played) {
            voiceStatus = VoiceStatus.FAILED
            releaseVoice()
        }
    }

    fun stop() {
        playback.cancel()
        speechTimeout?.cancel()
        speechTimeout = null
        speaking = null
        runCatching { tts?.stop() }
        val previous = player
        player = null
        replaying = null
        previous?.release()
    }

    fun pause() {
        foreground = false
        stop()
        capture?.cancel()
    }

    fun close() {
        pause()
        releaseVoice()
    }

    fun say(text: String, onPlayed: () -> Unit = {}) {
        if (!foreground || recording != null || voiceStatus != VoiceStatus.READY) return
        stop()
        error = null
        val id = playback.begin(onPlayed)
        speaking = text
        val result = runCatching { tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) }.getOrNull()
        if (result != TextToSpeech.SUCCESS) {
            finishSpeech(id, false)
            return
        }
        speechTimeout = scope.launch {
            delay(8_000L + text.length * 180L)
            finishSpeech(id, false)
        }
    }

    fun replay(id: String) {
        if (!foreground || recording != null) return
        stop()
        error = null
        try {
            val p = MediaPlayer()
            player = p
            replaying = id
            p.setDataSource(context.audioFile(id).absolutePath)
            p.setOnPreparedListener {
                if (it === player) runCatching { it.start() }.onFailure { replayFailed(p) }
            }
            p.setOnCompletionListener { if (it === player) stop() }
            p.setOnErrorListener { source, _, _ -> replayFailed(source); true }
            p.prepareAsync()
        } catch (_: Exception) { stop(); error = "未找到录音，请重录。" }
    }

    private fun replayFailed(source: MediaPlayer) {
        if (source !== player) return
        stop()
        error = "录音无法播放，请重录。"
    }

    fun mic(target: Target) {
        if (recording != null) {
            if (recording == target) finish.set(true)
            return
        }
        stop()
        error = null
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            askPermission(target)
            return
        }
        recording = target
        finish.set(false)
        timer = "准备录音"
        capture = scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    capturePcm(target.type == "WORD" || target.type == "PHRASE", finish::get) { seconds, heard ->
                        val label = if (heard) "录音中" else "请开始朗读"
                        scope.launch { timer = "$label · $seconds 秒" }
                    }
                }
                if (bytes == null) error = "没有检测到清晰的声音，请靠近麦克风重读。"
                else save(target, bytes)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "录音中断，请检查权限或关闭其他录音应用。" }
            finally { recording = null }
        }
    }
}

@Composable
fun rememberPracticeAudio(save: (Target, ByteArray) -> Unit): PracticeAudio {
    val context = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(save)
    val audio = remember(owner) { PracticeAudio(context, scope) { target, data -> latest(target, data) } }
    var requested by remember { mutableStateOf<Target?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val target = requested
        requested = null
        if (granted && target != null) audio.mic(target)
        else if (!granted) audio.error = "录音需要麦克风权限。可再次点击录音或在系统设置授权，进度已保留。"
    }
    DisposableEffect(audio) {
        audio.askPermission = { requested = it; launcher.launch(Manifest.permission.RECORD_AUDIO) }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> audio.resume()
                Lifecycle.Event.ON_PAUSE -> audio.pause()
                Lifecycle.Event.ON_STOP -> requested = null
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); audio.close() }
    }
    return audio
}
