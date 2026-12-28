package com.englishwei.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.englishwei.app.R
import com.englishwei.app.image.BrushState
import com.englishwei.app.image.CropOverlayView

@Composable
fun CropScreen(vm: ExploreViewModel, retake: () -> Unit) {
    val editor = vm.editor
    val restoredWithoutPhoto = remember { editor == null }
    if (editor == null) {
        LaunchedEffect(Unit) { if (restoredWithoutPhoto) retake() }
        return
    }
    val preview = editor.preview
    var brush by remember(editor.original, preview) { mutableStateOf(BrushState.READY) }
    val drawing = brush == BrushState.DRAWING
    val canEdit = !vm.busy && !drawing
    val back = {
        if (canEdit) {
            if (preview == null) retake() else vm.revise()
        }
    }
    BackHandler(onBack = back)
    Column(Modifier.fillMaxSize().background(Charcoal)) {
        Bar(if (preview == null) "圈选物体" else "确认发送范围", back, dark = true, enabled = canEdit)
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            if (preview == null) {
                AndroidView(
                    factory = { CropOverlayView(it, editor.original.bitmap, editor.contour, vm::outline) { state ->
                        brush = state
                    } },
                    modifier = Modifier.fillMaxSize(),
                    update = {
                        it.isEnabled = !vm.busy
                        it.setContour(editor.contour)
                    }
                )
            } else {
                Image(preview.bitmap.asImageBitmap(), "即将上传的圈选图", Modifier.fillMaxSize())
            }
            if (vm.busy) CircularProgressIndicator(color = Lime)
        }
        Column(Modifier.fillMaxWidth().heightIn(max = 164.dp).verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp)) {
            if (preview == null) {
                val hint = when {
                    drawing -> "沿物体边缘画，松手自动闭合。"
                    brush == BrushState.TOO_SMALL -> "请画一个更完整的圈。"
                    editor.contour.isNotEmpty() -> "已圈选。可直接重画或预览。"
                    else -> "按住照片落笔，沿物体边缘画圈。"
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.ic_crop_brush), null,
                        Modifier.size(32.dp).rotate(36f))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(hint, color = if (drawing) Lime else Color.White,
                            style = MaterialTheme.typography.bodyMedium)
                        Text("双指可缩放或移动照片。", color = Mint,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(retake, enabled = canEdit) { Text("重拍", color = Lime) }
                    TextButton({ brush = BrushState.READY; vm.outline(emptyList()) },
                        enabled = canEdit && editor.contour.isNotEmpty()) {
                        Text("撤销", color = if (!canEdit || editor.contour.isEmpty()) Color.Gray else Lime)
                    }
                    Spacer(Modifier.weight(1f))
                    Button(vm::preview, enabled = canEdit && editor.contour.isNotEmpty()) { Text("预览圈选图") }
                }
            } else {
                Text(if (vm.arkConfigured)
                    "手机会把上方圈选图和难度提示发给火山方舟的豆包模型。可能按量计费并留存内容，请避开隐私信息。确认后清除原图。"
                else "还未配置豆包。确认后只在本机保存这张圈选图并清除原图，填好密钥后再点识图。",
                    style = MaterialTheme.typography.bodySmall, color = Color.White)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(vm::revise, enabled = !vm.busy) { Text("重新圈选", color = Lime) }
                    Spacer(Modifier.weight(1f))
                    Button(vm::confirm, enabled = !vm.busy) {
                        Text(if (vm.arkConfigured) "确认并识图" else "保存并配置豆包")
                    }
                }
            }
        }
    }
}
