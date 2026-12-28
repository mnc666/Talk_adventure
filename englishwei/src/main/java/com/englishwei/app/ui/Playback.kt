package com.englishwei.app.ui

import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.util.Locale

@Composable
fun Playback(english: String) {
    val context = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    var engine by remember { mutableStateOf<TextToSpeech?>(null) }
    var error by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    DisposableEffect(owner) {
        var active = true
        var player: TextToSpeech? = null
        player = TextToSpeech(context) { status ->
            val tts = player
            if (active && tts != null) {
                val voice = if (status == TextToSpeech.SUCCESS) tts.voices?.firstOrNull {
                    it.locale.language == Locale.ENGLISH.language && !it.isNetworkConnectionRequired
                } else null
                if (voice == null || tts.setVoice(voice) != TextToSpeech.SUCCESS) error = true
                else engine = tts
            }
        }
        player.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { playing = true }
            override fun onDone(id: String?) { playing = false }
            @Deprecated("Platform callback")
            override fun onError(id: String?) { playing = false; error = true }
        })
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                player.stop()
                playing = false
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            active = false
            owner.lifecycle.removeObserver(observer)
            player.stop()
            player.shutdown()
        }
    }
    if (error) Text("无法朗读，请在系统语音设置中安装离线英语语音。", color = Muted)
    else OutlinedButton({
        if (playing) { engine?.stop(); playing = false }
        else if (engine?.speak(english, TextToSpeech.QUEUE_FLUSH, null, "passage") == TextToSpeech.ERROR)
            error = true
    }, enabled = engine != null) { Text(if (playing) "停止播放" else "播放英文原文") }
}
