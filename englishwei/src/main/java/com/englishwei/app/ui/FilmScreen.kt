package com.englishwei.app.ui

import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.englishwei.app.data.BetaApi
import com.englishwei.app.data.CaptionCue
import com.englishwei.app.data.ServiceError
import com.englishwei.app.domain.CaptionDisplay
import com.englishwei.app.domain.validateTimes
import com.englishwei.app.media.VideoSettings
import com.englishwei.app.media.savedPlaybackPosition
import com.englishwei.app.media.videoFile
import kotlinx.coroutines.delay

@androidx.media3.common.util.UnstableApi
@Composable
fun FilmScreen(vm: PracticeViewModel, api: BetaApi, id: String, back: () -> Unit) {
    val instance by remember(id) { vm.dao.watchVideo(id) }.collectAsStateWithLifecycle(null)
    val video = instance ?: return
    val rows by remember(id) { vm.dao.captions(id) }.collectAsStateWithLifecycle(null)
    val cues = rows ?: return
    val jobs by remember(id) { vm.dao.jobs(id) }.collectAsStateWithLifecycle(emptyList())
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val mix = remember(video.mediaId) { FilmMix(context, video.mediaId) }
    val restored by produceState<VideoSettings?>(null, mix) { value = mix.restore() }
    val initial = restored ?: return
    val player = remember(id, owner) {
        ExoPlayer.Builder(context).setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true).build()
    }
    var position by rememberSaveable(id) { mutableLongStateOf(savedPlaybackPosition(initial.positionMs, video.durationMs)) }
    var tab by rememberSaveable(id) { mutableIntStateOf(0) }
    var showEnglish by rememberSaveable(id) { mutableStateOf(initial.english) }
    var showChinese by rememberSaveable(id) { mutableStateOf(initial.chinese) }
    val display = CaptionDisplay(showEnglish, showChinese)
    var unavailable by remember(id) { mutableStateOf<String?>(null) }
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
    FilmSoundtrack(player, mix)
    LaunchedEffect(player, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                position = player.currentPosition
                delay(50)
            }
        }
    }
    val showing by remember(id, cues) {
        derivedStateOf { cues.firstOrNull { position >= it.startMs && position < it.endMs } }
    }
    val text = showing?.let { display.lines(it.english, it.chinese) }
    fun checkService(needsAudio: Boolean, proceed: suspend () -> Unit) {
        unavailable = null
        vm.edit {
            val binding = api.access.value.binding
            val status = try {
                api.send(binding, "v1/captions/status")
            } catch (e: ServiceError) {
                if (e.status != 404) throw e
                unavailable = "请先配置并重启字幕服务，本次没有上传音频。"
                return@edit
            }
            val missing = buildList {
                if (needsAudio && !status.optBoolean("asr")) add("录音文件转写")
                if (!status.optBoolean("translation")) add("机器翻译")
            }
            if (missing.isNotEmpty()) {
                unavailable = "尚未配置" + missing.joinToString("和") + "，本次没有上传音频。"
            } else if (vm.sync.matches(binding)) proceed()
        }
    }
    Column(Modifier.fillMaxSize()) {
        FilmActions(player, mix, display, video.durationMs, cues, mix.loaded && !vm.busy && !failure, back)
        Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black)) {
            AndroidView({ PlayerView(it).apply { this.player = player } }, Modifier.fillMaxSize())
            if (text != null && !text.empty) Column(Modifier.align(Alignment.BottomCenter)
                .padding(start = 12.dp, end = 12.dp, bottom = 64.dp)
                .background(Color.Black.copy(alpha = .74f), Rounded).padding(12.dp)) {
                text.english?.let { Text(it, color = Color.White, fontSize = 18.sp, lineHeight = 23.sp) }
                text.chinese?.let { Text(it, color = Lime, fontSize = 17.sp, lineHeight = 22.sp) }
            }
        }
        if (failure) Text("本机视频无法播放，请检查文件。", color = MaterialTheme.colorScheme.error)
        TabRow(tab) {
            Tab(tab == 0, onClick = { tab = 0 }, text = { Text("双语字幕") })
            Tab(tab == 1, onClick = { tab = 1 }, text = { Text(if (mix.track == null) "背景音乐" else "背景音乐 · 已添加") })
        }
        val panel = Modifier.fillMaxWidth().weight(.9f)
        if (tab == 1) MusicPanel(player, mix, panel)
        else Column(panel.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CaptionChoice("英文", showEnglish) { showEnglish = !showEnglish }
                CaptionChoice("中文", showChinese) { showChinese = !showChinese }
                if (!display.visible) Text("字幕已隐藏", color = Muted)
            }
            if (!vm.sync.online) Text("在线服务已暂停，可在本机修改字幕或撤回授权。先前的待办和撤回指令将在重新开启后同步。", color = Muted)
            if (video.consentAt == null) {
                val withdrawal = jobs.firstOrNull {
                    it.type == "REVOKE" && it.consentVersion == video.revision &&
                        it.state in setOf("QUEUED", "BLOCKED")
                }
                if (withdrawal == null) {
                    Text("按实际说出的英文逐句转写、翻译，随视频进度显示。只处理人声所在的原音轨。", color = Muted)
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
                Button({ player.pause(); checkService(cues.isEmpty()) { consent = true } },
                    enabled = vm.sync.online && !vm.busy, modifier = Modifier.fillMaxWidth()) {
                    Text(if (cues.isEmpty()) "生成同步双语字幕" else "允许补译字幕")
                }
            } else {
                if (cues.isNotEmpty()) {
                    val done = cues.count { it.chinese.isNotBlank() }
                    Text("已转写 ${cues.size} 句 · 中文已完成 $done/${cues.size}", color = Pine)
                    if (done < cues.size) LinearProgressIndicator(progress = { done.toFloat() / cues.size }, modifier = Modifier.fillMaxWidth())
                }
                TextButton({ vm.edit { vm.sync.consent(id, false) } }) { Text("撤回字幕授权") }
                jobs.firstOrNull { it.type != "REVOKE" && it.state == "QUEUED" && vm.sync.matches(it.bindingId) }?.let {
                    Text(it.reason.ifBlank { if (cues.isEmpty()) "等待联网转写，可先看视频。" else "字幕翻译中…" }, color = Muted)
                }
                jobs.firstOrNull { it.type != "REVOKE" && it.state == "BLOCKED" && vm.sync.matches(it.bindingId) }?.let { job ->
                    Text(job.reason, color = Muted)
                    TextButton({ checkService(job.type == "ASR") { vm.sync.retry(job.id) } },
                        enabled = !vm.busy) { Text("继续处理") }
                }
            }
            (unavailable ?: vm.problem)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (display.visible) cues.forEach { line ->
                val visible = display.lines(line.english, line.chinese)
                StudyPanel {
                    visible.english?.let { Text(it, color = if (line == showing) Pine else Charcoal) }
                    visible.chinese?.let { Text(it, color = if (line == showing) Pine else Muted) }
                    if (visible.empty) Text("中文待补译", color = Muted)
                    Row {
                        TextButton({ player.seekTo(line.startMs); player.play() }) {
                            Text("播放第 ${line.ordinal + 1} 句 · " + DateUtils.formatElapsedTime(line.startMs / 1000))
                        }
                        TextButton({ player.pause(); editing = line }) { Text("修改") }
                    }
                }
            }
        }
    }
    if (consent) AlertDialog(onDismissRequest = { consent = false }, title = { Text("允许处理本段字幕？") },
        text = { Text("将视频原声交给讯飞转写，再将识别出的英文逐句翻译为中文。不会上传视频画面或添加的背景音乐。断网后会在联网时继续，服务商可能按其政策保留数据。撤回后会取消未发送任务，已发出的请求无法撤回。") },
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
private fun CaptionChoice(label: String, selected: Boolean, change: () -> Unit) {
    FilterChip(selected, change, label = { Text(label) }, leadingIcon = if (selected) {
        { Icon(Icons.Default.Check, contentDescription = null, Modifier.size(18.dp)) }
    } else null)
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
