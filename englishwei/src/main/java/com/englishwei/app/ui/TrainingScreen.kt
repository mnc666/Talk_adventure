package com.englishwei.app.ui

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
fun SpeechPanel(target: Target, attempts: List<Attempt>, jobs: List<PendingJob>, vm: PracticeViewModel,
                audio: PracticeAudio, allowDemo: Boolean = true) {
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ audio.mic(target) }, enabled = !vm.busy && (recording || free)) {
                Text(when {
                    recording -> "结束"
                    attempt != null -> "重新录音"
                    target.type == "PASSAGE" -> "整段跟读"
                    else -> "开始录音"
                })
            }
            if (allowDemo) TextButton({ audio.say(target.text) }, enabled = free) { Text("听示范") }
            val playable = attempt?.audioId ?: attempts.firstOrNull {
                it.targetId == target.id && it.audioId != null && it.status == "READY"
            }?.audioId
            if (playable != null) TextButton({ audio.replay(playable) }, enabled = free) { Text("听录音") }
        }
        Text(if (vm.sync.online) "开始录音即同意将本次录音和目标英文交给讯飞评测。断网时保存在本机，联网后自动补评。"
            else "本机练习只保存录音，开启在线服务后也不会补传这次录音。重新录音会替换这项的待评任务。", style = MaterialTheme.typography.bodySmall, color = Muted)
        if (audio.available == false && allowDemo) Text("请在系统语音设置安装离线英语语音包。", color = Muted)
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
    val audio = rememberPracticeAudio(vm::save)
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
                TrainingScreen(vm, current, cards!!.size, p, example, photo, all, jobs, audio)
            }
        } else {
            PassagePracticeScreen(vm, scene, cards.orEmpty(), lines, photo, all, jobs, audio, leave, capture, watch)
        }
    }
}

@Composable
private fun TrainingScreen(vm: PracticeViewModel, card: Card, count: Int, p: TrainingProgress,
                           example: Sentence, photo: File, attempts: List<Attempt>, jobs: List<PendingJob>,
                           audio: PracticeAudio) {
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
    LaunchedEffect(audio.available, p.phase) {
        if (p.phase == Phase.LISTEN && !p.demonstrated && (audio.available != null || !vm.auto)) {
            val play = vm.auto && audio.available == true
            if (training.demonstrate(card) && play && audio.recording == null) audio.say(word)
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
                    Text(example.en, fontSize = 19.sp, lineHeight = 27.sp)
                    Text(example.zh.ifEmpty { "正在等待单句翻译" }, color = Muted)
                    TextButton({ audio.say(example.en) }, enabled = free) { Text("听例句") }
                }
            } else {
                LocalPhoto(photo, Modifier.fillMaxWidth().height(110.dp).clip(Rounded), 720, "圈选图")
                Heading(if (phrase) "手写填空" else "听音拼写")
                Text(hideTarget(card.gloss, word), color = Pine, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                if (phrase) Text(example.gap(item), fontSize = 18.sp)
                if (example.zh.isNotBlank()) Text(hideTarget(example.zh, word), color = Muted)
                speech?.audioId?.let { id ->
                    TextButton({ audio.replay(id) }, enabled = free) { Text("听我的跟读") }
                }
            }
            if (!writing || speech?.status == "INVALID")
                SpeechPanel(target, attempts, jobs, vm, audio, !writing)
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
        Row {
            TextButton({
                audio.say(card.item.surface)
                vm.edit { vm.training.hint(card, 1) }
            }, enabled = free) { Text("重听") }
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
