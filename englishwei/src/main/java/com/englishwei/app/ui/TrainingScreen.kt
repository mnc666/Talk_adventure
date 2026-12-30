package com.englishwei.app.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.englishwei.app.data.*
import com.englishwei.app.data.Target
import com.englishwei.app.domain.*
import java.io.File

@Composable
fun StudyPanel(dark: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(Rounded).background(if (dark) Pine else Color.White)
        .padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalContentColor provides if (dark) Color.White else Charcoal) { content() }
    }
}

@Composable
fun DemoButton(audio: PracticeAudio, text: String, label: String, enabled: Boolean,
               onPlayed: () -> Unit = {}) {
    val playing = audio.speaking == text
    TextButton({
        if (playing) audio.stop() else audio.say(text, onPlayed)
    }, enabled = enabled && audio.foreground && audio.voiceStatus == PracticeAudio.VoiceStatus.READY) {
        Text(if (playing) "停止播放" else label)
    }
}

@Composable
private fun ReplayButton(audio: PracticeAudio, id: String, label: String, enabled: Boolean) {
    val playing = audio.replaying == id
    TextButton({ if (playing) audio.stop() else audio.replay(id) }, enabled = enabled) {
        Text(if (playing) "停止回放" else label)
    }
}

@Composable
fun VoiceHelp(audio: PracticeAudio) {
    val context = LocalContext.current
    when (audio.voiceStatus) {
        PracticeAudio.VoiceStatus.READY -> return
        PracticeAudio.VoiceStatus.LOADING -> {
            Text("正在准备英文示范…", color = Muted)
            return
        }
        PracticeAudio.VoiceStatus.MISSING ->
            Text("未找到离线英语语音。请在系统语音设置中安装或选择英语语音包。仍可录音和回听。", color = Muted)
        PracticeAudio.VoiceStatus.FAILED ->
            Text("英文示范暂时无法播放，请重新检测语音引擎。仍可录音和回听。", color = Muted)
    }
    Row {
        TextButton({
            val opened = runCatching {
                context.startActivity(Intent("com.android.settings.TTS_SETTINGS"))
            }.isSuccess
            if (!opened) {
                Toast.makeText(context, "请在系统设置中搜索“文字转语音”", Toast.LENGTH_LONG).show()
            }
        }, enabled = audio.recording == null) { Text("语音设置") }
        TextButton({ audio.checkVoice() }, enabled = audio.recording == null) { Text("重新检测") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeechPanel(target: Target, attempts: List<Attempt>, jobs: List<PendingJob>, vm: PracticeViewModel,
                audio: PracticeAudio, allowDemo: Boolean = true, onDemo: () -> Unit = {},
                pickWord: (() -> Unit)? = null) {
    val attempt = attempts.firstOrNull { it.active && it.targetId == target.id && it.kind == "SPEECH" }
    val recording = audio.recording == target
    val free = audio.recording == null
    val short = target.type == "WORD" || target.type == "PHRASE"
    StudyPanel {
        if (recording) {
            Text(audio.timer, color = Pine, fontWeight = FontWeight.Bold)
            Text(if (short) "朗读后停顿片刻，自动结束。" else "读完整段或本句后，手动点结束。", color = Muted)
        } else if (attempt != null) {
            when (attempt.status) {
                "READY" -> {
                    Text("发音 ${attempt.score} 分", color = Pine, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(attempt.detail)
                }
                "LOCAL" -> Text("录音仅保存在本机。需要评分时，开启在线服务后重新跟读。", color = Pine)
                "INVALID" -> Text(attempt.detail + "，请补录。", color = MaterialTheme.colorScheme.error)
                else -> {
                    Text("录音已保存 · 待评分", color = Pine, fontWeight = FontWeight.Bold)
                    if (attempt.status == "PENDING") Text(if (vm.sync.online)
                        attempt.detail.ifBlank { "联网后自动补评，不影响继续练习。" }
                        else "在线服务已暂停，待评任务保留在本机。", color = Muted)
                    if (attempt.status == "BLOCKED") {
                        Text(attempt.detail, color = Muted)
                        jobs.firstOrNull { it.targetId == attempt.id && vm.sync.matches(it.bindingId) }?.let { job ->
                            TextButton({ vm.edit { vm.sync.retry(job.id) } }) { Text("重新提交评测") }
                        }
                    }
                }
            }
        } else {
            Text(if (short) "跟读一次，停顿后自动结束。" else "开始朗读后，请手动点结束。", color = Muted)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ audio.mic(target) }, enabled = !vm.busy && (recording || free)) {
                Text(when {
                    recording -> "结束"
                    attempt != null -> "重新录音"
                    target.type == "PASSAGE" -> "整段跟读"
                    else -> "开始录音"
                })
            }
            if (allowDemo) DemoButton(audio, target.text, "听示范", free, onDemo)
            attempt?.audioId?.let { ReplayButton(audio, it, "听录音", free) }
            if (pickWord != null && !recording) {
                OutlinedButton(pickWord, enabled = free && !vm.busy) { Text("选词练习") }
            }
        }
        if (attempt?.audioId == null) {
            attempts.firstOrNull { it.targetId == target.id && it.status == "READY" && it.audioId != null }
                ?.audioId?.let { ReplayButton(audio, it, "听上次有效录音", free) }
        }
        Text(if (vm.sync.online) "开始录音即同意将本次录音和目标英文交给讯飞评测。断网时保存在本机，联网后自动补评。"
            else "本机练习只保存录音，开启在线服务后也不会补传这次录音。重新录音会替换这项的待评任务。", style = MaterialTheme.typography.bodySmall, color = Muted)
        audio.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
fun StudyScreen(vm: PracticeViewModel, scene: Exploration, photo: File, leave: () -> Unit,
                capture: () -> Unit, watch: (String) -> Unit) {
    val id = scene.id
    val dao = vm.dao
    val cards by produceState<List<Card>?>(null, id) { value = vm.training.open(id) }
    val progress by remember(id) { dao.progress(id) }.collectAsStateWithLifecycle(null)
    val attempts by remember(id) { dao.attempts(id) }.collectAsStateWithLifecycle(null)
    val jobs by remember(id) { dao.jobs(id) }.collectAsStateWithLifecycle(emptyList())
    val translations by remember(id) { dao.translations(id) }.collectAsStateWithLifecycle(emptyList())
    val lines = remember(scene.english, translations) {
        sentences(scene.english, scene.chinese).mapIndexed { i, line ->
            if (line.zh.isNotBlank()) line else line.copy(zh = translations.firstOrNull { it.ordinal == i }?.chinese.orEmpty())
        }
    }
    LaunchedEffect(id, cards) {
        if (cards == null || !vm.sync.online) return@LaunchedEffect
        for ((index, line) in lines.withIndex()) if (line.zh.isEmpty()) vm.training.lineTranslation(id, index)
        vm.sync.schedule()
    }
    val p = progress
    val current = cards?.find { it.item.id == p?.currentItemId }
    val all = attempts
    if (all == null || cards == null || (scene.step == Step.TRAIN && (p == null || current == null))) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    var position by rememberSaveable(id) { mutableStateOf<Int?>(null) }
    var picked by rememberSaveable(id) { mutableStateOf(false) }
    var marked by remember(id) { mutableStateOf<MarkedWord?>(null) }
    val audio = rememberPracticeAudio { target, bytes ->
        val selection = marked?.takeIf { it.recording == target && target.scene == id }
        marked = null
        vm.save(target, bytes) {
            if (selection != null) {
                position = selection.word.start
                picked = true
            }
        }
    }
    // Interrupted or silent recordings never reach the save callback.
    LaunchedEffect(audio.recording) { if (audio.recording == null) marked = null }
    val practiceLine = position?.let { offset ->
        if (offset == ALL_PASSAGE_WORDS) Sentence(scene.english, scene.chinese, 0, scene.english.length)
        else lines.firstOrNull { offset in it.start until it.end }
    }
    fun selectWord(offset: Int, direct: Boolean) {
        val recording = audio.recording
        if (recording != null) {
            if (direct && recording.scene == id) marked = recording.toggleWord(lines, offset, marked)
            return
        }
        if (vm.busy) return
        audio.stop()
        audio.error = null
        position = offset
        picked = direct
    }
    if (practiceLine != null) {
        WordPracticeDialog(id, practiceLine, position.takeIf { picked }, all, jobs, vm, audio,
            choose = { selectWord(it, true) }, dismiss = {
                audio.stop()
                audio.error = null
                position = null
            })
    }
    Column(Modifier.fillMaxSize()) {
        val title = when (scene.step) {
            Step.TRAIN -> "训练卡  ${current!!.item.sortOrder + 1} / ${cards!!.size}"
            Step.COMPLETE -> "探索回顾"
            else -> "双语原文"
        }
        Bar(title, { audio.pause(); leave() })
        vm.problem?.let {
            Text(it, Modifier.padding(horizontal = 18.dp), color = MaterialTheme.colorScheme.error)
        }
        jobs.firstOrNull { it.type == "LINE" && it.state == "BLOCKED" && vm.sync.matches(it.bindingId) }?.let { job ->
            TextButton({ vm.edit { vm.sync.retry(job.id) } }) { Text("单句翻译暂不可用 · 重试") }
        }
        if (scene.step == Step.TRAIN && p != null && current != null) {
            val example = lines.firstOrNull { current.item.start >= it.start && current.item.end <= it.end }
                ?: Sentence(scene.english, scene.chinese, 0, scene.english.length)
            key(current.item.id) {
                TrainingScreen(vm, current, cards!!.size, p, example, photo, all, jobs, audio,
                    practiceLine != null, ::selectWord)
            }
        } else {
            PassagePracticeScreen(vm, scene, cards.orEmpty(), lines, photo, all, jobs, audio,
                leave, capture, watch, ::selectWord, marked?.word)
        }
    }
}

@Composable
private fun TrainingScreen(vm: PracticeViewModel, card: Card, count: Int, p: TrainingProgress,
                           example: Sentence, photo: File, attempts: List<Attempt>, jobs: List<PendingJob>,
                           audio: PracticeAudio, wordPracticeOpen: Boolean, selectWord: (Int, Boolean) -> Unit) {
    val target = Target.card(card)
    val item = card.item
    val word = item.surface
    val phrase = card.kind == Kind.PHRASE
    val writing = p.phase == Phase.WRITE
    val feedback = p.phase == Phase.WRITTEN
    var editing by rememberSaveable(writing, p.confirmedWords.size) { mutableIntStateOf(-1) }
    val speech = attempts.firstOrNull { it.targetId == item.id && it.kind == "SPEECH" && it.active }
    val ink = attempts.filter { it.targetId == item.id && it.kind == "INK" }
    val free = audio.recording == null && !vm.busy
    val training = vm.training
    val markDemo = { vm.played(card) }
    LaunchedEffect(audio.voiceStatus, audio.foreground, p.phase, vm.auto) {
        if (!wordPracticeOpen && p.phase == Phase.LISTEN && mayAutoRead(vm.auto, p.demonstrated,
                audio.voiceStatus == PracticeAudio.VoiceStatus.READY, audio.foreground,
                audio.recording != null || audio.speaking != null || audio.replaying != null)) {
            audio.say(word, markDemo)
        }
    }
    DisposableEffect(item.id) { onDispose { audio.stop() } }
    Column(Modifier.fillMaxSize()) {
        LinearProgressIndicator(progress = { (item.sortOrder + 1f) / count },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp), color = Pine, trackColor = Mint)
        val scroll = rememberScrollState()
        LaunchedEffect(writing, feedback) { scroll.scrollTo(0) }
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (feedback && ink.isNotEmpty()) {
                val latest = ink.first()
                StudyPanel {
                    Heading("拼写 ${latest.score} 分" + if (latest.hintLevel > 0) " · 有提示完成" else "")
                    Text("你写的是  ${latest.detail}")
                    spelling(word, latest.detail)?.corrections?.forEach { Text(it.message(), color = Pine) }
                    if (latest.score == 100) Text("拼写正确", color = Pine)
                    ink.drop(1).forEach { Text("上次 · ${it.detail}   ${it.score} 分", color = Muted) }
                    TextButton({ vm.edit { training.write(card) } }, enabled = free && speech?.status != "INVALID") {
                        Text("再写一次")
                    }
                }
            }
            if (!writing) {
                LocalPhoto(photo, Modifier.fillMaxWidth().height(148.dp).clip(Rounded), 960, "圈选图")
                StudyPanel(dark = true) {
                    Text(if (phrase) "短语 · 整组跟读" else "单词 · 听音跟读", color = Lime)
                    Text(word, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 37.sp)
                    Text(card.gloss, fontSize = 18.sp, color = Mint)
                }
                StudyPanel {
                    PracticeEnglish(example, free, selectWord)
                    Text(example.zh.ifEmpty { "正在等待单句翻译" }, color = Muted)
                    Row {
                        DemoButton(audio, example.en, "听例句", free)
                        TextButton({ selectWord(example.start, false) }, enabled = free) { Text("选词练习") }
                    }
                    VoiceHelp(audio)
                }
            } else {
                LocalPhoto(photo, Modifier.fillMaxWidth().height(110.dp).clip(Rounded), 720, "圈选图")
                Heading(if (phrase) "手写填空" else "听音拼写")
                Text(hideTarget(card.gloss, word), color = Pine, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                if (phrase) Text(example.gap(item), fontSize = 18.sp)
                if (example.zh.isNotBlank()) Text(hideTarget(example.zh, word), color = Muted)
                speech?.audioId?.let { id ->
                    ReplayButton(audio, id, "听我的跟读", free)
                }
            }
            if (!writing || speech?.status == "INVALID")
                SpeechPanel(target, attempts, jobs, vm, audio, !writing, markDemo)
            if (writing) WriteStep(vm, card, p, audio, editing) { editing = it }
            if (!writing) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("新卡自动朗读", Modifier.weight(1f), color = Muted)
                Switch(vm.auto, { vm.autoplay(it) })
            }
        }
        if (!writing || (editing == -1 && p.confirmedWords.size == tokens(word).size)) {
            val enabled = free && speech != null && speech.status != "INVALID"
            Button({
                audio.stop()
                vm.edit {
                    when (p.phase) {
                        Phase.WRITE -> training.score(card)
                        Phase.WRITTEN -> training.next(card)
                        else -> training.write(card)
                    }
                }
            }, enabled = enabled, modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 50.dp)) {
                Text(when {
                    speech == null -> "先完成一次跟读"
                    speech.status == "INVALID" -> "请先补录"
                    writing -> if (phrase) "提交整组拼写" else "提交拼写"
                    feedback -> if (item.sortOrder + 1 == count) "进入双语原文" else "下一张"
                    else -> "开始手写"
                })
            }
        }
    }
}

@Composable
private fun WriteStep(vm: PracticeViewModel, card: Card, p: TrainingProgress, audio: PracticeAudio,
                      editing: Int, editWord: (Int) -> Unit) {
    val words = p.confirmedWords
    val answer = tokens(card.item.surface)
    val i = if (editing >= 0) editing else words.size
    val free = !vm.busy && audio.recording == null
    if (words.isNotEmpty()) StudyPanel {
        Text("已确认 · 点单词可单独重写", color = Muted)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            words.forEachIndexed { index, word ->
                FilterChip(index == editing, { editWord(index) }, { Text(word) }, enabled = free)
            }
        }
        Text(words.joinToString(" "), fontWeight = FontWeight.Bold)
    }
    if (i < answer.size) {
        Text("第 ${i + 1} / ${answer.size} 个词 · 请一次写完整个单词", color = Muted)
        key(i, words) {
            InkPad(free) { word ->
                vm.edit {
                    vm.training.confirm(card, i, word)
                    editWord(-1)
                }
            }
        }
        if (editing >= 0) TextButton({ editWord(-1) }, enabled = free) { Text("取消重写") }
        VoiceHelp(audio)
        Row {
            if (audio.voiceStatus == PracticeAudio.VoiceStatus.READY) {
                DemoButton(audio, card.item.surface, "重听", free) { vm.edit { vm.training.hint(card, 1) } }
            } else if (p.hintLevel == 0) {
                TextButton({ vm.edit { vm.training.hint(card, 2) } }, enabled = free) { Text("看首字母") }
            }
            if (p.hintLevel >= 1) TextButton({ vm.edit { vm.training.hint(card, 2) } }, enabled = free) {
                Text("看首字母")
            }
            if (p.hintLevel >= 2) TextButton({ vm.edit { vm.training.hint(card, 3) } }, enabled = free) {
                Text("看完整拼写")
            }
        }
        if (p.hintLevel >= 2) Text(if (p.hintLevel == 2) "首字母  " + answer[i].text.first()
            else card.item.surface, color = Pine, fontSize = 20.sp)
        audio.error?.let { Text(it, color = Muted) }
    }
}
