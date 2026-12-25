package com.maxtos.zolt

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ChatTurn(val role: String, val content: String)

enum class AiProvider { OPENAI_COMPATIBLE, ANTHROPIC, GEMINI }

object AiApiClient {
    private const val MAX_REQUEST_CHARS = 80_000
    private const val MAX_RESPONSE_BYTES = 8 * 1024 * 1024

    fun isLocalEndpoint(endpoint: String): Boolean = runCatching {
        URL(endpoint).let { parsed ->
            parsed.protocol == "http" &&
                parsed.host.lowercase() in setOf("127.0.0.1", "localhost", "10.0.2.2") &&
                parsed.userInfo == null
        }
    }.getOrDefault(false)

    fun requiresApiKey(endpoint: String): Boolean = !isLocalEndpoint(endpoint)

    private fun readBounded(input: java.io.InputStream): String {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= MAX_RESPONSE_BYTES) { "AI provider response exceeds the 8 MB safety limit." }
            output.write(buffer, 0, count)
        }
        return output.toString(Charsets.UTF_8.name())
    }

    suspend fun send(
        endpoint: String,
        model: String,
        apiKey: String,
        history: List<ChatTurn>
    ): String = withContext(Dispatchers.IO) {
        require(model.isNotBlank()) { "Enter a model name in Settings." }

        val provider = when {
            endpoint.startsWith("anthropic://") -> AiProvider.ANTHROPIC
            endpoint.startsWith("gemini://") -> AiProvider.GEMINI
            else -> AiProvider.OPENAI_COMPATIBLE
        }
        val url = when (provider) {
            AiProvider.ANTHROPIC -> "https://api.anthropic.com/v1/messages"
            AiProvider.GEMINI -> "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
            AiProvider.OPENAI_COMPATIBLE -> endpoint
        }
        val isLocalDevelopmentEndpoint = isLocalEndpoint(url)
        val isSecureHttpsEndpoint = runCatching {
            URL(url).let { parsed -> parsed.protocol == "https" && parsed.host.isNotBlank() && parsed.userInfo == null }
        }.getOrDefault(false)
        require(isSecureHttpsEndpoint ||
            (provider == AiProvider.OPENAI_COMPATIBLE && isLocalDevelopmentEndpoint)) {
            "Use a valid HTTPS endpoint. HTTP is permitted only for exact local development hosts."
        }
        require(apiKey.isNotBlank() || (provider == AiProvider.OPENAI_COMPATIBLE && isLocalDevelopmentEndpoint)) {
            "Add the provider API key in Settings."
        }

        val systemTurns = history.filter { it.role == "system" }.takeLast(8)
            .map { it.copy(content = it.content.take(8_000)) }
        var remainingChars = MAX_REQUEST_CHARS - systemTurns.sumOf { it.content.length }
        val conversationTurns = history.filter { it.role != "system" }.takeLast(16)
            .asReversed().mapNotNull { turn ->
                if (remainingChars <= 0) null else {
                    val bounded = turn.copy(content = turn.content.take(remainingChars))
                    remainingChars -= bounded.content.length
                    bounded
                }
            }.asReversed()
        val recent = systemTurns + conversationTurns
        val body = when (provider) {
            AiProvider.OPENAI_COMPATIBLE -> JSONObject().apply {
                put("model", model)
                put("messages", JSONArray().apply {
                    recent.forEach { put(JSONObject().put("role", it.role).put("content", it.content)) }
                })
                put("temperature", 0.7)
                put("stream", false)
            }
            AiProvider.ANTHROPIC -> JSONObject().apply {
                put("model", model)
                put("max_tokens", 2048)
                put("messages", JSONArray().apply {
                    recent.filter { it.role != "system" }.forEach {
                        put(JSONObject().put("role", it.role).put("content", it.content))
                    }
                })
                val systemText = recent.filter { it.role == "system" }.joinToString("\n\n") { it.content }.takeIf { it.isNotBlank() }
                if (!systemText.isNullOrBlank()) put("system", systemText)
            }
            AiProvider.GEMINI -> JSONObject().apply {
                put("contents", JSONArray().apply {
                    recent.filter { it.role != "system" }.forEach { turn ->
                        put(JSONObject().put("role", if (turn.role == "assistant") "model" else "user")
                            .put("parts", JSONArray().put(JSONObject().put("text", turn.content))))
                    }
                })
                val systemText = recent.filter { it.role == "system" }
                    .joinToString("\n\n") { it.content }.take(MAX_REQUEST_CHARS)
                    .takeIf { it.isNotBlank() }
                if (!systemText.isNullOrBlank()) {
                    put("systemInstruction", JSONObject().put("parts",
                        JSONArray().put(JSONObject().put("text", systemText))))
                }
                put("generationConfig", JSONObject().put("temperature", 0.7).put("maxOutputTokens", 2048))
            }
        }

        val requestUrl = url
        val connection = (URL(requestUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            instanceFollowRedirects = false
            connectTimeout = 20_000
            readTimeout = 90_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            when (provider) {
                AiProvider.OPENAI_COMPATIBLE -> if (apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer $apiKey")
                AiProvider.ANTHROPIC -> {
                    setRequestProperty("x-api-key", apiKey)
                    setRequestProperty("anthropic-version", "2023-06-01")
                }
                AiProvider.GEMINI -> setRequestProperty("x-goog-api-key", apiKey)
            }
        }

        val job = currentCoroutineContext()[Job]
        val cancellationHandle = job?.invokeOnCompletion { cause ->
            if (cause is CancellationException) connection.disconnect()
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.use { readBounded(it) }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching {
                    val json = JSONObject(response)
                    json.optJSONObject("error")?.optString("message")
                        ?: json.optString("message")
                }.getOrNull().orEmpty()
                throw IllegalStateException(
                    if (detail.isNotBlank()) "Provider error ($status): $detail"
                    else "Provider returned HTTP $status. Check model and API key."
                )
            }
            val geminiCandidates = if (provider == AiProvider.GEMINI)
                JSONObject(response).optJSONArray("candidates") else null
            require(provider != AiProvider.GEMINI || (geminiCandidates?.length() ?: 0) > 0) {
                val reason = JSONObject(response).optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
                if (reason.isNotBlank()) "Gemini blocked this prompt: $reason."
                else "Gemini returned no candidate response. Check safety settings, model access and prompt size."
            }
            val answer = when (provider) {
                AiProvider.OPENAI_COMPATIBLE -> JSONObject(response)
                    .getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").optString("content")
                AiProvider.ANTHROPIC -> JSONObject(response).getJSONArray("content").let { blocks ->
                    (0 until blocks.length()).mapNotNull { blocks.optJSONObject(it)?.optString("text")?.takeIf(String::isNotBlank) }
                        .joinToString("\n")
                }
                AiProvider.GEMINI -> geminiCandidates!!.getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").let { parts ->
                        (0 until parts.length()).mapNotNull { parts.optJSONObject(it)?.optString("text")?.takeIf(String::isNotBlank) }
                            .joinToString("\n")
                    }
            }
            if (answer.isBlank()) throw IllegalStateException("The model returned an empty response.")
            answer
        } finally {
            cancellationHandle?.dispose()
            connection.disconnect()
        }
    }
}
