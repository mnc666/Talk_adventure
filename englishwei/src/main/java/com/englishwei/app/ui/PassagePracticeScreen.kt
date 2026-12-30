package com.englishwei.app.ui

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.englishwei.app.data.*
import com.englishwei.app.data.Target
import com.englishwei.app.domain.Sentence
import com.englishwei.app.domain.Token
import java.io.File

@Composable
private fun SpokenText(line: Sentence, free: Boolean, recording: Boolean, marked: Token?,
                       selectWord: (Int, Boolean) -> Unit, size: Int = 19) {
    PracticeEnglish(line, free || recording, selectWord, size, marked.takeIf { recording })
    if (recording) {
        Text(if (marked == null) "录音中可点选一个词，保存后单独练。"
            else "已选 ${marked.text} · 保存后单独练，再点一次取消。", color = Pine,
            style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun PassagePracticeScreen(vm: PracticeViewModel, scene: Exploration, cards: List<Card>, lines: List<Sentence>,
                          photo: File, all: List<Attempt>, jobs: List<PendingJob>, audio: PracticeAudio,
                          leave: () -> Unit, capture: () -> Unit, watch: (String) -> Unit,
                          selectWord: (Int, Boolean) -> Unit, marked: Token? = null) {
    val videos by remember(scene.id) { vm.dao.videos(scene.id) }.collectAsStateWithLifecycle(emptyList())
    var chosen by rememberSaveable(scene.id) { mutableIntStateOf(-1) }
    var history by rememberSaveable(scene.id) { mutableStateOf(false) }
    val free = audio.recording == null && !vm.busy
    val completed = scene.step == Step.COMPLETE
    val required = all.filter { it.active && it.kind == "SPEECH" &&
        (it.sceneItemId != null || it.targetType == "PASSAGE") }
    val invalid = required.filter { it.status == "INVALID" }
    val pending = required.count { it.status == "PENDING" || it.status == "BLOCKED" }
    val scroll = rememberScrollState()
    LaunchedEffect(completed) { scroll.scrollTo(0) }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (completed) {
            StudyPanel(true) {
                Heading(when {
                    invalid.isNotEmpty() -> "需要补录"
                    pending > 0 -> "已完成 · 待评分"
                    else -> "探索完成"
                })
                Text("已练 ${cards.size} 项 · 整段已跟读" + if (pending > 0) " · $pending 项待评分" else "")
            }
            if (invalid.isEmpty()) {
                Button({ audio.stop(); capture() }, enabled = free, modifier = Modifier.fillMaxWidth()) {
                    Text(if (videos.isEmpty()) "录制我的视频" else "再拍一段")
                }
                OutlinedButton({ audio.stop(); leave() }, enabled = free, modifier = Modifier.fillMaxWidth()) {
                    Text("回到首页，开始新探索")
                }
            }
            videos.forEach { v ->
                OutlinedButton({ audio.stop(); watch(v.id) }, enabled = free, modifier = Modifier.fillMaxWidth()) {
                    Text("回看视频  ·  " + DateFormat.format("MM-dd HH:mm", v.createdAt) +
                        "  ·  " + (v.durationMs / 1000) + " 秒")
                }
            }
        }
        for (card in cards.filter { c -> invalid.any { it.sceneItemId == c.item.id } }) {
            Heading("补录 · " + card.item.surface)
            SpeechPanel(Target.card(card), all, jobs, vm, audio)
        }
        LocalPhoto(photo, Modifier.fillMaxWidth().height(155.dp).clip(Rounded), 1024, "原圈选图")
        Heading("双语原文")
        VoiceHelp(audio)
        Text("点英文单词可单独跟读，点「练本句」练整句。完成探索需另外录一次整段。", color = Muted)
        lines.forEachIndexed { index, line ->
            val target = Target.line(scene.id, index, line.en)
            StudyPanel {
                SpokenText(line, free, audio.recording == target, marked, selectWord, size = 20)
                Text(line.zh.ifEmpty { if (vm.sync.online) "等待单句翻译" else "请参看整段译文" },
                    Modifier.fillMaxWidth().clickable(enabled = free) {
                        chosen = if (chosen == index) -1 else index
                    }, color = Muted)
                Row {
                    DemoButton(audio, line.en, "听本句", free)
                    TextButton({ chosen = if (chosen == index) -1 else index }, enabled = free) {
                        Text(if (chosen == index) "收起" else "练本句")
                    }
                    if (chosen != index) {
                        TextButton({ selectWord(line.start, false) }, enabled = free) { Text("选词练习") }
                    }
                }
            }
            if (chosen == index) SpeechPanel(target, all, jobs, vm, audio,
                pickWord = { selectWord(line.start, false) })
        }
        if (lines.any { it.zh.isBlank() }) {
            Text("整段译文", color = Muted)
            Text(scene.chinese)
        }
        Heading("整段跟读")
        val passage = Target.passage(scene)
        SpokenText(Sentence(scene.english, scene.chinese, 0, scene.english.length),
            free, audio.recording == passage, marked, selectWord)
        SpeechPanel(passage, all, jobs, vm, audio, pickWord = { selectWord(ALL_PASSAGE_WORDS, false) })
        if (cards.isNotEmpty()) {
            TextButton({ history = !history }, enabled = free) { Text(if (history) "收起练习记录" else "查看练习记录") }
            if (history) for (card in cards) {
                Heading(card.item.surface + " · " + card.gloss)
                SpeechPanel(Target.card(card), all, jobs, vm, audio)
                all.filter { it.sceneItemId == card.item.id && it.kind == "INK" }.forEach {
                    Text("拼写 · ${it.detail}  ${it.score} 分" + if (it.hintLevel > 0) " · 有提示完成" else "")
                }
            }
        }
        jobs.filter { it.type == "ASSESS" && it.state == "BLOCKED" && vm.sync.matches(it.bindingId) }.forEach { job ->
            if (all.any { it.id == job.targetId && it.sceneItemId != null }) {
                TextButton({ vm.edit { vm.sync.retry(job.id) } }, enabled = free) {
                    Text("补评 · " + cards.firstOrNull { c -> all.any {
                        it.id == job.targetId && it.sceneItemId == c.item.id } }?.item?.surface.orEmpty())
                }
            }
        }
    }
}
