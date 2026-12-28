package com.vegspro.vixassistant.core.voice

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class ElevenLabsTtsClient {
    fun synthesize(context: Context, text: String, settings: ElevenLabsSettings): File {
        require(settings.apiKey.isNotBlank()) { "Добавь API key ElevenLabs в настройках голоса." }
        require(settings.voiceId.isNotBlank()) { "Добавь Voice ID ElevenLabs в настройках голоса." }
        val endpoint = "https://api.elevenlabs.io/v1/text-to-speech/${settings.voiceId}?output_format=mp3_44100_128"
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15000
            connection.readTimeout = 60000
            connection.doOutput = true
            connection.setRequestProperty("xi-api-key", settings.apiKey)
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "audio/mpeg")
            val body = JSONObject().put("text", text.take(5000)).put("model_id", "eleven_multilingual_v2")
                .put("voice_settings", JSONObject().put("stability", 0.5).put("similarity_boost", 0.75))
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) {
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                error("ElevenLabs API ($code): " + detail.take(240))
            }
            val file = File(context.cacheDir, "vix-elevenlabs-response.mp3")
            connection.inputStream.use { input -> file.outputStream().use { output -> input.copyTo(output) } }
            check(file.length() > 0) { "ElevenLabs вернул пустое аудио." }
            return file
        } finally { connection.disconnect() }
    }
}
