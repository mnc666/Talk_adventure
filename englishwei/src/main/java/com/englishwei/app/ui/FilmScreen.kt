package com.englishwei.app.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.englishwei.app.data.CaptionCue
import com.englishwei.app.domain.validateTimes
import com.englishwei.app.media.videoFile
import kotlinx.coroutines.delay

@androidx.media3.common.util.UnstableApi
@Composable
fun FilmScreen(vm: PracticeViewModel, id: String, back: () -> Unit) {
    val instance by remember(id) { vm.dao.watchVideo(id) }.collectAsStateWithLifecycle(null)
    val video = instance ?: return
    val cues by remember(id) { vm.dao.captions(id) }.collectAsStateWithLifecycle(emptyList())
    val jobs by remember(id) { vm.dao.jobs(id) }.collectAsStateWithLifecycle(emptyList())
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val player = remember(id) { ExoPlayer.Builder(context).build() }
    var position by rememberSaveable(id) { mutableLongStateOf(0L) }
    var mode by rememberSaveable(id) { mutableIntStateOf(1) }
    var editing by remember { mutableStateOf<CaptionCue?>(null) }
    var consent by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf(false) }
    DisposableEffect(player, owner) {
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) { failure = true }
        })
        player.setMediaItem(MediaItem.fromUri(Uri.fromFile(context.videoFile(video.mediaId))))
        player.seekTo(position)
        player.prepare()
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE) player.pause() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); player.release() }
    }
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition
            delay(60)
        }
    }
    val showing = cues.firstOrNull { position >= it.startMs && position < it.endMs }
    Column(Modifier.fillMaxSize()) {
        Bar("视频回看", back)
        Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black)) {
            AndroidView({ PlayerView(it).apply { this.player = player } }, Modifier.fillMaxSize())
            if (showing != null && mode != 2) Column(Modifier.align(Alignment.BottomCenter)
                .padding(start = 12.dp, end = 12.dp, bottom = 64.dp)
                .background(Color.Black.copy(alpha = .74f), Rounded).padding(12.dp)) {
                Text(showing.english, color = Color.White, fontSize = 18.sp)
                if (mode == 1 && showing.chinese.isNotBlank()) Text(showing.chinese, color = Lime)
            }
        }
        Column(Modifier.fillMaxWidth().weight(.87f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (failure) Text("本机视频无法播放，请检查文件。", color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("英文", "双语", "关闭").forEachIndexed { i, name ->
                    FilterChip(mode == i, { mode = i }, label = { Text(name) })
                }
            }
            if (!vm.sync.online) Text("在线服务已暂停，可在本机修改字幕或撤回授权。先前的待办和撤回指令将在重新开启后同步。", color = Muted)
            if (video.consentAt == null) {
                val withdrawal = jobs.firstOrNull {
                    it.type == "REVOKE" && it.consentVersion == video.revision &&
                        it.state in setOf("QUEUED", "BLOCKED")
                }
                if (withdrawal == null) {
                    Text("原视频仅保存在本机。未授权时不会发送音轨。", color = Muted)
                } else {
                    Text("本机已停止处理字幕。已发出的内容无法撤回。", color = Muted)
                    if (withdrawal.state == "BLOCKED") {
                        Text("服务器尚未确认撤回。" + withdrawal.reason, color = Muted)
                        if (vm.sync.matches(withdrawal.bindingId)) {
                            TextButton({ vm.edit { vm.sync.retry(withdrawal.id) } }) { Text("重试同步撤回") }
                        }
                    } else {
                        Text("等待同步撤回，仅发送撤回指令。", color = Muted)
                    }
                }
                Button({ player.pause(); consent = true }, enabled = vm.sync.online && !vm.busy) {
                    Text(if (cues.isEmpty()) "生成同步字幕" else "允许补译字幕")
                }
            } else {
                TextButton({ vm.edit { vm.sync.consent(id, false) } }) { Text("撤回字幕授权") }
                jobs.firstOrNull { it.type != "REVOKE" && it.state == "QUEUED" && vm.sync.matches(it.bindingId) }?.let {
                    Text(it.reason.ifBlank { if (cues.isEmpty()) "等待联网转写，可先看视频。" else "字幕翻译中…" }, color = Muted)
                }
                jobs.firstOrNull { it.type != "REVOKE" && it.state == "BLOCKED" && vm.sync.matches(it.bindingId) }?.let { job ->
                    Text(job.reason, color = Muted)
                    TextButton({ vm.edit { vm.sync.retry(job.id) } }) { Text("继续处理") }
                }
            }
            vm.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            cues.forEach { line ->
                StudyPanel {
                    Text(line.english, color = if (line == showing) Pine else Charcoal)
                    if (line.chinese.isNotEmpty()) Text(line.chinese, color = Muted)
                    Row {
                        TextButton({ player.seekTo(line.startMs); player.play() }) {
                            Text("${line.startMs} – ${line.endMs} ms")
                        }
                        TextButton({ player.pause(); editing = line }) { Text("修改") }
                    }
                }
            }
        }
    }
    if (consent) AlertDialog(onDismissRequest = { consent = false }, title = { Text("允许处理本段字幕？") },
        text = { Text("仅将这段视频的音频交给讯飞转写，并把实际识别的句子交给讯飞翻译。不会上传视频画面。断网后会在联网时继续，服务商可能按其政策保留数据。撤回后会取消未发送任务，已发出的请求无法撤回。") },
        dismissButton = { TextButton({ consent = false }) { Text("只看视频") } },
        confirmButton = { Button({ consent = false; vm.edit { vm.sync.consent(id, true) } }) { Text("同意并生成") } })
    editing?.let { line ->
        EditCaption(line, cues.getOrNull(line.ordinal - 1)?.endMs ?: 0L,
            cues.getOrNull(line.ordinal + 1)?.startMs ?: video.durationMs, vm.sync.online && video.consentAt != null, { editing = null }) { revised ->
            vm.edit { vm.sync.videos.edit(revised, translateOnline = vm.sync.online); vm.sync.schedule(); editing = null }
        }
    }
}

@Composable
private fun EditCaption(line: CaptionCue, before: Long, after: Long, translate: Boolean, dismiss: () -> Unit,
                        save: (CaptionCue) -> Unit) {
    var en by remember { mutableStateOf(line.english) }
    var zh by remember { mutableStateOf(line.chinese) }
    var from by remember { mutableStateOf(line.startMs.toString()) }
    var to by remember { mutableStateOf(line.endMs.toString()) }
    val start = from.toLongOrNull() ?: -1L
    val end = to.toLongOrNull() ?: -1L
    val valid = validateTimes(start, end, after, before) && en.isNotBlank()
    AlertDialog(onDismissRequest = dismiss, title = { Text("编辑第 ${line.ordinal + 1} 句") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(en, { if (it.length <= 1000) en = it }, label = { Text("实际说出的英文") })
            OutlinedTextField(zh, { if (it.length <= 1000) zh = it }, label = { Text("中文，可手动修正") })
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(from, { from = it }, Modifier.weight(1f), label = { Text("起始 ms") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(to, { to = it }, Modifier.weight(1f), label = { Text("结束 ms") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            Text("范围 $before 至 $after 毫秒，起点须早于终点。" + if (translate) "修改英文后只重译本句。" else "修改英文后请手动填写中文。", color = Muted)
        }
    }, confirmButton = {
        Button({ save(line.copy(startMs = start, endMs = end, english = en.trim(), chinese = zh.trim())) },
            enabled = valid) { Text("保存") }
    }, dismissButton = { TextButton(dismiss) { Text("取消") } })
}
