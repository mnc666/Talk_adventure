package com.englishwei.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.util.concurrent.TimeUnit

@Composable
fun CameraScreen(vm: ExploreViewModel, back: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    fun permitted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(permitted()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = permitted()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        if (!granted && !asked) {
            asked = true
            request.launch(Manifest.permission.CAMERA)
        }
    }
    if (!granted) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
            Heading("需要相机权限")
            Text("拍摄身边的物品，选好范围后再决定是否发送。你仍然可以返回首页查看历史。", Modifier.padding(vertical = 16.dp))
            Button({ request.launch(Manifest.permission.CAMERA) }) { Text("允许使用相机") }
            TextButton({ context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}"))) }) { Text("前往系统设置") }
            TextButton(back) { Text("返回首页") }
        }
        return
    }
    CameraPreview(vm, back)
}

@Composable
private fun CameraPreview(vm: ExploreViewModel, back: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val executor = remember { ContextCompat.getMainExecutor(context) }
    var retry by remember { mutableIntStateOf(0) }
    val view = remember { PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FIT_CENTER
    } }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var taking by remember { mutableStateOf(false) }
    val active = remember { androidx.compose.runtime.mutableStateOf(true) }
    DisposableEffect(owner, retry) {
        var closed = false
        active.value = true
        var provider: ProcessCameraProvider? = null
        val future = ProcessCameraProvider.getInstance(context)
        val preview = Preview.Builder().build().apply { setSurfaceProvider(view.surfaceProvider) }
        val shot = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
        var camera: Camera? = null
        future.addListener({
            if (!closed) {
                try {
                    val source = future.get()
                    provider = source
                    val lens = if (source.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA))
                        CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                    val bound = source.bindToLifecycle(owner, lens, preview, shot)
                    camera = bound
                    bound.cameraInfo.cameraState.observe(owner) { state ->
                        if (!closed) {
                            capture = if (state.type == CameraState.Type.OPEN) shot else null
                            if (state.error != null) error = "相机暂时不可用，请关闭其他相机应用后重试。"
                            if (state.type == CameraState.Type.OPEN) error = null
                        }
                    }
                    view.setOnTouchListener { v, event ->
                        if (event.action == MotionEvent.ACTION_UP) {
                            val p = view.meteringPointFactory.createPoint(event.x, event.y)
                            val action = FocusMeteringAction.Builder(p).setAutoCancelDuration(3, TimeUnit.SECONDS).build()
                            if (bound.cameraInfo.isFocusMeteringSupported(action))
                                bound.cameraControl.startFocusAndMetering(action)
                            v.performClick()
                        }
                        true
                    }
                } catch (_: Exception) { error = "相机启动失败，请检查设备和权限。" }
            }
        }, executor)
        onDispose {
            closed = true
            active.value = false
            capture = null
            view.setOnTouchListener(null)
            camera?.cameraInfo?.cameraState?.removeObservers(owner)
            provider?.unbind(preview, shot)
        }
    }
    BackHandler(enabled = vm.busy || taking) {}
    Column(Modifier.fillMaxSize().background(Charcoal)) {
        Bar("拍照探索 · ${vm.level.title}", back, dark = true, enabled = !vm.busy && !taking)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            AndroidView({ view }, Modifier.fillMaxSize())
            if (error != null) {
                Column(Modifier.background(Charcoal).padding(16.dp)) {
                    Text(error.orEmpty(), color = Color.White)
                    TextButton({ error = null; retry++ }) { Text("重试", color = Lime) }
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (taking || vm.busy) "正在处理照片…" else "轻触画面可对焦", color = Color.White)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.size(74.dp).border(2.dp, Color.White, CircleShape).padding(6.dp)
                .clip(CircleShape).background(if (capture != null) Lime else Color.Gray)
                .semantics { contentDescription = "拍照" }
                .clickable(enabled = !taking && !vm.busy && capture != null) {
                    val shot = capture ?: return@clickable
                    taking = true
                    view.display?.let { shot.targetRotation = it.rotation }
                    val file = vm.photos.capture()
                    shot.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), executor,
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                                taking = false
                                if (active.value && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
                                    vm.captured(file) else file.delete()
                            }
                            override fun onError(exception: ImageCaptureException) {
                                taking = false
                                file.delete()
                                error = "未能拍照，请检查空间或重试。"
                            }
                        })
                })
        }
    }
}
