package com.englishwei.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import com.englishwei.app.data.CaptionCue
import com.englishwei.app.domain.CaptionDisplay
import com.englishwei.app.media.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Bound to the navigation entry, so a rotation cannot launch a second export. */
internal class FilmOutput : ViewModel() {
    var stage by mutableStateOf("")
        private set
    var percent by mutableIntStateOf(0)
        private set
    var cancelling by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    private var task: Job? = null
    val busy get() = stage.isNotEmpty()

    fun start(context: Context, plan: FilmExportPlan) {
        if (busy) return
        stage = "正在准备视频"
        percent = 0
        cancelling = false
        task = viewModelScope.launch {
            try {
                val name = exportMovie(context, plan) { label, fraction ->
                    stage = label
                    percent = maxOf(percent, (100 * fraction).toInt().coerceIn(0, 100))
                }
                message = "已保存到相册「拾语味」\n$name"
            } catch (e: CancellationException) {
                message = "已取消导出，原视频保持不变。"
                throw e
            } catch (_: ExportSpaceException) {
                message = "可用空间不足，请清理手机存储后重试。"
            } catch (_: SecurityException) {
                message = "无法写入相册，请检查存储权限。"
            } catch (_: Exception) {
                message = "导出未完成，原视频仍在。请检查存储空间和配乐文件后重试。"
            } finally {
                stage = ""
                cancelling = false
            }
        }
    }

    fun cancel() {
        if (busy && !cancelling && percent < 90) {
            cancelling = true
            task?.cancel()
        }
    }
}

@Composable
internal fun FilmActions(
    player: Player,
    mix: FilmMix,
    display: CaptionDisplay,
    durationMs: Long,
    cues: List<CaptionCue>,
    ready: Boolean,
    back: () -> Unit,
    output: FilmOutput = viewModel()
) {
    val context = LocalContext.current
    val application = context.applicationContext
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<FilmExportPlan?>(null) }
    val allowed = ready && !saving && !mix.busy && !output.busy
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { given ->
        if (given) pending?.let { output.start(application, it) }
        else output.message = "未允许写入相册。仍可在 App 内保存并回看。"
        pending = null
    }
    BackHandler(enabled = saving || output.busy) { }
    Row(Modifier.fillMaxWidth().padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Bar("视频回看", back, enabled = !saving && !output.busy) }
        TextButton(enabled = allowed, onClick = {
            if (saving || mix.busy || output.busy) return@TextButton
            saving = true
            val position = if (player.playbackState == Player.STATE_ENDED) 0L
                else savedPlaybackPosition(player.currentPosition, durationMs)
            val settings = VideoSettings(display.english, display.chinese, mix.gain, position)
            scope.launch {
                try {
                    mix.save(settings)
                    Toast.makeText(application, "已保存本段视频的回看设置和进度", Toast.LENGTH_SHORT).show()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    output.message = "保存失败，请检查本机存储空间。"
                } finally { saving = false }
            }
        }) { Text(if (saving) "保存中…" else "保存") }
        Button(enabled = allowed, onClick = {
            player.pause()
            pending = FilmExportPlan(context.videoFile(mix.id), durationMs, mix.track, mix.gain,
                display.exportLines(cues, durationMs))
        }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("导出到相册") }
    }
    pending?.let { plan ->
        val lines = plan.captions
        val en = lines.count { it.english != null }
        val zh = lines.count { it.chinese != null }
        val summary = when {
            !display.visible -> "字幕已关闭"
            lines.isEmpty() -> "暂无可显示的字幕，这次将不带字幕"
            en > 0 && zh > 0 -> "英文 $en 句，中文 $zh 句"
            en > 0 -> "英文 $en 句"
            else -> "中文 $zh 句"
        }
        val sound = if (plan.mixAudio) "原声和配乐（${(plan.gain * 100).toInt()}%）" else "保留视频原声"
        AlertDialog(onDismissRequest = { pending = null }, title = { Text("导出完整视频？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(sound)
                    Text(summary)
                    if (display.chinese && zh < cues.size) Text("尚未翻译的句子不会显示中文。", color = Muted)
                    Text("将从头导出新的 MP4。当前显示的字幕会写入画面，原片不变。", color = Muted)
                }
            },
            confirmButton = {
                Button({
                    if (Build.VERSION.SDK_INT < 29 && ContextCompat.checkSelfPermission(context,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                        permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    } else {
                        pending = null
                        output.start(application, plan)
                    }
                }) { Text("开始导出") }
            },
            dismissButton = { TextButton({ pending = null }) { Text("取消") } })
    }
    if (output.busy) {
        val view = LocalView.current
        DisposableEffect(view) {
            val previous = view.keepScreenOn
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = previous }
        }
        AlertDialog(onDismissRequest = {}, properties = DialogProperties(
            dismissOnBackPress = false, dismissOnClickOutside = false),
            title = { Text(if (output.cancelling) "正在取消…" else output.stage) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LinearProgressIndicator(progress = { output.percent / 100f }, modifier = Modifier.fillMaxWidth())
                    Text("${output.percent}% · 请保持此页面打开")
                }
            }, confirmButton = {
                TextButton(output::cancel, enabled = !output.cancelling && output.percent < 90) {
                    Text(if (output.percent < 90) "取消导出" else "正在保存…")
                }
            })
    }
    output.message?.let { message ->
        AlertDialog(onDismissRequest = { output.message = null }, text = { Text(message) },
            confirmButton = { TextButton({ output.message = null }) { Text("知道了") } })
    }
}
