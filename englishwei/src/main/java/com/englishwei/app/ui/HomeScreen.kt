package com.englishwei.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.englishwei.app.R
import com.englishwei.app.data.Summary
import com.englishwei.app.data.Step
import com.englishwei.app.domain.Level
import com.englishwei.app.image.decode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

val Pine = Color(0xFF124B3E)
val Charcoal = Color(0xFF142D27)
val Lime = Color(0xFFD7F79B)
val Mint = Color(0xFFE1EFDF)
val Paper = Color(0xFFF7F8F2)
val Muted = Color(0xFF536B62)
val Rounded = RoundedCornerShape(20.dp)

@Composable
fun EnglishWeiTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = lightColorScheme(
        primary = Pine, onPrimary = Color.White, primaryContainer = Mint,
        onPrimaryContainer = Pine, background = Paper, surface = Paper,
        onSurface = Charcoal, onBackground = Charcoal
    ), content = content)
}

@Composable
fun Heading(title: String) {
    Text(title, fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun Bar(title: String, back: () -> Unit, dark: Boolean = false, enabled: Boolean = true) {
    val color = if (dark) Color.White else Charcoal
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(back, enabled = enabled) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = color)
        }
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
fun LocalPhoto(file: File, modifier: Modifier, maxSide: Int, label: String) {
    val photo by produceState<android.graphics.Bitmap?>(null, file, maxSide) {
        value = withContext(Dispatchers.IO) {
            try { decode(file, maxSide) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
        }
    }
    Box(modifier.background(Color.White), contentAlignment = Alignment.Center) {
        photo?.let { Image(it.asImageBitmap(), label, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            ?: Icon(Icons.Filled.Info, "图片尚未加载", tint = Muted)
    }
}

@Composable
private fun StartCard(level: Level, ready: Boolean, busy: Boolean, choose: (Level) -> Unit, start: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Pine).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("拍照探索", fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 38.sp, color = Color.White)
                Text("拍下日常，用英语说出来", color = Mint, fontSize = 14.sp)
            }
            Image(painterResource(R.drawable.ic_launcher), null, Modifier.size(78.dp))
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth().clip(CircleShape).background(Charcoal).padding(4.dp)) {
            Level.entries.forEach { option ->
                val selected = option == level
                Box(Modifier.weight(1f).clip(CircleShape)
                    .background(if (selected) Color.White else Color.Transparent)
                    .clickable { choose(option) }.padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center) {
                    Text(option.title, color = if (selected) Pine else Color.White,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        Text(level.hint, Modifier.padding(vertical = 12.dp), color = Mint, fontSize = 13.sp)
        Button(start, enabled = !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Lime, contentColor = Charcoal)) {
            Text(if (ready) "开始拍照" else if (busy) "准备中…" else "重试初始化",
                fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
        }
    }
}

@Composable
private fun Entry(vm: ExploreViewModel, scene: Summary, open: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(Rounded).background(Color.White).clickable { open(scene.id) }
        .padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        LocalPhoto(vm.photos.crop(scene.id), Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)), 256, "圈选缩略图")
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(scene.english.ifEmpty { "继续识图" }, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 16.sp)
            Spacer(Modifier.height(5.dp))
            val date = SimpleDateFormat("MM.dd HH:mm", Locale.CHINA).format(Date(scene.updatedAt))
            val label = when {
                scene.invalid -> "需补录"
                scene.pending -> scene.step.label + " · 待评分"
                else -> scene.step.label
            }
            Text("$date  ·  ${scene.level.title}  ·  $label", color = Muted, fontSize = 12.sp)
        }
        Icon(Icons.AutoMirrored.Filled.ArrowForward, "打开", Modifier.size(18.dp), tint = Pine)
    }
}

@Composable
fun HomeScreen(vm: ExploreViewModel, settings: () -> Unit, tryInk: () -> Unit, camera: () -> Unit, open: (String) -> Unit) {
    val grant by vm.beta.grants.collectAsStateWithLifecycle()
    val access by vm.beta.access.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val due by vm.due.collectAsStateWithLifecycle(0)
    val fresh by vm.fresh.collectAsStateWithLifecycle(0)
    HomeContent(
        level = vm.level, ready = vm.ready, busy = vm.busy,
        history = history, due = due, fresh = fresh,
        service = when {
            grant == null -> "本机模式"
            access.active -> "内测用量"
            else -> "激活内测"
        }, configure = { vm.showAccess = true }, settings = settings, tryInk = tryInk,
        choose = vm::choose, start = if (vm.ready) camera else vm::prepare
    ) { scene -> Entry(vm, scene, open) }
}

@Composable
private fun HomeContent(
    level: Level, ready: Boolean, busy: Boolean,
    history: List<Summary>, due: Int, fresh: Int,
    service: String, configure: () -> Unit, settings: () -> Unit, tryInk: () -> Unit,
    choose: (Level) -> Unit, start: () -> Unit,
    entry: @Composable (Summary) -> Unit
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.app_name), fontSize = 25.sp, fontWeight = FontWeight.Black, color = Pine)
                Spacer(Modifier.weight(1f))
                TextButton(configure, enabled = !busy) { Text(service) }
                IconButton(settings, enabled = !busy) { Icon(Icons.Filled.Settings, "设置与隐私", tint = Pine) }
            }
        }
        item { StartCard(level, ready, busy, choose, start) }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Heading("继续上次")
                Spacer(Modifier.weight(1f))
                TextButton(tryInk, enabled = !busy) { Text("英文手写练习") }
            }
        }
        item {
            history.firstOrNull { it.step != Step.COMPLETE || it.invalid }?.let { entry(it) }
                ?: Text(if (history.isEmpty()) "拍下第一张照片后，可以从这里接着学。" else "练习已完成，去最近照片回看。", color = Muted)
        }
        item {
            Row(Modifier.fillMaxWidth().clip(Rounded).background(Mint).padding(18.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Heading("今日复习")
                    Text(when {
                        fresh > 0 -> "另有 $fresh 个新义项待学"
                        due > 0 -> "已到复习时间"
                        else -> "今天还没有到期内容"
                    }, color = Muted,
                        fontSize = 14.sp)
                }
                Text("$due", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Pine)
                Text(" 项到期", fontSize = 14.sp, color = Pine)
            }
        }
        item { Heading("最近照片") }
        if (history.isEmpty()) item {
            Text("还没有照片。试着圈出桌上的一件物品。", color = Muted)
        }
        items(history, key = { it.id }) { entry(it) }
        item { FilingLink() }
    }
}

@Preview(name = "首页", locale = "zh-rCN", widthDp = 390, heightDp = 820, showBackground = true)
@Composable
private fun HomeScreenPreview() {
    var level by remember { mutableStateOf(Level.BASIC) }
    EnglishWeiTheme {
        Surface(Modifier.fillMaxSize()) {
            HomeContent(
                level = level, ready = true, busy = false,
                history = emptyList(), due = 0, fresh = 0,
                service = "本机模式", configure = {}, settings = {}, tryInk = {}, choose = { level = it }, start = {}, entry = {}
            )
        }
    }
}
