package com.englishwei.app.ui

import android.content.Context
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.englishwei.app.domain.musicDrifted
import com.englishwei.app.domain.musicPosition
import com.englishwei.app.media.MusicTrack
import com.englishwei.app.media.VideoMusic
import com.englishwei.app.media.VideoSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal class FilmMix(context: Context, val id: String) {
    private val storage = VideoMusic(context, id)
    private val legacy = context.getSharedPreferences("film-mix", Context.MODE_PRIVATE)
    private var saved = VideoSettings(true, true, .2f, 0L)
    var gain by mutableFloatStateOf(.2f)
    var loaded by mutableStateOf(false)
        private set
    var track by mutableStateOf<MusicTrack?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)

    suspend fun restore(): VideoSettings {
        try {
            saved = storage.loadSettings() ?: saved.copy(
                gain = legacy.getFloat("music-$id", .2f).takeIf { it in 0f..1f } ?: .2f)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { problem = "无法读取上次保存的设置，请检查存储空间。" }
        gain = saved.gain
        return saved
    }

    suspend fun save(settings: VideoSettings) {
        storage.saveSettings(settings)
        saved = settings
    }

    suspend fun saveGain() {
        if (busy || !loaded) return
        busy = true
        try {
            save(saved.copy(gain = gain))
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { problem = "音量未保存，请点击右上角保存重试。" }
        finally { busy = false }
    }

    suspend fun load() = update { storage.load() }
    suspend fun replace(uri: Uri) = update { storage.replace(uri) }
    suspend fun remove() = update { storage.clear(); null }

    private suspend fun update(change: suspend () -> MusicTrack?) {
        if (busy) return
        busy = true
        problem = null
        try {
            track = change()
            loaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: IllegalArgumentException) {
            problem = "请选择可播放的纯音频文件，大小不超过 32 MB，时长不超过 15 分钟。"
        } catch (_: Exception) {
            problem = "无法处理配乐，请检查文件和可用空间。原视频未更改。"
        } finally { busy = false }
    }
}

/** Never attach the music to the source MP4. Caption extraction reads the microphone track only. */
@Composable
internal fun FilmSoundtrack(video: Player, mix: FilmMix) {
    val context = LocalContext.current
    LaunchedEffect(mix) { mix.load() }
    val track = mix.track ?: return
    val music = remember(video, track.file) { ExoPlayer.Builder(context).build() }
    SideEffect { music.volume = mix.gain }
    DisposableEffect(video, music) {
        var failed = false
        fun sync(force: Boolean) {
            if (failed) return
            val target = musicPosition(video.currentPosition, track.durationMs)
            if (!video.isPlaying) music.pause()
            if (force || musicDrifted(target, music.currentPosition, track.durationMs)) music.seekTo(target)
            if (video.isPlaying) music.play()
        }
        val follower = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = sync(isPlaying)
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo,
                                                 reason: Int) = sync(true)
        }
        music.addListener(object : Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                failed = true
                mix.problem = "配乐无法播放，请更换音频。视频原声仍可播放。"
            }
        })
        music.volume = mix.gain
        music.repeatMode = Player.REPEAT_MODE_ONE
        music.setMediaItem(MediaItem.fromUri(Uri.fromFile(track.file)))
        video.addListener(follower)
        sync(true)
        music.prepare()
        onDispose {
            video.removeListener(follower)
            music.release()
        }
    }
    LaunchedEffect(video, music) {
        while (true) {
            delay(750)
            if (!video.isPlaying || !music.isPlaying) continue
            val target = musicPosition(video.currentPosition, track.durationMs)
            if (musicDrifted(target, music.currentPosition, track.durationMs)) music.seekTo(target)
        }
    }
}

@Composable
internal fun MusicPanel(video: Player, mix: FilmMix, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { mix.replace(uri) }
    }
    val track = mix.track
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (track != null) {
            Text(track.name, color = Pine, style = MaterialTheme.typography.titleMedium,
                overflow = TextOverflow.Ellipsis, maxLines = 1)
            Text("时长 " + DateUtils.formatElapsedTime(track.durationMs / 1000) + " · 跟随视频播放，短音频自动循环", color = Muted)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("配乐音量")
                Slider(mix.gain, { mix.gain = it }, Modifier.weight(1f).padding(horizontal = 8.dp)
                    .semantics { contentDescription = "配乐音量" }, enabled = !mix.busy,
                    onValueChangeFinished = { scope.launch { mix.saveGain() } })
                Text("${(mix.gain * 100).roundToInt()}%")
            }
        } else {
            Text("为这段视频添加配乐", style = MaterialTheme.typography.titleMedium, color = Pine)
            Text("选择手机中的音频，最多 15 分钟、32 MB。", color = Muted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button({
                video.pause()
                picker.launch(arrayOf("audio/*"))
            }, enabled = !mix.busy, modifier = Modifier.weight(1f)) {
                Text(if (track == null) "选择背景音乐" else "更换音乐")
            }
            if (track != null) OutlinedButton({
                video.pause()
                scope.launch { mix.remove() }
            }, enabled = !mix.busy) { Text("移除配乐") }
        }
        if (mix.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        mix.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Text("导出时会混合原声和配乐，音量调到 0 可只保留原声。生成字幕时不会发送配乐。", color = Muted)
    }
}
