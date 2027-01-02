package com.vegspro.vixassistant.core.voice

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class ElevenLabsTtsClient {
    fun synthesize(context: Context, text: String, settings: ElevenLabsSettings): File =
        when (settings.provider.lowercase()) {
            "yandex" -> synthesizeYandex(context, text, settings)
            "openai", "custom", "api", "mishubaobao" -> synthesizeOpenAiCompatible(context, text, settings)
            else -> synthesizeElevenLabs(context, text, settings)
        }

    private fun synthesizeElevenLabs(context: Context, text: String, settings: ElevenLabsSettings): File {
        require(settings.apiKey.isNotBlank()) { "API key не задан." }
        require(settings.voiceId.isNotBlank()) { "Voice ID не задан." }
        val endpoint = "https://api.elevenlabs.io/v1/text-to-speech/${settings.voiceId}?output_format=mp3_44100_128"
        return requestAudio(context, endpoint, mapOf("xi-api-key" to settings.apiKey), JSONObject()
            .put("text", text.take(5000)).put("model_id", "eleven_multilingual_v2")
            .put("voice_settings", JSONObject().put("stability", 0.5).put("similarity_boost", 0.75)))
    }

    private fun synthesizeOpenAiCompatible(context: Context, text: String, settings: ElevenLabsSettings): File {
        require(settings.apiKey.isNotBlank()) { "API key не задан." }
        require(settings.voiceId.isNotBlank()) { "Название голоса не задано." }
        val endpoint = settings.baseUrl.trimEnd('/') + "/audio/speech"
        return requestAudio(context, endpoint, mapOf("Authorization" to "Bearer ${settings.apiKey}"), JSONObject()
            .put("model", settings.model.ifBlank { "tts-1" })
            .put("voice", settings.voiceId)
            .put("input", text.take(4000))
            .put("response_format", "mp3"))
    }

    private fun synthesizeYandex(context: Context, text: String, settings: ElevenLabsSettings): File {
        require(settings.apiKey.isNotBlank()) { "API key Yandex Cloud не задан." }
        require(settings.folderId.isNotBlank()) { "Folder ID Yandex Cloud не задан." }
        require(settings.voiceId.isNotBlank()) { "Голос Yandex SpeechKit не задан." }
        val connection = URL("https://tts.api.cloud.yandex.net/speech/v1/tts:synthesize").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15000
            connection.readTimeout = 60000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Api-Key ${settings.apiKey}")
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connection.setRequestProperty("Accept", "audio/mpeg")
            val form = listOf(
                "text" to text.take(4000), "lang" to "ru-RU", "voice" to settings.voiceId,
                "folderId" to settings.folderId, "format" to "mp3"
            ).joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
            connection.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
            return saveResponse(context, connection, "vix-yandex-speech.mp3")
        } finally { connection.disconnect() }
    }

    private fun requestAudio(context: Context, endpoint: String, auth: Map<String, String>, body: JSONObject): File {
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15000
            connection.readTimeout = 60000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "audio/mpeg")
            auth.forEach { (key, value) -> connection.setRequestProperty(key, value) }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            return saveResponse(context, connection, "vix-cloud-speech.mp3")
        } finally { connection.disconnect() }
    }

    private fun saveResponse(context: Context, connection: HttpURLConnection, filename: String): File {
        val code = connection.responseCode
        if (code !in 200..299) {
            val detail = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            error("Сервис синтеза речи вернул HTTP $code: " + detail.take(240))
        }
        val file = File(context.cacheDir, filename)
        connection.inputStream.use { input -> file.outputStream().use { output -> input.copyTo(output) } }
        check(file.length() > 0) { "Сервис синтеза речи вернул пустое аудио." }
        return file
    }
}
