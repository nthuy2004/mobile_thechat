package com.nth.thechatptit.data.ai

import com.nth.thechatptit.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

class DeepSeekApiException(message: String) : IOException(message)

@Singleton
class DeepSeekAiClient @Inject constructor() {

    private val baseUrl = BuildConfig.DEEPSEEK_API_BASE_URL.trimEnd('/')
    private val apiKey = BuildConfig.DEEPSEEK_API_KEY.trim()
    private val model = BuildConfig.DEEPSEEK_MODEL.trim().ifBlank { "deepseek-chat" }

    val isConfigured: Boolean
        get() = baseUrl.startsWith("http", ignoreCase = true) && apiKey.isNotBlank()

    suspend fun chat(
        systemPrompt: String,
        userPrompt: String,
        temperature: Double = 0.5,
        maxTokens: Int = 700
    ): String = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            throw DeepSeekApiException(
                "Chưa cấu hình DEEPSEEK_API_KEY trong local.properties (hoặc app/build.gradle.kts)."
            )
        }
        val endpoint = if (baseUrl.endsWith("/chat/completions")) {
            baseUrl
        } else {
            "$baseUrl/chat/completions"
        }

        val payload = JSONObject()
            .put("model", model)
            .put("temperature", temperature)
            .put("max_tokens", maxTokens)
            .put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", userPrompt))
            )
            .toString()

        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MILLIS
            readTimeout = READ_TIMEOUT_MILLIS
            doOutput = true
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }

        try {
            connection.outputStream.use { output ->
                output.write(payload.toByteArray(Charsets.UTF_8))
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val errMsg = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Lỗi DeepSeek API (HTTP $status)."
                throw DeepSeekApiException(errMsg)
            }
            val root = JSONObject(body)
            val choices = root.optJSONArray("choices")
            val content = choices?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
            if (content.isNullOrBlank()) {
                throw DeepSeekApiException("DeepSeek API trả về nội dung rỗng.")
            }
            content
        } catch (e: DeepSeekApiException) {
            throw e
        } catch (e: Exception) {
            throw DeepSeekApiException(e.localizedMessage ?: "Không thể kết nối tới DeepSeek API.")
        } finally {
            connection.disconnect()
        }
    }

    fun extractJsonObject(raw: String): JSONObject {
        val cleaned = raw
            .replace(Regex("```json\\s*", RegexOption.IGNORE_CASE), "")
            .replace("```", "")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) {
            throw DeepSeekApiException("AI không trả về đúng định dạng JSON.")
        }
        return JSONObject(cleaned.substring(start, end + 1))
    }

    private companion object {
        const val CONNECT_TIMEOUT_MILLIS = 15_000
        const val READ_TIMEOUT_MILLIS = 45_000
    }
}
