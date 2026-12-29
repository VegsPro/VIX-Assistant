package com.vegspro.vixassistant.core.models

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class ModelClient {
    @Volatile private var activeConnection: HttpURLConnection? = null

    fun cancelCurrentRequest() { activeConnection?.disconnect() }

    fun complete(configuration: ModelConfiguration, systemPrompt: String, userPrompt: String): String =
        if (configuration.provider == ModelProvider.GEMINI) completeGemini(configuration, systemPrompt, userPrompt)
        else completeOpenAiCompatible(configuration, systemPrompt, userPrompt)

    /**
     * Streams OpenAI-compatible SSE deltas and surfaces only the model's JSON "reply" field.
     * Gemini currently uses its non-streaming endpoint, while still returning the same plan schema.
     */
    fun completeStreaming(
        configuration: ModelConfiguration,
        systemPrompt: String,
        userPrompt: String,
        onReplyUpdate: (String) -> Unit,
        imageDataUrl: String? = null
    ): String {
        if (configuration.provider == ModelProvider.GEMINI) {
            return completeGemini(configuration, systemPrompt, userPrompt, imageDataUrl)
        }
        val endpoint = configuration.baseUrl.trimEnd('/') + "/chat/completions"
        val body = JSONObject().put("model", configuration.model)
            .put("temperature", configuration.temperature)
            .put("max_tokens", configuration.maxOutputTokens)
            .put("stream", true)
            .put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", systemPrompt))
                .put(JSONObject().put("role", "user").put("content", if (imageDataUrl == null) userPrompt else JSONArray()
                    .put(JSONObject().put("type", "text").put("text", userPrompt))
                    .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", imageDataUrl))))))
        val headers = mutableMapOf("Content-Type" to "application/json", "Accept" to "text/event-stream")
        if (configuration.apiKey.isNotBlank()) headers["Authorization"] = "Bearer " + configuration.apiKey

        val connection = URL(endpoint).openConnection() as HttpURLConnection
        activeConnection = connection
        val accumulated = StringBuilder()
        val rawLines = StringBuilder()
        var lastReply = ""
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15000
            connection.readTimeout = 60000
            connection.doOutput = true
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            if (status !in 200..299) {
                val payload = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val detail = runCatching { JSONObject(payload).optJSONObject("error")?.optString("message") }.getOrNull()
                error("Ошибка API ($status): " + (detail?.takeIf { it.isNotBlank() } ?: payload.take(300)))
            }
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    rawLines.append(line).append("\n")
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    val delta = runCatching {
                        JSONObject(data).optJSONArray("choices")
                            ?.optJSONObject(0)?.optJSONObject("delta")?.optString("content").orEmpty()
                    }.getOrDefault("")
                    if (delta.isBlank()) continue
                    accumulated.append(delta)
                    val reply = extractPartialReply(accumulated.toString())
                    if (reply.isNotBlank() && reply != lastReply) {
                        lastReply = reply
                        onReplyUpdate(reply)
                    }
                }
            }
            if (accumulated.isBlank()) {
                val fallback = runCatching { JSONObject(rawLines.toString()).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty() }.getOrDefault("")
                check(fallback.isNotBlank()) { "Модель не вернула потоковый ответ." }
                val reply = extractPartialReply(fallback)
                if (reply.isNotBlank()) onReplyUpdate(reply)
                return fallback
            }
            return accumulated.toString()
        } finally {
            connection.disconnect()
            if (activeConnection === connection) activeConnection = null
        }
    }

    private fun completeOpenAiCompatible(config: ModelConfiguration, system: String, user: String): String {
        val endpoint = config.baseUrl.trimEnd('/') + "/chat/completions"
        val body = JSONObject().put("model", config.model).put("temperature", config.temperature)
            .put("max_tokens", config.maxOutputTokens)
            .put("messages", JSONArray().put(JSONObject().put("role", "system").put("content", system))
                .put(JSONObject().put("role", "user").put("content", user)))
        val headers = mutableMapOf("Content-Type" to "application/json")
        if (config.apiKey.isNotBlank()) headers["Authorization"] = "Bearer " + config.apiKey
        val response = request(endpoint, body, headers)
        val content = response.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty()
        check(content.isNotBlank()) { "Модель вернула пустой ответ." }
        return content
    }

    private fun completeGemini(config: ModelConfiguration, system: String, user: String, imageDataUrl: String? = null): String {
        require(config.apiKey.isNotBlank()) { "Для Gemini нужен API key." }
        val endpoint = config.baseUrl.trimEnd('/') + "/models/" + config.model + ":generateContent?key=" + config.apiKey
        val parts = JSONArray().put(JSONObject().put("text", user))
        if (imageDataUrl != null) {
            val encoded = imageDataUrl.substringAfter("base64,", "")
            require(encoded.isNotBlank() && encoded.length <= 5_000_000) { "Изображение слишком большое." }
            parts.put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", encoded)))
        }
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put("generationConfig", JSONObject().put("temperature", config.temperature).put("maxOutputTokens", config.maxOutputTokens))
        val response = request(endpoint, body, mapOf("Content-Type" to "application/json"))
        val answer = response.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")
            ?.optJSONArray("parts")?.optJSONObject(0)?.optString("text").orEmpty()
        check(answer.isNotBlank()) { "Gemini вернул пустой ответ." }
        return answer
    }

    private fun request(endpoint: String, body: JSONObject, headers: Map<String, String>): JSONObject {
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        activeConnection = connection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15000
            connection.readTimeout = 60000
            connection.doOutput = true
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val payload = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching { JSONObject(payload).optJSONObject("error")?.optString("message") }.getOrNull()
                error("Ошибка API ($status): " + (detail?.takeIf { it.isNotBlank() } ?: payload.take(300)))
            }
            return JSONObject(payload)
        } finally {
            connection.disconnect()
            if (activeConnection === connection) activeConnection = null
        }
    }

    companion object {
        /** Extracts a possibly incomplete JSON string field without exposing the planner's JSON. */
        internal fun extractPartialReply(json: String): String {
            val key = Regex("\"reply\"\\s*:\\s*\"").find(json) ?: return ""
            val start = key.range.last + 1
            val out = StringBuilder()
            var index = start
            while (index < json.length) {
                val char = json[index++]
                if (char == '"') break
                if (char != '\\') {
                    out.append(char)
                    continue
                }
                if (index >= json.length) break
                when (val escaped = json[index++]) {
                    '"' -> out.append('"')
                    '\\' -> out.append('\\')
                    '/' -> out.append('/')
                    'b' -> out.append('\b')
                    'f' -> out.append('\u000C')
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    't' -> out.append('\t')
                    'u' -> {
                        if (index + 4 > json.length) break
                        val code = json.substring(index, index + 4).toIntOrNull(16) ?: break
                        out.append(code.toChar())
                        index += 4
                    }
                    else -> out.append(escaped)
                }
            }
            return out.toString()
        }
    }
}
