package com.vegspro.vixassistant.core.voice

import android.content.Context
import audio.soniqo.speech.SttModel

/** Persists speech-to-text selection independently from the LLM and TTS settings. */
class SpeechRecognitionSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("vix_speech_preferences", Context.MODE_PRIVATE)

    companion object { const val ANDROID_RUSSIAN = "ANDROID_RUSSIAN" }

    init {
        val selected = prefs.getString("stt_model_id", null)
        val legacy = prefs.getString("stt_model", null)
        if (selected == null && (legacy == null || legacy == SttModel.PARAKEET_EOU.name)) {
            prefs.edit().putString("stt_model_id", ANDROID_RUSSIAN).apply()
        }
    }

    var sttModelId: String
        get() = prefs.getString("stt_model_id", prefs.getString("stt_model", SttModel.PARAKEET_EOU.name)) ?: SttModel.PARAKEET_EOU.name
        set(value) { prefs.edit().putString("stt_model_id", value).apply() }

    var sttModel: SttModel
        get() = runCatching { SttModel.valueOf(sttModelId) }.getOrDefault(SttModel.PARAKEET_EOU)
        set(value) { prefs.edit().putString("stt_model", value.name).putString("stt_model_id", value.name).apply() }

    var cloudEnabled: Boolean
        get() = prefs.getBoolean("cloud_enabled", false)
        set(value) { prefs.edit().putBoolean("cloud_enabled", value).apply() }

    var cloudEndpoint: String
        get() = prefs.getString("cloud_endpoint", "https://api.openai.com/v1/audio/transcriptions")?.trim().orEmpty()
        set(value) { prefs.edit().putString("cloud_endpoint", value.trim().take(500)).apply() }

    var cloudModel: String
        get() = prefs.getString("cloud_model", "whisper-1")?.trim().orEmpty()
        set(value) { prefs.edit().putString("cloud_model", value.trim().take(100)).apply() }

    var cloudApiKey: String
        get() = prefs.getString("cloud_api_key", "")?.trim().orEmpty()
        set(value) { prefs.edit().putString("cloud_api_key", value.trim().take(500)).apply() }
}
