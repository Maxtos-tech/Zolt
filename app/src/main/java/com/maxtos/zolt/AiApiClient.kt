package com.maxtos.zolt

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ChatTurn(val role: String, val content: String)

object AiApiClient {
    suspend fun send(
        endpoint: String,
        model: String,
        apiKey: String,
        history: List<ChatTurn>
    ): String = withContext(Dispatchers.IO) {
        require(endpoint.startsWith("https://") || endpoint.startsWith("http://")) {
            "Endpoint must start with http:// or https://"
        }
        require(model.isNotBlank()) { "Enter a model name in Settings." }

        val body = JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().apply {
                history.takeLast(24).forEach { turn ->
                    put(JSONObject().put("role", turn.role).put("content", turn.content))
                }
            })
            put("temperature", 0.7)
            put("stream", false)
        }

        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 90_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            if (apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer $apiKey")
        }

        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching {
                    JSONObject(response).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty()
                throw IllegalStateException(
                    if (detail.isNotBlank()) "Provider error ($status): $detail"
                    else "Provider returned HTTP $status. Check endpoint, model and API key."
                )
            }
            val content = JSONObject(response)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .optString("content")
            if (content.isBlank()) throw IllegalStateException("The model returned an empty response.")
            content
        } finally {
            connection.disconnect()
        }
    }
}
