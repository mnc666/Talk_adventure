package com.englishwei.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.englishwei.app.data.Exploration
import com.englishwei.app.data.Step
import com.englishwei.app.domain.Choice
import com.englishwei.app.domain.Kind

@Composable
fun SceneScreen(vm: ExploreViewModel, practice: PracticeViewModel, id: String, back: () -> Unit,
                retake: () -> Unit, capture: () -> Unit, watch: (String) -> Unit) {
    val record by remember(id) { vm.store.observe(id) }.collectAsStateWithLifecycle(null)
    val grant by vm.beta.grants.collectAsStateWithLifecycle()
    val access by vm.beta.access.collectAsStateWithLifecycle()
    val canDescribe = grant != null && access.active
    val scene = record
    val leave = { vm.cancel(id); back() }
    BackHandler(onBack = leave)
    if (scene != null && scene.step in setOf(Step.TRAIN, Step.READ, Step.COMPLETE)) {
        key(id) { StudyScreen(practice, scene, vm.photos.crop(id), leave, capture, watch) }
        return
    }
    Column(Modifier.fillMaxSize()) {
        Bar(when (scene?.step) {
            Step.REQUEST -> "照片识图"
            Step.SELECT -> "从原文选词"
            else -> "探索详情"
        }, leave)
        if (scene == null) {
            CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            return@Column
        }
        val selecting = scene.step == Step.SELECT
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            LocalPhoto(vm.photos.crop(id), Modifier.fillMaxWidth().height(210.dp).clip(Rounded), 1024, "已确认的圈选图")
            Text("${scene.level.title}  ·  ${scene.step.label}", color = Muted, fontSize = 14.sp)
            if (scene.step == Step.REQUEST) {
                if (vm.requesting == id) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Heading("正在生成双语原文…")
                    Text("圈选图已保存在本机。返回首页后可再次打开。", color = Muted)
                    OutlinedButton({ vm.cancel(id) }) { Text("停止等待") }
                } else {
                    Text(vm.failure?.takeIf { it.first == id }?.second ?:
                        if (canDescribe) "已保存圈选图，可以继续识图。" else "圈选图已保存在本机。开启在线服务并激活后，请手动识图。")
                    if (canDescribe) {
                        Text("仅发送圈选图和难度。成功生成一份原文消耗一次识图额度。", color = Muted)
                        Button({ vm.generate(id) }, enabled = vm.requesting == null,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text("重新识图") }
                    }
                    OutlinedButton({ vm.showAccess = true }, enabled = vm.requesting == null,
                        modifier = Modifier.fillMaxWidth()) {
                        Text(if (canDescribe) "内测资格与用量" else if (grant == null) "了解并开启在线服务" else "激活内测")
                    }
                    TextButton(retake) { Text("重新拍照") }
                }
            } else {
                if (selecting) Text("点单词查看语境义，再点一次取消。", color = Muted)
                val toggle: (Choice) -> Unit = { vm.toggle(id, it.key) }
                Passage(scene, selecting, toggle)
                if (selecting) {
                    val phrases = scene.choices.filter { it.kind == Kind.PHRASE }
                    if (phrases.isNotEmpty()) {
                        Heading("整组短语")
                        phrases.forEach { choice ->
                            val active = choice.key in scene.selected
                            val same = phrases.filter { it.surface.equals(choice.surface, true) }
                            val suffix = if (same.size > 1) " · 第 ${same.indexOf(choice) + 1} 处" else ""
                            FilterChip(active, { toggle(choice) },
                                label = { Text("${choice.surface}$suffix  ·  ${choice.gloss}") })
                        }
                    }
                }
                Heading("已选内容  ${scene.selected.size}")
                if (scene.selected.isEmpty()) Text(if (selecting) "没有生词也可以直接保存原文。" else "只保存了双语原文。", color = Muted)
                scene.selection().forEachIndexed { index, choice ->
                    Row(Modifier.fillMaxWidth().clip(Rounded).background(Color.White)
                        .clickable(enabled = selecting) { toggle(choice) }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("${index + 1}", color = Muted, modifier = Modifier.width(32.dp))
                        Column(Modifier.weight(1f)) {
                            Text(choice.surface, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                            val type = if (choice.kind == Kind.PHRASE) "短语" else "单词"
                            Text("$type  ·  ${choice.gloss}", color = Muted)
                        }
                        if (selecting) Icon(Icons.Filled.Close, "取消选择", tint = Pine)
                    }
                }
                if (!selecting) {
                    Text("原文和圈选图已保存在本机。", color = Muted)
                    Playback(scene.english)
                }
            }
        }
        if (selecting) {
            Button({ vm.save(id) }, enabled = !vm.busy, modifier = Modifier.padding(16.dp)
                .fillMaxWidth().heightIn(min = 52.dp)) {
                Text(if (scene.selected.isEmpty()) "只保存原文" else "保存原文和 ${scene.selected.size} 项选词")
            }
        }
    }
}

@Composable
private fun Passage(scene: Exploration, selecting: Boolean, toggle: (Choice) -> Unit) {
    val words = scene.choices.filter { it.kind == Kind.WORD }
    val marked = buildAnnotatedString {
        append(scene.english)
        scene.selection().forEach {
            addStyle(if (it.kind == Kind.WORD) SpanStyle(
                background = Lime, color = Pine, fontWeight = FontWeight.Bold
            ) else SpanStyle(color = Pine, textDecoration = TextDecoration.Underline),
                it.start, it.end)
        }
    }
    Column(Modifier.fillMaxWidth().clip(Rounded).background(Color.White).padding(18.dp)) {
        val style = MaterialTheme.typography.titleLarge.copy(color = Charcoal, lineHeight = 36.sp)
        if (selecting) {
            ClickableText(marked, style = style, onClick = { offset ->
                words.firstOrNull { offset >= it.start && offset < it.end }?.let(toggle)
            })
        } else Text(marked, style = style)
        Spacer(Modifier.height(10.dp))
        Text(scene.chinese, fontSize = 16.sp, lineHeight = 25.sp, color = Muted)
    }
}
