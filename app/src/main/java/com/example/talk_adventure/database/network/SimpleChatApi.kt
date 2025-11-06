package com.example.talk_adventure.database.network

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

class SimpleChatApi {
    private val client = OkHttpClient()
      val key = ""
    //deepseek-v3-250324
    //doubao-1-5-pro-32k-250115
    // 核心方法（同步请求）
    fun getResponseSync(text: String): String? {
        return try {
            // 1. 构建请求体
            val jsonBody = """
                {
                    "model": "doubao-1-5-pro-32k-250115",
                    "messages": [{"role": "user", "content": "$text"}]
                }
            """.trimIndent()

            // 2. 创建请求
            val request = Request.Builder()
                .url("https://ark.cn-beijing.volces.com/api/v3/chat/completions")
                .addHeader("Authorization",key )
                .post(jsonBody.toRequestBody("application/json".toMediaType()))
                .build()

            // 3. 发送请求并解析
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val json = response.body?.string() ?: return null
                JSONObject(json).getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}