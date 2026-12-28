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

    private fun completeGemini(config: ModelConfiguration, system: String, user: String): String {
        require(config.apiKey.isNotBlank()) { "Для Gemini нужен API key." }
        val endpoint = config.baseUrl.trimEnd('/') + "/models/" + config.model + ":generateContent?key=" + config.apiKey
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", user)))))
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
}