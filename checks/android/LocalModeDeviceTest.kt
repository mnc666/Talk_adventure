package com.englishwei.app

import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModelIdentifier
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

// Only compiled into the isolated QA APK. Uses the actual Compose accessibility tree.
@RunWith(AndroidJUnit4::class)
class LocalModeDeviceTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val ctx = runner.targetContext

    private fun find(node: AccessibilityNodeInfo, label: String): AccessibilityNodeInfo? {
        if (node.isVisibleToUser && (node.text?.toString() == label || node.contentDescription?.toString() == label))
            return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            find(child, label)?.let { return it }
        }
        return null
    }

    private fun waitFor(label: String): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + 12_000
        while (SystemClock.elapsedRealtime() < deadline) {
            val root = runner.uiAutomation.rootInActiveWindow
            if (root?.packageName == ctx.packageName) find(root, label)?.let { return it }
            SystemClock.sleep(120)
        }
        throw AssertionError("Missing control: $label")
    }

    private fun tap(label: String) {
        var node = waitFor(label)
        while (!node.isClickable) node = requireNotNull(node.parent)
        assertTrue(label, node.isEnabled && node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        SystemClock.sleep(360)
    }

    @Test fun declineReadNoticesAndPracticeWithoutDownloading() {
        check(ctx.packageName == "com.englishwei.app.betaqa")
        val beta = (ctx.applicationContext as EnglishWei).profiles.session
        assertNull(beta.grants.value)
        val model = DigitalInkRecognitionModel.builder(
            requireNotNull(DigitalInkRecognitionModelIdentifier.fromLanguageTag("en-US"))).build()
        fun exists() = Tasks.await(RemoteModelManager.getInstance().isModelDownloaded(model), 8, TimeUnit.SECONDS)
        val cached = exists()
        val activity = runner.startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            tap("本机模式")
            tap("内测隐私说明")
            waitFor("本机资料")
            tap("返回")
            tap("内测使用协议")
            waitFor("使用范围")
            tap("返回")
            tap("继续本机使用")
            assertNull(beta.grants.value)
            tap("设置与隐私")
            waitFor("了解并开启在线服务")
            tap("英文手写练习")
            waitFor("tea")
            waitFor(if (cached) "英文模型已就绪 · 本机识别" else "下载英文手写模型")
            tap("换一个单词")
            waitFor("apple")
            assertEquals(cached, exists())
            assertNull(beta.grants.value)
        } finally {
            runner.runOnMainSync { activity.finish() }
        }
    }
}
