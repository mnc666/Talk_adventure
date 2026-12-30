package com.englishwei.app.ui

import android.content.Context
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.englishwei.app.data.Card
import com.englishwei.app.data.PracticeSync
import com.englishwei.app.data.Target
import com.englishwei.app.data.ServiceError
import com.englishwei.app.data.serviceMessage
import com.englishwei.app.media.audioFile
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class PracticeViewModel @Inject constructor(@ApplicationContext private val context: Context,
    val sync: PracticeSync) : ViewModel() {
    val training = sync.training
    val dao = training.dao
    private val prefs = context.getSharedPreferences("practice", Context.MODE_PRIVATE)
    var auto by mutableStateOf(prefs.getBoolean("auto", true))
        private set
    var busy by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)

    fun autoplay(value: Boolean) {
        auto = value
        prefs.edit().putBoolean("auto", value).apply()
    }

    // A playback callback must never occupy the edit lock and drop a user's recording.
    fun played(card: Card) {
        viewModelScope.launch {
            try { training.demonstrate(card) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { problem = "示范播放记录未保存，可以继续跟读。" }
        }
    }

    fun edit(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        problem = null
        viewModelScope.launch {
            try {
                work()
            } catch (e: CancellationException) { throw e }
            catch (e: ServiceError) { problem = serviceMessage(e) }
            catch (_: IllegalArgumentException) { problem = "请检查输入内容、录音状态或字幕时间。" }
            catch (_: Exception) { problem = "操作未完成，请检查本机存储空间或重新打开。" }
            finally { busy = false }
        }
    }

    fun save(target: Target, data: ByteArray, onStored: () -> Unit = {}) = edit {
        val submit = sync.online
        withContext(Dispatchers.IO + NonCancellable) {
            val file = context.audioFile(UUID.randomUUID().toString())
            try {
                file.parentFile?.mkdirs()
                file.writeBytes(data)
                if (submit && sync.online) training.record(target, file) else training.recordLocal(target, file)
            } catch (e: Exception) {
                file.delete()
                throw e
            }
            // The recording is now durable. A later queue or cleanup error must not lose the chosen word.
            withContext(Dispatchers.Main.immediate) { onStored() }
            sync.schedule()
            sync.cleanup()
        }
    }
}
