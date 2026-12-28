package com.englishwei.app

import com.englishwei.app.data.*
import com.englishwei.app.domain.*
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class ArkVisionTest {
    private val fixture get() = JsonParser.parseString(requireNotNull(
        javaClass.getResource("/scene.json")).readText()).asJsonObject.apply {
        remove("level")
        getAsJsonArray("words").forEach { it.asJsonObject.remove("occurrence") }
    }

    private fun envelope(body: String, status: String = "completed"): String {
        val answer = com.google.gson.JsonPrimitive(body)
        return """{"status":"$status","output":[{"type":"reasoning"},
            {"type":"message","role":"user","content":[{"type":"output_text","text":"ignore"}]},
            {"type":"message","role":"assistant","content":[{"type":"output_text","text":$answer}]}]}"""
    }

    @Test fun alignsModelWordsWithoutOccurrenceAndSkipsBadOptionalPhrases() {
        val scene = fixture
        scene.getAsJsonArray("phrases").apply {
            add(get(0).deepCopy())
            add(JsonObject())
            add(get(0).deepCopy().asJsonObject.apply { addProperty("text", "tea, a cup") })
        }
        val result = decodeArkResponse(envelope("```json\n$scene\n```"), Level.ADVANCED)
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
            assertThrows(VisionFailure::class.java) { decodeArkResponse(envelope(it.toString()), Level.BASIC) }
        }
    }

    @Test fun refusalUnclearAndPartialGenerationAreDistinct() {
        val unclear = assertThrows(VisionFailure::class.java) {
            decodeArkResponse(envelope("""{"unclear":true}"""), Level.BASIC)
        }
        assertTrue(unclear.explanation.contains("看不清"))
        val partial = assertThrows(VisionFailure::class.java) {
            decodeArkResponse(envelope(fixture.toString(), "incomplete"), Level.BASIC)
        }
        assertTrue(partial.explanation.contains("未完成"))
        for (text in listOf("{}", "not JSON", envelope(""))) {
            assertThrows(VisionFailure::class.java) { decodeArkResponse(text, Level.BASIC) }
        }
    }

    private val jpeg = byteArrayOf(1, 2, 3)
    private val key = "unit-test-only"
    private val recorded = mutableListOf<Request>()

    // Stop inside the application interceptor. No DNS or paid calls in these tests.
    private fun transport(status: Int, content: String) =
        arkApi(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            recorded.add(request)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(status).message("fixture").body(content.toResponseBody()).build()
        })

    @Test fun retrofitPostsOneImageDirectlyToArkWithDedicatedHeader() {
        val api = transport(200, envelope(fixture.toString()))
        val text = runBlocking { api.recognize(key, jpeg, "这是基础难度", Level.BASIC) }
        assertEquals(7, text.choices.size)
        val request = recorded.single()
        assertEquals("https://ark.cn-beijing.volces.com/api/v3/responses", request.url.toString())
        assertEquals("POST", request.method)
        assertEquals("Bearer $key", request.header("Authorization"))
        val data = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
        assertFalse(data.contains(key))
        val payload = JsonParser.parseString(data).asJsonObject
        assertEquals("doubao-seed-evolving", payload["model"].asString)
        assertFalse(payload["store"].asBoolean)
        assertEquals("disabled", payload["thinking"].asJsonObject["type"].asString)
        val parts = payload["input"].asJsonArray.single().asJsonObject["content"].asJsonArray
        assertEquals(2, parts.size())
        assertEquals("data:image/jpeg;base64,AQID", parts[0].asJsonObject["image_url"].asString)
        assertEquals("这是基础难度", parts[1].asJsonObject["text"].asString)
    }

    @Test fun errorsDoNotExposeRawProviderDataOrRetry() {
        val codes = listOf(302, 400, 401, 403, 404, 429, 503, 504)
        for (code in codes) {
            val api = transport(code, "api key $key")
            val failure = assertThrows(VisionFailure::class.java) {
                runBlocking { api.recognize(key, jpeg, "test", Level.BASIC) }
            }
            assertFalse(visionMessage(failure).contains(key))
            if (code == 401) assertTrue(visionMessage(failure).contains("API Key"))
        }
        assertEquals(codes.size, recorded.size)
        assertFalse(visionMessage(IOException(key)).contains(key))
        assertTrue(visionMessage(SocketTimeoutException(key)).contains("超时"))
    }

    @Test fun invalidTokenAndEmptyImageDoNotSend() {
        val api = transport(200, envelope(fixture.toString()))
        for (token in listOf("", "Bearer unit-test-only", "unit\nkey", "https://example.com")) {
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { api.recognize(token, jpeg, "sample", Level.BASIC) }
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { api.recognize(key, byteArrayOf(), "sample", Level.BASIC) }
        }
        assertTrue(recorded.isEmpty())
    }
}
