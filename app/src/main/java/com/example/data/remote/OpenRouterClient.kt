package com.example.data.remote

import com.example.data.model.ApiTestState
import com.example.data.model.OpenRouterModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed interface StreamEvent {
    data class Token(val text: String) : StreamEvent
    data class Completed(val fullText: String) : StreamEvent
    data class Failed(val message: String, val httpCode: Int? = null) : StreamEvent
}

data class OutboundMessage(
    val role: String,
    val text: String,
    val imageDataUrl: String? = null
)

class OpenRouterClient {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun streamChatCompletion(
        apiKey: String,
        modelId: String,
        messages: List<OutboundMessage>,
        temperature: Float,
        maxTokens: Int
    ): Flow<StreamEvent> = callbackFlow {
        val bodyJson = buildChatPayload(
            modelId = modelId,
            messages = messages,
            temperature = temperature,
            maxTokens = maxTokens,
            stream = true
        )

        val request = buildAuthorizedRequest(
            url = CHAT_COMPLETIONS_URL,
            apiKey = apiKey,
            method = "POST",
            jsonBody = bodyJson.toString()
        )

        val call = client.newCall(request)

        try {
            withContext(Dispatchers.IO) {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val errText = parseErrorMessage(response.body?.string(), response.code)
                        trySend(StreamEvent.Failed(errText, response.code))
                        close()
                        return@use
                    }

                    val body = response.body
                    if (body == null) {
                        trySend(StreamEvent.Failed("Empty response from OpenRouter."))
                        close()
                        return@use
                    }

                    val source = body.source()
                    val contentType = response.header("Content-Type").orEmpty()

                    // Handle non-SSE JSON response if provider ignored stream flag
                    if (contentType.contains("application/json", ignoreCase = true) &&
                        !contentType.contains("event-stream", ignoreCase = true)
                    ) {
                        val raw = body.string()
                        val full = extractNonStreamingContent(raw)
                        if (full != null) {
                            trySend(StreamEvent.Completed(full))
                        } else {
                            trySend(StreamEvent.Failed(parseErrorMessage(raw, response.code)))
                        }
                        close()
                        return@use
                    }

                    val accumulated = StringBuilder()
                    var streamError: String? = null

                    while (!source.exhausted()) {
                        val line = source.readUtf8Line() ?: break
                        val trimmed = line.trim()
                        if (trimmed.isEmpty() || trimmed.startsWith(":")) continue
                        if (!trimmed.startsWith("data:")) continue

                        val data = trimmed.removePrefix("data:").trim()
                        if (data == "[DONE]") break

                        val parsed = parseSseChunk(data)
                        if (parsed.error != null) {
                            streamError = parsed.error
                            break
                        }
                        if (!parsed.delta.isNullOrEmpty()) {
                            accumulated.append(parsed.delta)
                            trySend(StreamEvent.Token(parsed.delta))
                        }
                    }

                    if (streamError != null && accumulated.isEmpty()) {
                        trySend(StreamEvent.Failed(streamError))
                    } else if (accumulated.isNotEmpty()) {
                        trySend(StreamEvent.Completed(accumulated.toString()))
                    } else {
                        trySend(StreamEvent.Failed("No content returned by model."))
                    }
                    close()
                }
            }
        } catch (e: IOException) {
            if (!call.isCanceled()) {
                trySend(StreamEvent.Failed(e.localizedMessage ?: "Network error."))
            }
            close()
        } catch (e: Exception) {
            trySend(StreamEvent.Failed(e.localizedMessage ?: "Unexpected error."))
            close()
        }

        awaitClose {
            if (!call.isCanceled()) {
                call.cancel()
            }
        }
    }

    suspend fun chatCompletion(
        apiKey: String,
        modelId: String,
        messages: List<OutboundMessage>,
        temperature: Float,
        maxTokens: Int
    ): Result<String> = withContext(Dispatchers.IO) {
        val bodyJson = buildChatPayload(
            modelId = modelId,
            messages = messages,
            temperature = temperature,
            maxTokens = maxTokens,
            stream = false
        )
        val request = buildAuthorizedRequest(
            url = CHAT_COMPLETIONS_URL,
            apiKey = apiKey,
            method = "POST",
            jsonBody = bodyJson.toString()
        )
        runCatching {
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string()
                if (!response.isSuccessful) {
                    throw OpenRouterHttpException(
                        code = response.code,
                        message = parseErrorMessage(raw, response.code)
                    )
                }
                extractNonStreamingContent(raw)
                    ?: throw IOException("No content returned by model.")
            }
        }
    }

    suspend fun verifyApiKey(apiKey: String): ApiTestState = withContext(Dispatchers.IO) {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) {
            return@withContext ApiTestState.Error("API key is empty.")
        }
        val request = buildAuthorizedRequest(
            url = KEY_INFO_URL,
            apiKey = trimmed,
            method = "GET",
            jsonBody = null
        )
        try {
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string()
                if (!response.isSuccessful) {
                    return@withContext ApiTestState.Error(
                        message = parseErrorMessage(raw, response.code),
                        httpCode = response.code
                    )
                }
                val root = JSONObject(raw.orEmpty())
                val data = root.optJSONObject("data") ?: root
                val label = data.optString("label").takeIf { it.isNotBlank() && it != "null" } ?: "OpenRouter"
                val usage = if (data.has("usage") && !data.isNull("usage")) data.optDouble("usage") else null
                val limit = if (data.has("limit") && !data.isNull("limit")) data.optDouble("limit") else null
                val isFree = if (data.has("is_free_tier") && !data.isNull("is_free_tier")) {
                    data.optBoolean("is_free_tier")
                } else null
                ApiTestState.Success(
                    label = label,
                    usageUsd = usage,
                    limitUsd = limit,
                    isFreeTier = isFree
                )
            }
        } catch (e: Exception) {
            ApiTestState.Error(e.localizedMessage ?: "Connection failed.")
        }
    }

    suspend fun fetchModels(apiKey: String?): Result<List<OpenRouterModel>> = withContext(Dispatchers.IO) {
        val requestBuilder = Request.Builder()
            .url(MODELS_URL)
            .header("Accept", "application/json")
            .header("HTTP-Referer", APP_REFERER)
            .header("X-Title", APP_TITLE)
            .get()

        if (!apiKey.isNullOrBlank()) {
            requestBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
        }

        runCatching {
            client.newCall(requestBuilder.build()).execute().use { response ->
                val raw = response.body?.string()
                if (!response.isSuccessful) {
                    throw OpenRouterHttpException(
                        code = response.code,
                        message = parseErrorMessage(raw, response.code)
                    )
                }
                val root = JSONObject(raw.orEmpty())
                val array = root.optJSONArray("data") ?: JSONArray()
                val models = mutableListOf<OpenRouterModel>()
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = obj.optString("name").takeIf { it.isNotBlank() } ?: id
                    val provider = id.substringBefore("/", "OpenRouter")
                        .replaceFirstChar { it.uppercase() }
                    val contextLength = obj.optInt("context_length", 0)
                    val arch = obj.optJSONObject("architecture")
                    val modality = arch?.optString("modality").orEmpty().lowercase()
                    val inputModalities = arch?.optJSONArray("input_modalities")
                    var supportsVision = modality.contains("image") || modality.contains("multimodal")
                    if (!supportsVision && inputModalities != null) {
                        for (m in 0 until inputModalities.length()) {
                            if (inputModalities.optString(m).equals("image", ignoreCase = true)) {
                                supportsVision = true
                                break
                            }
                        }
                    }

                    val pricing = obj.optJSONObject("pricing")
                    val promptPrice = pricing?.optString("prompt")?.toDoubleOrNull()
                    val completionPrice = pricing?.optString("completion")?.toDoubleOrNull()
                    val isFree = id.endsWith(":free") ||
                        (promptPrice == 0.0 && completionPrice == 0.0)
                    val isReasoning = id.contains("r1", ignoreCase = true) ||
                        id.contains("o1", ignoreCase = true) ||
                        id.contains("o3", ignoreCase = true) ||
                        id.contains("thinking", ignoreCase = true) ||
                        id.contains("reasoning", ignoreCase = true)

                    val summaryParts = mutableListOf<String>()
                    if (isFree) summaryParts.add("Free")
                    else if (promptPrice != null && promptPrice > 0.0) {
                        val perM = promptPrice * 1_000_000.0
                        summaryParts.add(String.format("$%.2f/1M", perM))
                    }
                    if (supportsVision) summaryParts.add("Vision")
                    if (contextLength >= 1000) summaryParts.add("${contextLength / 1000}k ctx")

                    models.add(
                        OpenRouterModel(
                            id = id,
                            name = name,
                            provider = provider,
                            supportsVision = supportsVision,
                            isFree = isFree,
                            isReasoning = isReasoning,
                            contextLength = contextLength,
                            pricingSummary = summaryParts.joinToString(" • ")
                        )
                    )
                }
                models.sortedWith(
                    compareByDescending<OpenRouterModel> { it.isFree && it.supportsVision }
                        .thenByDescending { it.isFree }
                        .thenBy { it.name.lowercase() }
                )
            }
        }
    }

    private fun buildAuthorizedRequest(
        url: String,
        apiKey: String,
        method: String,
        jsonBody: String?
    ): Request {
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .header("Accept", if (method == "POST") "text/event-stream, application/json" else "application/json")
            .header("HTTP-Referer", APP_REFERER)
            .header("X-Title", APP_TITLE)

        if (method == "POST" && jsonBody != null) {
            builder.post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
        } else {
            builder.get()
        }
        return builder.build()
    }

    private fun buildChatPayload(
        modelId: String,
        messages: List<OutboundMessage>,
        temperature: Float,
        maxTokens: Int,
        stream: Boolean
    ): JSONObject {
        val messagesArray = JSONArray()
        for (msg in messages) {
            val obj = JSONObject()
            obj.put("role", msg.role)
            if (!msg.imageDataUrl.isNullOrBlank()) {
                val contentArray = JSONArray()
                contentArray.put(
                    JSONObject().apply {
                        put("type", "text")
                        put("text", msg.text.ifBlank { "Analyze this image carefully." })
                    }
                )
                contentArray.put(
                    JSONObject().apply {
                        put("type", "image_url")
                        put(
                            "image_url",
                            JSONObject().apply {
                                put("url", msg.imageDataUrl)
                            }
                        )
                    }
                )
                obj.put("content", contentArray)
            } else {
                obj.put("content", msg.text)
            }
            messagesArray.put(obj)
        }

        return JSONObject().apply {
            put("model", modelId.trim())
            put("messages", messagesArray)
            put("temperature", temperature.toDouble())
            put("max_tokens", maxTokens)
            put("stream", stream)
        }
    }

    private data class ChunkParseResult(val delta: String? = null, val error: String? = null)

    private fun parseSseChunk(dataJson: String): ChunkParseResult {
        return try {
            val obj = JSONObject(dataJson)
            val errObj = obj.optJSONObject("error")
            if (errObj != null) {
                val msg = errObj.optString("message").takeIf { it.isNotBlank() } ?: "OpenRouter stream error"
                return ChunkParseResult(error = msg)
            }
            val choices = obj.optJSONArray("choices") ?: return ChunkParseResult()
            if (choices.length() == 0) return ChunkParseResult()
            val choice = choices.optJSONObject(0) ?: return ChunkParseResult()
            val deltaObj = choice.optJSONObject("delta") ?: choice.optJSONObject("message")
            val content = deltaObj?.opt("content")
            val text = when (content) {
                is String -> content
                is JSONArray -> {
                    buildString {
                        for (i in 0 until content.length()) {
                            val part = content.optJSONObject(i)
                            val t = part?.optString("text")
                            if (!t.isNullOrEmpty()) append(t)
                        }
                    }
                }
                else -> null
            }
            ChunkParseResult(delta = text)
        } catch (_: Exception) {
            ChunkParseResult()
        }
    }

    private fun extractNonStreamingContent(rawJson: String?): String? {
        if (rawJson.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(rawJson)
            val choices = obj.optJSONArray("choices") ?: return null
            val first = choices.optJSONObject(0) ?: return null
            val message = first.optJSONObject("message") ?: return null
            when (val content = message.opt("content")) {
                is String -> content.takeIf { it.isNotBlank() }
                is JSONArray -> buildString {
                    for (i in 0 until content.length()) {
                        val part = content.optJSONObject(i)
                        val t = part?.optString("text")
                        if (!t.isNullOrEmpty()) append(t)
                    }
                }.takeIf { it.isNotBlank() }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseErrorMessage(rawBody: String?, statusCode: Int): String {
        if (!rawBody.isNullOrBlank()) {
            try {
                val obj = JSONObject(rawBody)
                val err = obj.optJSONObject("error")
                val msg = err?.optString("message")?.takeIf { it.isNotBlank() }
                if (msg != null) return msg
            } catch (_: Exception) {
                // fallback below
            }
        }
        return when (statusCode) {
            401 -> "Invalid API key (401). Please check your OpenRouter configuration."
            402 -> "Insufficient credits (402). Select a free model or top up on OpenRouter."
            404 -> "Selected model was not found (404)."
            429 -> "Rate limit reached (429). Wait a moment and try again."
            in 500..599 -> "OpenRouter server error ($statusCode). Try again shortly."
            else -> "Request failed (HTTP $statusCode)."
        }
    }

    class OpenRouterHttpException(val code: Int, override val message: String) : IOException(message)

    companion object {
        const val BASE_URL = "https://openrouter.ai/api/v1/"
        private const val CHAT_COMPLETIONS_URL = "https://openrouter.ai/api/v1/chat/completions"
        private const val MODELS_URL = "https://openrouter.ai/api/v1/models"
        private const val KEY_INFO_URL = "https://openrouter.ai/api/v1/key"
        private const val APP_REFERER = "https://zero-ai.app"
        private const val APP_TITLE = "ZERO AI"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
