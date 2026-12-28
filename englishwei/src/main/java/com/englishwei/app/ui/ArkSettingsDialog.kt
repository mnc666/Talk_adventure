package com.englishwei.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.englishwei.app.data.ARK_MODEL
import com.englishwei.app.data.validArkToken
import com.englishwei.app.data.visionMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun ArkSettingsDialog(vm: ExploreViewModel) {
    val scope = rememberCoroutineScope()
    // Deliberately not saveable. Never load the existing token into the field.
    var input by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(!vm.arkConfigured) }
    var saving by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val close = { if (!saving) { input = ""; vm.showArkSettings = false } }

    fun update(token: String?) {
        if (saving || testing) return
        saving = true
        error = null
        result = null
        scope.launch {
            try {
                vm.saveArkKey(token)
                input = ""
                editing = token == null
                removing = false
                result = if (token == null) "本机密钥已清除。" else "密钥已加密保存，尚未测试调用。"
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "无法更新密钥，请检查手机存储和系统密钥库。" }
            finally { saving = false }
        }
    }

    Dialog(onDismissRequest = close, properties = DialogProperties(
        securePolicy = SecureFlagPolicy.SecureOn, usePlatformDefaultWidth = false
    )) {
        val focus = LocalFocusManager.current
        Surface(shape = Rounded, color = Paper,
            modifier = Modifier.padding(18.dp).widthIn(max = 420.dp).imePadding()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Heading("豆包识图")
                Text(ARK_MODEL, fontWeight = FontWeight.SemiBold, color = Pine)
                if (removing) {
                    Text("清除此手机保存的密钥？历史照片和学习记录会保留。方舟控制台中的密钥仍然有效。")
                    Button({ update(null) }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                        Text("确认清除本机密钥")
                    }
                    TextButton({ removing = false }, enabled = !saving) { Text("取消") }
                } else if (editing) {
                    Text("使用手机网络直连火山方舟。在方舟控制台的「API Key 管理」中复制有此模型权限的密钥。", color = Muted)
                    OutlinedTextField(input, { if (it.length <= 1024) { input = it; error = null; result = null } },
                        label = { Text("方舟 API Key") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false),
                        enabled = !saving, modifier = Modifier.fillMaxWidth())
                    Text("只填密钥本身，不加 Bearer。仅加密保存在这台手机，保存时不发请求。",
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                    Button({
                        val token = input.trim()
                        if (!validArkToken(token)) error = "请检查是否复制了完整的 API Key，去掉网址、空格或前缀。"
                        else { focus.clearFocus(); update(token) }
                    }, enabled = input.isNotBlank() && !saving, modifier = Modifier.fillMaxWidth()) {
                        Text(if (saving) "正在保存…" else "保存到本机")
                    }
                    if (vm.arkConfigured) TextButton({
                        input = ""; editing = false; error = null
                    }, enabled = !saving) { Text("取消更换") }
                } else {
                    Text("已配置本机密钥", fontWeight = FontWeight.SemiBold, color = Pine)
                    Text("可发送一张应用生成的红色圆形图验证识图。测试会调用一次模型，可能产生费用，不会读取照片。", color = Muted)
                    Button({
                        testing = true
                        result = null
                        error = null
                        scope.launch {
                            try {
                                val lesson = vm.testArk()
                                result = "识图成功\n${lesson.english}\n${lesson.chinese}"
                            } catch (e: CancellationException) { throw e }
                            catch (e: Exception) { error = visionMessage(e) }
                            finally { testing = false }
                        }
                    }, enabled = !testing && !saving && vm.requesting == null, modifier = Modifier.fillMaxWidth()) {
                        Text(if (testing) "正在测试…" else "测试识图")
                    }
                    if (testing) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Row {
                        TextButton({ editing = true; result = null; error = null }, enabled = !testing) { Text("更换密钥") }
                        TextButton({ removing = true; result = null; error = null }, enabled = !testing) { Text("清除密钥") }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                result?.let { Text(it, color = Pine) }
                OutlinedButton(close, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                    Text(if (testing) "停止等待" else if (editing) "关闭" else "完成")
                }
            }
        }
    }
}
