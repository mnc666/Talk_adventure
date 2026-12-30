package com.englishwei.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.englishwei.app.data.Step
import com.englishwei.app.domain.LensBinding
import com.englishwei.app.domain.VideoLens
import com.englishwei.app.domain.VideoPrompt
import com.englishwei.app.media.videoFile
import kotlinx.coroutines.delay
import java.util.UUID
import java.util.concurrent.TimeUnit

@Composable
fun VideoCaptureScreen(vm: PracticeViewModel, id: String, back: () -> Unit, saved: (String) -> Unit) {
    val context = LocalContext.current
    val permissions = remember { arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO) }
    fun hasAccess() = permissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    var granted by remember { mutableStateOf(hasAccess()) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasAccess()
    }
    val scene by remember(id) { vm.training.db.store().observe(id) }.collectAsStateWithLifecycle(null)
    val record = scene
    if (!granted || record == null || record.step != Step.COMPLETE) {
        Column(Modifier.padding(20.dp)) {
            Bar("视频练习", back)
            Text("录制视频需要相机和麦克风权限，视频只存放在这台设备上。")
            Button({ request.launch(permissions) }) { Text("允许相机和麦克风") }
        }
        return
    }
    Teleprompter(vm, id, record.english, record.chinese, back, saved)
}

