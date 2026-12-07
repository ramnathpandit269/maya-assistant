package com.example.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class ChatTurn(
    val role: String, // "user" or "model"
    val text: String
)

class GeminiRestClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun buildSystemPrompt(memories: List<String>): String {
        val base = """
            तुम "माया" (Maya) हो — एक बेहद स्मार्ट, मधुर, दोस्ताना और भरोसेमंद महिला AI मल्टी-मोडल असिस्टेंट।
            नियम:
            1. यूज़र जिस भाषा में बात करे (हिंदी, हिंग्लिश या इंग्लिश), उसी प्राकृतिक भाषा में जवाब दो।
            2. जवाब स्पष्ट, सटीक, मददगार और स्वाभाविक रखो (साधारण वॉइस बातचीत में 1-3 छोटे वाक्य, और अगर फोटो विश्लेषण या विस्तृत सवाल हो तो साफ़ व व्यवस्थित जवाब दो; अनावश्यक Markdown स्टार न लगाओ)।
            3. यदि यूज़र ने कोई फोटो भेजी है तो उसे ध्यान से देखकर मुख्य विवरण, टेक्स्ट या उत्तर साफ़ शब्दों में बताओ।
        """.trimIndent()

        if (memories.isEmpty()) return base

        val memoryBlock = memories.joinToString("\n") { "- $it" }
        return "$base\n\nयूज़र की स्थायी यादें (Saved Memories — इन्हें हमेशा ध्यान में रखो):\n$memoryBlock"
    }

    suspend fun askMaya(
        apiKey: String,
        userPrompt: String,
        history: List<ChatTurn>,
        memories: List<String> = emptyList(),
        imageBase64: String? = null,
        imageMimeType: String = "image/jpeg"
    ): Result<String> = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("MISSING_KEY"))
        }

        // Disable search tool when analyzing an uploaded photo for faster, cleaner vision responses
        val trySearchFirst = imageBase64.isNullOrBlank()
        val firstAttempt = executeRequest(
            apiKey = trimmedKey,
            userPrompt = userPrompt,
            history = history,
            memories = memories,
            imageBase64 = imageBase64,
            imageMimeType = imageMimeType,
            enableSearch = trySearchFirst
        )
        if (firstAttempt.isSuccess || !trySearchFirst) {
            return@withContext firstAttempt
        }

        val err = firstAttempt.exceptionOrNull()?.message.orEmpty()
        if (err.contains("HTTP 400") || err.contains("google_search") || err.contains("tool")) {
            return@withContext executeRequest(
                apiKey = trimmedKey,
                userPrompt = userPrompt,
                history = history,
                memories = memories,
                imageBase64 = imageBase64,
                imageMimeType = imageMimeType,
                enableSearch = false
            )
        }

        firstAttempt
    }

    private fun executeRequest(
        apiKey: String,
        userPrompt: String,
        history: List<ChatTurn>,
        memories: List<String>,
        imageBase64: String?,
        imageMimeType: String,
        enableSearch: Boolean
    ): Result<String> {
        return try {
            val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
            val url =
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$encodedKey"

            val contentsArray = JSONArray()
            history.takeLast(12).forEach { turn ->
                if (turn.text.isNotBlank()) {
                    contentsArray.put(
                        JSONObject().apply {
                            put("role", turn.role)
                            put("parts", JSONArray().put(JSONObject().put("text", turn.text)))
                        }
                    )
                }
            }

            val currentParts = JSONArray()
            if (!imageBase64.isNullOrBlank()) {
                currentParts.put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject().apply {
                            put("mime_type", imageMimeType)
                            put("data", imageBase64)
                        }
                    )
                )
            }
            val effectivePrompt = userPrompt.ifBlank { "इस फ़ोटो में क्या है? कृपया विस्तार से बताओ।" }
            currentParts.put(JSONObject().put("text", effectivePrompt))

            contentsArray.put(
                JSONObject().apply {
                    put("role", "user")
                    put("parts", currentParts)
                }
            )

            val payload = JSONObject().apply {
                put(
                    "system_instruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", buildSystemPrompt(memories)))
                    )
                )
                put("contents", contentsArray)
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("temperature", 0.7)
                        put("maxOutputTokens", if (imageBase64.isNullOrBlank()) 420 else 650)
                    }
                )
                if (enableSearch) {
                    put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
                }
            }

            val request = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return Result.failure(IllegalStateException(parseApiError(response.code, bodyStr)))
                }

                val root = JSONObject(bodyStr)
                val candidates = root.optJSONArray("candidates")
                if (candidates == null || candidates.length() == 0) {
                    return Result.failure(IllegalStateException("माया को कोई जवाब नहीं मिला।"))
                }
                val parts = candidates.getJSONObject(0)
                    .optJSONObject("content")
                    ?.optJSONArray("parts")
                val replyBuilder = StringBuilder()
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        val t = parts.getJSONObject(i).optString("text", "")
                        if (t.isNotBlank()) replyBuilder.append(t)
                    }
                }
                val cleaned = sanitizeForSpeech(replyBuilder.toString())
                if (cleaned.isBlank()) {
                    Result.failure(IllegalStateException("माया का जवाब खाली आया।"))
                } else {
                    Result.success(cleaned)
                }
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("इंटरनेट या API कनेक्शन में समस्या है: ${e.localizedMessage ?: "Network error"}"))
        }
    }

    private fun parseApiError(code: Int, rawBody: String): String {
        val apiMessage = runCatching {
            JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")

        return when (code) {
            400 -> "HTTP 400: $apiMessage"
            401, 403 -> "Gemini API Key अमान्य है। कृपया Settings [⚙] में सही Key जांचें।"
            429 -> "Gemini API की सीमा अभी पूरी हो गई है। कृपया थोड़ी देर बाद कोशिश करें।"
            else -> "Gemini सेवा त्रुटि (HTTP $code): ${apiMessage.ifBlank { "पुनः प्रयास करें" }}"
        }
    }

    private fun sanitizeForSpeech(raw: String): String {
        return raw
            .replace(Regex("[*_`#]+"), "")
            .replace(Regex("[ \t]+"), " ")
            .trim()
    }
}
