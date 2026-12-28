package com.englishwei.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.englishwei.app.data.Target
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
    var available by mutableStateOf<Boolean?>(null)
    var askPermission: (Target) -> Unit = {}
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var capture: Job? = null
    private val finish = AtomicBoolean()

    fun init() {
        tts = TextToSpeech(context) { status ->
            scope.launch {
                val engine = tts ?: return@launch
                available = runCatching {
                    val voice = engine.voices.orEmpty().filter { it.locale.language == "en" &&
                        !it.isNetworkConnectionRequired && "notInstalled" !in it.features.orEmpty() }
                        .maxByOrNull { if (it.locale == Locale.US) 1 else 0 }
                    status == TextToSpeech.SUCCESS && voice != null &&
                        engine.setVoice(voice) == TextToSpeech.SUCCESS
                }.getOrDefault(false)
            }
        }
    }

    fun stop() {
        tts?.stop()
        player?.release()
        player = null
    }

    fun pause() {
        stop()
        capture?.cancel()
    }

    fun close() {
        pause()
        tts?.shutdown()
        tts = null
    }

    fun say(text: String) {
        if (recording != null) return
        stop()
        error = null
        if (available != true || tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "example") != TextToSpeech.SUCCESS)
            error = "请在系统语音设置中安装并选用离线英语语音。"
    }

    fun replay(id: String) {
        if (recording != null) return
        stop()
        error = null
        try {
            val p = MediaPlayer()
            player = p
            p.setDataSource(context.audioFile(id).absolutePath)
            p.setOnPreparedListener { if (it === player) it.start() }
            p.setOnCompletionListener { if (it === player) stop() }
            p.setOnErrorListener { _, _, _ -> stop(); error = "录音无法播放，请重录。"; true }
            p.prepareAsync()
        } catch (_: Exception) { stop(); error = "未找到录音，请重录。" }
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
        audio.init()
        audio.askPermission = { requested = it; launcher.launch(Manifest.permission.RECORD_AUDIO) }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) { requested = null; audio.pause() }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); audio.close() }
    }
    return audio
}