@SuppressLint("MissingPermission")
@androidx.annotation.OptIn(ExperimentalPersistentRecording::class)
@Composable
private fun Teleprompter(vm: PracticeViewModel, scene: String, english: String, chinese: String,
                         back: () -> Unit, saved: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val main = remember(context) { ContextCompat.getMainExecutor(context) }
    val view = LocalView.current
    val current by rememberUpdatedState(saved)
    var provider by remember(owner) { mutableStateOf<ProcessCameraProvider?>(null) }
    var preferred by rememberSaveable(scene) { mutableStateOf(VideoLens.FRONT) }
    var binding by remember(owner) { mutableStateOf<LensBinding?>(null) }
    // Both lenses share this exact capture/recorder and, while recording, one output file.
    val camera = remember(owner) {
        VideoCapture.withOutput(Recorder.Builder().setQualitySelector(
            QualitySelector.from(Quality.HD, FallbackStrategy.lowerQualityOrHigherThan(Quality.HD))).build())
    }
    var active by remember { mutableStateOf<Recording?>(null) }
    var started by remember { mutableStateOf(false) }
    var awaitingResume by remember { mutableStateOf(false) }
    var finishing by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var disposed by remember(owner) { mutableStateOf(false) }
    var seconds by remember { mutableLongStateOf(0L) }
    var tip by remember { mutableStateOf<String?>(null) }
    var size by rememberSaveable { mutableFloatStateOf(26f) }
    var speed by rememberSaveable { mutableFloatStateOf(12f) }
    var showEn by rememberSaveable(scene) { mutableStateOf(true) }
    var showZh by rememberSaveable(scene) { mutableStateOf(false) }
    val prompt = remember(english, chinese, showEn, showZh) {
        VideoPrompt(english, chinese, showEn, showZh)
    }
    val scroll = rememberScrollState()
    val density = LocalDensity.current.density
    val running = active != null
    // STREAMING confirms the preview, but the recorder's encoder may still be starting.
    val switching = binding?.ready == false || awaitingResume
    fun stop(cancel: Boolean) {
        if (finishing || active == null) return
        discard = cancel
        finishing = true
        active?.stop()
    }
    fun switchLens() {
        if (finishing || awaitingResume || vm.busy || (active != null && !started)) return
        val next = binding?.switchLens() ?: return
        try {
            active?.let {
                it.pause()
                awaitingResume = true
            }
        } catch (_: IllegalStateException) {
            tip = "当前无法切换镜头"
            return
        }
        tip = null
        binding = next
    }
    fun previewFailed() {
        val retry = binding?.recover()
        binding = retry
        if (retry == null) {
            tip = "相机暂不可用，请返回并重试。"
            stop(false)
        }
    }
    fun previewReady() {
        val opened = binding ?: return
        preferred = opened.lens
        binding = opened.streaming()
        if (opened.fallback) tip = "目标镜头不可用，已切回可用镜头。"
        if (!finishing && awaitingResume) try {
            active?.resume()
        } catch (_: IllegalStateException) {
            stop(false)
        }
    }
    BackHandler(running) { if (!switching) stop(true) }
    LaunchedEffect(awaitingResume, binding?.ready) {
        if (awaitingResume && binding?.ready == true) {
            delay(8_000)
            if (awaitingResume && !finishing) {
                tip = "录制未能恢复，正在保存已录内容。"
                stop(false)
            }
        }
    }
    DisposableEffect(owner) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (!disposed) try {
                val source = future.get()
                provider = source
                binding = LensBinding.initial(source.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA),
                    source.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA), preferred)
                if (binding == null) tip = "未找到可用的摄像头。"
            } catch (_: Exception) { tip = "相机暂不可用，请返回并重试。" }
        }, main)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) stop(true)
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            disposed = true
            stop(true)
            owner.lifecycle.removeObserver(observer)
        }
    }
    LaunchedEffect(running) { if (running) scroll.scrollTo(0) }
    val scrolling = prompt.autoScroll(running && !finishing, switching, speed)
    LaunchedEffect(scrolling, speed, density) {
        if (scrolling) while (true) {
            delay(40)
            if (!scroll.isScrollInProgress) scroll.dispatchRawDelta(speed * density * .04f)
        }
    }
    Column(Modifier.fillMaxSize().background(Charcoal)) {
        val lens = binding
        val source = provider
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                Bar("视频练习", back, dark = true, enabled = !running && !vm.busy)
            }
            if (lens?.dual == true) {
                TextButton(::switchLens, enabled = !switching && !finishing && !vm.busy && (!running || started),
                    modifier = Modifier.padding(end = 8.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = Lime, disabledContentColor = Mint.copy(alpha = .55f))) {
                    Icon(Icons.Default.Refresh, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (lens.lens == VideoLens.FRONT) "切到后摄" else "切到前摄")
                }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (source != null && lens != null) {
                RecordingPreview(source, camera, lens.lens, ::previewReady, ::previewFailed)
            }
            if (prompt.visible) {
                Column(Modifier.fillMaxWidth().fillMaxHeight(.55f).padding(14.dp).clip(Rounded)
                    .background(Color.Black.copy(alpha = .52f)).verticalScroll(scroll).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    prompt.english?.let {
                        Text(it, fontSize = size.sp, lineHeight = (size * 1.3f).sp, color = Color.White)
                    }
                    prompt.chinese?.let {
                        val zhSize = if (prompt.english != null) size * .7f else size
                        Text(it, fontSize = zhSize.sp, lineHeight = (zhSize * 1.4f).sp, color = Lime)
                    }
                }
            }
            Text(when {
                switching && running -> "切换镜头中 · 录制已暂停"
                switching -> "正在打开镜头…"
                running -> "●  " + DateUtils.formatElapsedTime(seconds)
                !prompt.visible -> "提词已隐藏"
                else -> "提词只在预览中显示"
            },
                Modifier.align(Alignment.BottomCenter).padding(10.dp).background(Charcoal, Rounded).padding(8.dp),
                color = if (running) Color(0xffffb1ac) else Color.White)
        }
        Column(Modifier.fillMaxWidth().heightIn(max = 156.dp).verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                PromptSwitch("英文提词", showEn, Modifier.weight(1f)) { showEn = it }
                PromptSwitch("中文提词", showZh, Modifier.weight(1f)) { showZh = it }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("字号", color = Mint)
                Slider(size, { size = it }, Modifier.weight(1f).padding(horizontal = 12.dp),
                    enabled = prompt.visible, valueRange = 18f..42f)
                Text("${size.toInt()}", color = Mint)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("滚动", color = Mint)
                Slider(speed, { speed = it }, Modifier.weight(1f).padding(horizontal = 12.dp),
                    enabled = prompt.visible, valueRange = 0f..45f)
                Text(if (speed < 1f) "手动" else "${speed.toInt()} / 秒", color = Mint)
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)) {
            (tip ?: vm.problem)?.let { Text(it, color = Lime) }
            if (!running) {
                Button({
                    if (binding?.ready != true || active != null || vm.busy) return@Button
                    if (context.filesDir.usableSpace < 32L * 1024 * 1024) {
                        tip = "可用空间不足，请先释放存储空间。"
                        return@Button
                    }
                    val id = UUID.randomUUID().toString()
                    val file = context.videoFile(id)
                    file.parentFile?.mkdirs()
                    tip = null
                    seconds = 0
                    started = false
                    discard = false
                    val options = FileOutputOptions.Builder(file).setDurationLimitMillis(120000).build()
                    try {
                        view.display?.let { camera.targetRotation = it.rotation }
                        val recording = camera.output.prepareRecording(context, options).withAudioEnabled()
                        if (binding?.dual == true) recording.asPersistentRecording()
                        active = recording.start(main) { event ->
                            val ms = TimeUnit.NANOSECONDS.toMillis(event.recordingStats.recordedDurationNanos)
                            seconds = ms / 1000
                            if (event is VideoRecordEvent.Start) started = true
                            if (event is VideoRecordEvent.Resume) awaitingResume = false
                            if (event is VideoRecordEvent.Finalize) {
                                active = null
                                started = false
                                awaitingResume = false
                                finishing = false
                                if (discard || disposed || ms <= 0 ||
                                    (event.hasError() && event.error != VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED)) {
                                    file.delete()
                                    tip = if (discard) "本次录制已取消" else "录制失败，请检查权限与剩余空间。"
                                } else vm.edit {
                                    try { vm.sync.videos.save(scene, file, ms) }
                                    catch (e: Exception) { file.delete(); throw e }
                                    if (!disposed) current(id)
                                }
                            }
                        }
                    } catch (_: Exception) { file.delete(); tip = "无法开始录制，请检查相机和麦克风权限。" }
                }, enabled = lens?.ready == true && !vm.busy, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Lime, contentColor = Pine)) {
                    Text("开始录制 · 最长 2 分钟")
                }
            } else Row {
                TextButton({ stop(true) }, enabled = !finishing && !switching) { Text("取消", color = Color.White) }
                Button({ stop(false) }, enabled = !finishing && !switching, modifier = Modifier.weight(1f)) {
                    Text(if (finishing) "正在保存…" else "结束并回看")
                }
            }
        }
    }
}

@Composable
private fun PromptSwitch(label: String, checked: Boolean, modifier: Modifier, change: (Boolean) -> Unit) {
    Row(modifier.heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.weight(1f), color = Mint, fontSize = 15.sp)
        Switch(checked, onCheckedChange = null, colors = SwitchDefaults.colors(
            checkedThumbColor = Pine, checkedTrackColor = Lime,
            uncheckedThumbColor = Mint, uncheckedBorderColor = Mint, uncheckedTrackColor = Charcoal))
    }
}
