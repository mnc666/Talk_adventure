package com.englishwei.app.ui

import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.Recorder
import androidx.camera.video.VideoCapture
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.Observer
import androidx.lifecycle.repeatOnLifecycle
import com.englishwei.app.domain.VideoLens
import kotlinx.coroutines.delay

/** A new view per lens prevents the last lens's STREAMING event from resuming a recording. */
@Composable
internal fun RecordingPreview(
    provider: ProcessCameraProvider,
    capture: VideoCapture<Recorder>,
    lens: VideoLens,
    onReady: () -> Unit,
    onFailure: () -> Unit
) = key(lens, provider, capture) {
    val owner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val view = remember(context) {
        PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
    }
    val ready by rememberUpdatedState(onReady)
    val failed by rememberUpdatedState(onFailure)
    var waiting by remember { mutableStateOf(true) }
    AndroidView({ view }, Modifier.fillMaxSize())
    DisposableEffect(provider, owner, capture, view) {
        val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
        val selector = if (lens == VideoLens.FRONT) CameraSelector.DEFAULT_FRONT_CAMERA
                       else CameraSelector.DEFAULT_BACK_CAMERA
        val observer = Observer<PreviewView.StreamState> { state ->
            if (waiting && state == PreviewView.StreamState.STREAMING) {
                waiting = false
                ready()
            }
        }
        try {
            provider.bindToLifecycle(owner, selector, preview, capture)
            view.previewStreamState.observe(owner, observer)
        } catch (_: Exception) {
            waiting = false
            failed()
        }
        onDispose {
            view.previewStreamState.removeObserver(observer)
            provider.unbind(preview, capture)
        }
    }
    LaunchedEffect(view, owner, waiting) {
        if (waiting) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            delay(8_000)
            if (waiting) {
                waiting = false
                failed()
            }
        }
    }
}
