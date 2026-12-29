package com.englishwei.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.englishwei.app.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun BetaDialog(api: BetaApi, dismiss: () -> Unit, activated: () -> Unit) {
    val access by api.access.collectAsState()
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var change by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var rows by remember { mutableStateOf<List<DailyQuota>>(emptyList()) }
    val entering = !access.active || change

    fun perform(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = serviceMessage(e) }
            finally { busy = false }
        }
    }
    LaunchedEffect(access.binding) { if (access.active) perform { rows = api.quotas() } }
    AlertDialog(onDismissRequest = { if (!busy) dismiss() },
        title = { Text(if (entering) "激活内测" else "内测资格与用量") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (entering) {
                    if (access.revoked) Text("原绑定已失效，本机学习资料仍可查看。", color = Pine)
                    Text("使用管理员发给你的个人邀请码。一个码只能绑定一台设备，换机请先联系管理员。")
                    if (change) Text("切换身份后将打开对应的本机记录，不会转移照片、录音或待办。")
                    if (api.configured) {
                        OutlinedTextField(code, { code = it.trim().take(80) }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(), label = { Text("个人邀请码") }, enabled = !busy,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters,
                                keyboardType = KeyboardType.Password),
                            visualTransformation = PasswordVisualTransformation())
                    } else Text("当前安装包尚未接入内测服务。可先保留圈选草稿、查看已有内容。", color = Muted)
                } else {
                    Text("本机已激活　·　" + access.tester.takeLast(6), color = Pine, fontWeight = FontWeight.Bold)
                    for (row in rows.sortedBy { listOf("VISION", "SPEECH", "CAPTION").indexOf(it.feature) }) {
                        val label = when (row.feature) { "VISION" -> "拍照识图"; "SPEECH" -> "跟读评测"; else -> "视频字幕" }
                        val remaining = (row.limit - row.used - row.reserved).coerceAtLeast(0)
                        Column(Modifier.fillMaxWidth().background(Mint, Rounded).padding(12.dp)) {
                            Text(label + "　剩 " + remaining + " / " + row.limit, fontWeight = FontWeight.Bold, color = Pine)
                            Text("已用 " + row.used + " · 处理中 " + row.reserved, color = Muted)
                            Text(recoveryTime(row.reset) + " 恢复", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text("识图需手动重试，录音和已授权字幕会在额度恢复、联网后自动继续。")
                    TextButton({ change = true; message = null }, enabled = !busy) { Text("使用其他邀请码") }
                }
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            if (entering && api.configured) Button({
                perform { api.activate(code); code = ""; activated() }
            }, enabled = !busy && code.isNotBlank()) { Text("激活此设备") }
            else if (!entering) Button({ perform { rows = api.quotas() } }, enabled = !busy) { Text("刷新用量") }
        },
        dismissButton = {
            TextButton({ if (change) { change = false; code = "" } else dismiss() }, enabled = !busy) {
                Text(if (change) "返回" else if (entering) "先看本地内容" else "完成")
            }
        })
}
