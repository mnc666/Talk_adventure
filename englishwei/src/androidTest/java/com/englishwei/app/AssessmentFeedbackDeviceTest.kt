package com.englishwei.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.englishwei.app.data.decodeAssessment
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AssessmentFeedbackDeviceTest {
    @Test fun explicitEvidenceSurvivesMissingWordScore() {
        val data = JSONObject("""{"status":"READY","score":31,"words":[
            {"index":1,"text":"cup","score":"90","issues":[]},
            {"index":3,"text":"cup","score":null,"issues":["音素 p 漏读",null,"音素 p 漏读"]}
        ]}""")
        val result = decodeAssessment(data, "SENTENCE")
        assertEquals(31, result.score)
        assertTrue(result.detail.contains("第 3 词 cup · 音素 p 漏读"))
        assertFalse(result.detail.contains("第 1 词 cup · 音素 p 漏读"))
    }

    @Test fun invalidNeverCountsAsZero() {
        val result = decodeAssessment(JSONObject("""{"status":"INVALID","score":0,"detail":"录音无声"}"""), "PASSAGE")
        assertNull(result.score)
        assertTrue(result.detail.contains("整段原文"))
    }

    @Test fun onlyAValidTotalCanBeStored() {
        val valid = decodeAssessment(JSONObject("""{"status":"READY","score":6}"""), "WORD")
        assertEquals("暂时没有具体错音信息", valid.detail)
        for (raw in listOf("""{"status":"READY"}""", """{"status":"READY","score":101}""",
            """{"status":"PROCESSING","score":0}""")) {
            assertTrue(runCatching { decodeAssessment(JSONObject(raw), "WORD") }.isFailure)
        }
    }
}
