package com.englishwei.app

import com.englishwei.app.data.*
import com.englishwei.app.domain.*
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class BetaVisionTest {
    private val fixture get() = JsonParser.parseString(requireNotNull(
        javaClass.getResource("/scene.json")).readText()).asJsonObject

    @Test fun alignsModelWordsWithoutOccurrenceAndSkipsBadOptionalPhrases() {
        val scene = fixture.apply { addProperty("level", "ADVANCED") }
        scene.getAsJsonArray("phrases").apply {
            add(get(0).deepCopy())
            add(JsonObject())
            add(get(0).deepCopy().asJsonObject.apply { addProperty("text", "tea, a cup") })
        }
        val result = decodeDescription(scene.toString(), Level.ADVANCED)
        assertEquals(listOf("measure", "vessel"), result.choices.filter { it.surface == "cup" }.map { it.senseKey })
        assertEquals("A cup of", result.choices.single { it.kind == Kind.PHRASE }.surface)
        assertEquals(7, result.choices.size)
    }

    @Test fun invalidRequiredAnnotationsAreNotSilentlyRealigned() {
        val wrongIndex = fixture.apply { getAsJsonArray("words")[5].asJsonObject.addProperty("occurrence", 1) }
        val wrongWord = fixture.apply { getAsJsonArray("words")[2].asJsonObject.addProperty("text", "cup") }
        val wrongGloss = fixture.apply { getAsJsonArray("words")[0].asJsonObject.addProperty("meaningZh", "one") }
        val wrongMeaning = fixture.apply { getAsJsonArray("words")[0].asJsonObject.addProperty("senseKey", "bad!") }
        val missing = fixture.apply { getAsJsonArray("words").remove(0) }
        listOf(wrongIndex, wrongWord, wrongGloss, wrongMeaning, missing).forEach {
            assertThrows(VisionFailure::class.java) { decodeDescription(it.toString(), Level.BASIC) }
        }
    }

    @Test fun missingOrIncorrectLevelIsRejected() {
        for (input in listOf(fixture.toString(), "{}", "null", "not JSON")) {
            assertThrows(VisionFailure::class.java) { decodeDescription(input, Level.ADVANCED) }
        }
    }

    @Test fun requestHasOnlyCropLevelAndStableRequestId() {
        val body = cropRequest("the-draft-id", Level.BASIC, byteArrayOf(1,2,3))
        val text = Buffer().also { body.writeTo(it) }.readUtf8()
        assertEquals(3, body.size)
        for (value in listOf("clientRequestId","the-draft-id","image/jpeg","crop.jpg","BASIC"))
            assertTrue(text.contains(value))
        assertFalse(text.contains("Bearer"))
        assertThrows(IllegalArgumentException::class.java) { cropRequest("id", Level.BASIC, ByteArray(0)) }
    }

    @Test fun serverClockUsesOffsetAndIgnoresDeviceTimeZone() {
        assertEquals(serverTime("2027-01-02T00:00:00+08:00"),serverTime("2027-01-01T16:00:00.112232Z"))
        assertTrue(serverTime("2027-01-01T16:00:00+00:00") > 0)
        assertEquals(0L,serverTime("bad"))
    }

    @Test fun quotaAndRevocationAreNotNetworkOrAudioErrors() {
        val e = ServiceError("DAILY_QUOTA_EXCEEDED",429,100000L)
        assertTrue(serviceMessage(e,"ASR").contains("等待字幕额度恢复"))
        assertTrue(serviceMessage(e,"ASSESS").contains("今日评分额度已用完"))
        assertTrue(serviceMessage(e,"VISION").contains("重新识图"))
        assertTrue(serviceMessage(ServiceError("INVITE_BOUND",409)).contains("其他设备"))
        assertFalse(serviceMessage(ServiceError("SERVICE_UNAVAILABLE",503)).contains("无效"))
    }
}
