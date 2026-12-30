package com.englishwei.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.*

class InkSurface(context: Context, private val changed: (Boolean) -> Unit) : View(context) {
    private val dp = resources.displayMetrics.density
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xff124b3e.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 3 * dp
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val guide = Paint().apply { color = 0xffdbe9df.toInt(); strokeWidth = dp }
    private val strokes = mutableListOf<Pair<Path, Ink.Stroke>>()
    private var path: Path? = null
    private var stroke: Ink.Stroke.Builder? = null

    fun undo(clear: Boolean) {
        if (clear) strokes.clear() else if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex)
        changed(strokes.isNotEmpty())
        invalidate()
    }

    fun snapshot(): Ink = Ink.builder().apply { strokes.forEach { addStroke(it.second) } }.build()

    override fun onDraw(canvas: Canvas) {
        for (i in 1..3) canvas.drawLine(0f, height * i / 4f, width.toFloat(), height * i / 4f, guide)
        strokes.forEach { canvas.drawPath(it.first, pen) }
        path?.let { canvas.drawPath(it, pen) }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        fun append(x: Float, y: Float, time: Long) {
            stroke?.addPoint(Ink.Point.create(x, y, time))
            path?.lineTo(x, y)
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                stroke = Ink.Stroke.builder()
                path = Path().apply { moveTo(e.x, e.y) }
                append(e.x, e.y, e.eventTime)
                changed(false)
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.historySize)
                    append(e.getHistoricalX(i), e.getHistoricalY(i), e.getHistoricalEventTime(i))
                append(e.x, e.y, e.eventTime)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                if (e.actionMasked == MotionEvent.ACTION_UP && stroke != null) {
                    append(e.x, e.y, e.eventTime)
                    strokes.add(requireNotNull(path) to requireNotNull(stroke).build())
                    performClick()
                }
                path = null
                stroke = null
                parent?.requestDisallowInterceptTouchEvent(false)
                changed(strokes.isNotEmpty())
            }
        }
        invalidate()
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}

// The recognizer receives strokes only. It has no access to the answer or the sentence.
@Composable
fun InkPad(enabled: Boolean, confirm: (String) -> Unit) {
    val context = LocalContext.current
    var written by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var choices by remember { mutableStateOf(emptyList<String>()) }
    var selected by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    var needsModel by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var recognizer by remember { mutableStateOf<DigitalInkRecognizer?>(null) }
    val view = remember { InkSurface(context) {
        written = it; choices = emptyList(); revision++; reading = false; selected = 0
        if (recognizer != null) error = null
    } }
    DisposableEffect(retry) {
        var active = true
        error = null
        needsModel = false
        runCatching {
            val language = requireNotNull(DigitalInkRecognitionModelIdentifier.fromLanguageTag("en-US"))
            val model = DigitalInkRecognitionModel.builder(language).build()
            val manager = RemoteModelManager.getInstance()
            fun ready() {
                if (active) recognizer = DigitalInkRecognition.getClient(
                    DigitalInkRecognizerOptions.builder(model).build())
            }
            fun failure() {
                if (active) error = "英语手写模型不可用。请联网下载，完成后可以离线识别。"
            }
            manager.isModelDownloaded(model).addOnSuccessListener { exists ->
                if (!active) return@addOnSuccessListener
                if (exists) ready()
                else if (retry == 0) needsModel = true
                else manager.download(model, DownloadConditions.Builder().build())
                    .addOnSuccessListener { ready() }.addOnFailureListener { failure() }
            }.addOnFailureListener { failure() }
        }.onFailure { error = "无法初始化英语手写模型，请检查 Google Play 服务。" }
        onDispose { active = false; revision++; recognizer?.close() }
    }
    AndroidView({ view }, Modifier.fillMaxWidth().height(174.dp).clip(Rounded).background(Color.White))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton({ view.undo(false) }, enabled = written) { Text("撤一笔") }
        TextButton({ view.undo(true) }, enabled = written) { Text("清空") }
        Button({
            val version = revision
            reading = true
            error = null
            recognizer?.recognize(view.snapshot())?.addOnCompleteListener { task ->
                if (version == revision) {
                    reading = false
                    choices = if (task.isSuccessful) task.result.candidates.map { it.text.trim() }
                        .filter { it.matches(Regex("[A-Za-z]+(?:['’-][A-Za-z]+)*")) && it.length <= 64 }
                        .distinct().take(6) else emptyList()
                    if (choices.isEmpty()) error = "未识别出完整单词，请重写。"
                }
            }
        }, enabled = enabled && written && !reading && recognizer != null) {
            Text(if (reading) "识别中…" else "识别笔迹")
        }
    }
    if (recognizer == null) {
        if (needsModel || error != null) {
            Text("英文模型由 Google ML Kit 提供，下载需要联网。完成后可离线识别笔迹。", color = Muted)
            OutlinedButton({ needsModel = false; error = null; retry++ }, enabled = enabled,
                modifier = Modifier.fillMaxWidth()) { Text(if (needsModel) "下载英文手写模型" else "重新检查并下载") }
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(if (retry == 0) "正在检查本机模型…" else "正在准备英文手写模型…", color = Muted)
        }
    } else Text("英文模型已就绪 · 本机识别", color = Muted)
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (choices.isNotEmpty()) {
        Text("选出实际写下的单词，识别有误可重写。", color = Muted)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEachIndexed { i, text ->
                FilterChip(selected == i, { selected = i }, label = { Text(text) })
            }
        }
        Button({ confirm(choices[selected]) }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text("确认「${choices[selected]}」")
        }
    }
}
