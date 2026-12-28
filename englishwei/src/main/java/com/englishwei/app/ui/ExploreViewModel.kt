package com.englishwei.app.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.englishwei.app.data.ArkKeyStore
import com.englishwei.app.data.visionMessage
import com.englishwei.app.data.DescribeScene
import com.englishwei.app.data.Store
import com.englishwei.app.domain.Level
import com.englishwei.app.image.Photos
import com.englishwei.app.image.Point
import com.englishwei.app.image.decode
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.TimeZone
import javax.inject.Inject

data class Capture(val file: File, val bitmap: Bitmap)
data class Editor(
    val original: Capture, val contour: List<Point> = emptyList(), val preview: Capture? = null
)

@HiltViewModel
class ExploreViewModel @Inject constructor(
    @ApplicationContext context: Context, val store: Store, val photos: Photos,
    private val describeScene: DescribeScene, private val arkKeys: ArkKeyStore
) : ViewModel() {
    private val preferences = context.getSharedPreferences("home", Context.MODE_PRIVATE)
    var level by mutableStateOf(Level.entries.find { it.name == preferences.getString("level", "") } ?: Level.BASIC)
        private set
    var ready by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var editor by mutableStateOf<Editor?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    val navigation = Channel<String>(Channel.BUFFERED)
    private val writes = Mutex()
    private var generation: Job? = null
    var requesting by mutableStateOf<String?>(null)
        private set
    var failure by mutableStateOf<Pair<String, String>?>(null)
        private set
    val history = store.history().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val fresh = store.fresh()
    @OptIn(ExperimentalCoroutinesApi::class)
    val due = flow {
        while (true) {
            val now = System.currentTimeMillis()
            emit((now + TimeZone.getDefault().getOffset(now)) / 86_400_000L)
            delay(30_000)
        }
    }.distinctUntilChanged().flatMapLatest(store::due)

    var arkConfigured by mutableStateOf(false)
        private set
    var showArkSettings by mutableStateOf(false)

    init { prepare() }

    suspend fun saveArkKey(token: String?) {
        withContext(NonCancellable) {
            try {
                withContext(Dispatchers.IO) {
                    if (token == null) arkKeys.clear() else arkKeys.save(token)
                }
            } finally {
                arkConfigured = withContext(Dispatchers.IO) { arkKeys.configured() }
            }
        }
        failure = null
    }

    suspend fun testArk() = withContext(Dispatchers.IO) { describeScene.test() }

    fun prepare() = work {
        arkConfigured = withContext(Dispatchers.IO) { arkKeys.configured() }
        withContext(Dispatchers.IO) { photos.prepare() }
        ready = true
    }

    fun choose(next: Level) {
        level = next
        preferences.edit().putString("level", next.name).apply()
    }

    fun dismiss() { message = null }

    private fun work(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) { throw e }
            catch (e: IllegalArgumentException) { message = "圈选区域太小，请重新画一个完整的圈。" }
            catch (e: Exception) { message = "无法读写本机数据，请检查剩余空间后重试。" }
            finally { busy = false }
        }
    }

    fun captured(file: File) = work {
        val photo = try {
            withContext(Dispatchers.IO) { decode(file) }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        editor = Editor(Capture(file, photo))
        navigation.send("crop")
    }

    fun outline(points: List<Point>) {
        val current = editor ?: return
        if (!busy) editor = current.copy(contour = points)
    }

    fun preview() = work {
        val current = editor ?: return@work
        val image = withContext(Dispatchers.IO) {
            val file = photos.export(current.original.bitmap, current.contour)
            Capture(file, decode(file))
        }
        editor = current.copy(preview = image)
    }

    fun revise() {
        val current = editor ?: return
        current.preview?.file?.delete()
        editor = current.copy(preview = null)
    }

    fun discard() {
        val current = editor ?: return
        editor = null
        viewModelScope.launch(Dispatchers.IO) {
            current.original.file.delete()
            current.preview?.file?.delete()
        }
    }

    fun confirm() = work {
        val preview = editor?.preview ?: return@work
        val id = withContext(Dispatchers.IO) { photos.confirm(preview.file, level) }
        discard()
        navigation.send("scene/$id")
        if (arkConfigured) generate(id) else showArkSettings = true
    }

    fun generate(id: String) {
        if (requesting != null) return
        if (!arkConfigured) {
            showArkSettings = true
            return
        }
        failure = null
        requesting = id
        generation = viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { describeScene(id, photos.crop(id)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = id to visionMessage(e)
            } finally { requesting = null }
        }
    }

    fun cancel(id: String) {
        if (requesting == id) generation?.cancel()
    }

    fun toggle(id: String, key: String) {
        if (busy) return
        viewModelScope.launch {
            try { writes.withLock { store.toggleChoice(id, key) } }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = "选词未保存，请检查本机存储空间。" }
        }
    }

    fun save(id: String) = work {
        writes.withLock { store.save(id) }
        message = "已保存到本机，可在最近照片中回看。"
    }
}
