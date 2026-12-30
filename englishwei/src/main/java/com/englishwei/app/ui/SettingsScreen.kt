package com.englishwei.app.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.englishwei.app.BuildConfig
import com.englishwei.app.R
import com.englishwei.app.domain.message
import com.englishwei.app.domain.spelling

@Composable
fun FilingLink() {
    if (BuildConfig.APP_FILING.isEmpty()) return
    val context = LocalContext.current
    TextButton({
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://beian.miit.gov.cn/")))
        }.onFailure {
            Toast.makeText(context, "请用浏览器打开 beian.miit.gov.cn 查询", Toast.LENGTH_LONG).show()
        }
    }, Modifier.fillMaxWidth()) { Text(BuildConfig.APP_FILING) }
}

private enum class Notice(val title: String, val sections: List<Pair<String, String>>) {
    PRIVACY("内测隐私说明", listOf(
        "本机资料" to "相机用于拍照和录视频，麦克风用于跟读和录视频，使用时才申请权限。确认圈选后清除拍摄原图。圈选图、录音、练习结果、视频和字幕保存在本机应用目录。清除应用数据会一并删除本机记录，无法从服务器恢复。",
        "手写和朗读" to "Google ML Kit 在设备上识别笔迹。首次下载英文模型需单独点击。该组件可能联网检查更新，并向 Google 发送性能和使用指标。示范朗读使用系统提供的离线英语语音。",
        "开启在线服务后" to "本应用的服务器使用邀请码、随机安装标识和验证凭据绑定测试资格，记录任务状态和额度。拍照识图仅在你确认或重试时将圈选图、难度和请求编号发送至服务，由火山方舟豆包生成双语原文。",
        "语音与字幕" to "在线跟读会将录音与目标英文通过本应用的服务器发送给科大讯飞评测。缺少单句译文时发送对应英文翻译。视频需逐条授权，仅提交音轨转写和句子翻译，画面保留在本机。",
        "暂停和撤回" to "在设置中关闭在线服务可暂停待办，重新开启后恢复当前绑定的任务。已发送的内容无法收回。可在视频回看页单独撤回字幕授权，本机立即停止该视频的待办，撤回指令在在线服务可用时同步。",
        "保存与反馈" to "内测服务对临时结果加密，超过 24 小时后定期清理。资格、用量和任务状态另行保存。供应商按各自服务条款处理收到的内容。如需查询、更正或申请删除相关记录，请联系发放邀请码的内测管理员。"
    )),
    TERMS("内测使用协议", listOf(
        "使用范围" to "本应用供受邀用户个人学习和测试。请妥善保管专属邀请码，换机或遗失设备时联系发码管理员。在线功能受每日额度、网络和服务状态影响。",
        "素材与授权" to "请只使用你有权处理的照片、录音和视频，避开证件、住址等敏感信息。录制他人的声音或影像前，请先取得对方同意。",
        "学习反馈" to "识图、翻译、转写和发音评测可能出错，仅供练习参考。请核对识别内容再保存。发现异常时可向发码管理员反馈，避免发送邀请码、密码或私人素材。",
        "停止使用" to "你可以关闭在线服务，继续查阅本机记录。如需退出内测或解除绑定，请联系发码管理员。卸载前请留意本机学习资料无法自动迁移。"
    ))
}

@Composable
private fun Notices() {
    var selected by rememberSaveable { mutableStateOf<Notice?>(null) }
    Notice.entries.forEach { notice ->
        TextButton({ selected = notice }, Modifier.fillMaxWidth()) { Text(notice.title) }
    }
    selected?.let { notice ->
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(notice.title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${stringResource(R.string.app_name)}内测版 · 2026 年 12 月 30 日", color = Muted)
                    notice.sections.forEach { (title, body) ->
                        Text(title, color = Pine, fontWeight = FontWeight.Bold)
                        Text(body)
                    }
                }
            }, confirmButton = { TextButton({ selected = null }) { Text("返回") } })
    }
}

