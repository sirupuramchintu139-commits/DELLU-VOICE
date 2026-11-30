package com.delluvoice.ime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class AiWritingClient(
    private val serverBaseUrl: String = BuildConfig.DELLU_API_BASE_URL
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun transformText(
        text: String,
        action: String,
        targetLang: String = "en"
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("text", text)
                put("action", action)
                put("targetLang", targetLang)
            }.toString()

            val request = Request.Builder()
                .url("$serverBaseUrl/api/assist")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val bodyString = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errMsg = JSONObject(bodyString).optString("error", "AI request failed")
                    throw IllegalStateException(errMsg)
                }
                JSONObject(bodyString).getString("resultText")
            }
        }
    }

    fun localOfflineCleanup(input: String): String {
        val trimmed = input.trim().replace(Regex("\\s+"), " ")
        if (trimmed.isEmpty()) return ""
        val capitalized = trimmed.replaceFirstChar { it.uppercaseChar() }
        return if (capitalized.last() in listOf('.', '!', '?')) capitalized else "$capitalized."
    }
}