@Composable
fun OnlineIntro(vm: ExploreViewModel, practice: PracticeViewModel) {
    val active by vm.beta.access.collectAsStateWithLifecycle()
    val dismiss = { if (!practice.busy) vm.showAccess = false }
    AlertDialog(onDismissRequest = dismiss, title = { Text("开启在线服务？") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!vm.beta.configured) {
                    Text("这份安装包尚未接入服务。你可以保留圈选图、试写英文和回看已有内容。")
                } else {
                    Text("开通后可用邀请码激活。确认识图会提交圈选图，在线跟读会提交录音和英文。视频字幕需逐条授权。")
                    if (active.active) Text("将恢复这台设备之前的待评、翻译和已授权字幕任务，也会同步撤回指令。", color = Pine)
                    Text("已有照片仍需手动识图。本机模式下的新录音不会补传。你可以随时在设置中关闭在线服务。", color = Muted)
                }
                Notices()
                if (practice.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                practice.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            if (vm.beta.configured) Button({
                practice.edit {
                    if (active.active) vm.showAccess = false
                    practice.sync.setOnline(true)
                }
            }, enabled = !practice.busy) { Text("同意并开启") }
        },
        dismissButton = { TextButton(dismiss, enabled = !practice.busy) { Text("继续本机使用") } })
}

@Composable
fun SettingsScreen(vm: ExploreViewModel, practice: PracticeViewModel, back: () -> Unit, tryInk: () -> Unit) {
    val grant by vm.beta.grants.collectAsStateWithLifecycle()
    val access by vm.beta.access.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Bar("设置与隐私", back)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            StudyPanel {
                Heading(if (grant == null) "本机模式" else "在线服务已开启")
                Text(when {
                    grant == null -> "可存圈选图、看历史、练手写和跟读。新录音只留在本机，之前的在线待办已暂停。"
                    !access.active -> "使用个人邀请码激活，开始识图和在线评测。"
                    else -> "断网时保存进度，联网后自动恢复待评和已授权字幕。照片由你手动提交。"
                }, color = Muted)
                Button({ vm.showAccess = true }, enabled = !practice.busy, modifier = Modifier.fillMaxWidth()) {
                    Text(when {
                        grant == null -> "了解并开启在线服务"
                        access.active -> "内测资格与用量"
                        else -> "激活内测"
                    })
                }
                if (grant != null) {
                    TextButton({ practice.edit { practice.sync.setOnline(false) } }, enabled = !practice.busy) {
                        Text("关闭在线服务，暂停待办")
                    }
                    Text("已发送的内容无法收回。视频授权可在回看页单独撤回。", color = Muted)
                }
                practice.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            StudyPanel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("新卡自动朗读", Modifier.weight(1f))
                    Switch(practice.auto, practice::autoplay)
                }
                OutlinedButton(tryInk, Modifier.fillMaxWidth()) { Text("英文手写练习") }
            }
            StudyPanel {
                Heading("关于${stringResource(R.string.app_name)}")
                Text("版本 " + BuildConfig.VERSION_NAME, color = Muted)
                Notices()
                FilingLink()
            }
        }
    }
}

@Composable
fun HandwritingPractice(back: () -> Unit) {
    val words = listOf("tea", "apple", "coffee", "window", "picture")
    var index by rememberSaveable { mutableIntStateOf(0) }
    var answer by rememberSaveable { mutableStateOf<String?>(null) }
    val word = words[index]
    Column(Modifier.fillMaxSize()) {
        Bar("英文手写练习", back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StudyPanel(true) {
                Text("试写单词  ${index + 1} / ${words.size}", color = Mint)
                Text(word, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                Text("写完后选择你实际写下的单词。试写不计入学习记录。", color = Mint)
            }
            val confirmed = answer
            if (confirmed == null) key(index) { InkPad(true) { answer = it } }
            else {
                val result = requireNotNull(spelling(word, confirmed))
                StudyPanel {
                    Heading(if (result.correct) "拼写正确 · 100 分" else "拼写 ${result.score} 分")
                    Text("你确认的是  $confirmed")
                    result.corrections.forEach { Text(it.message(), color = Pine) }
                }
                OutlinedButton({ answer = null }, Modifier.fillMaxWidth()) { Text("再写一次") }
            }
            TextButton({ answer = null; index = (index + 1) % words.size }, Modifier.fillMaxWidth()) {
                Text(if (index == words.lastIndex) "从头练习" else "换一个单词")
            }
        }
    }
}
