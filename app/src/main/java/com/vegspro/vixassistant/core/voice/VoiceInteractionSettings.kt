package com.vegspro.vixassistant.core.voice

import android.content.Context

/** Persisted independent voice interaction switches. */
class VoiceInteractionSettings(context: Context) {
    private val preferences = context.getSharedPreferences("vix_voice_interaction", Context.MODE_PRIVATE)
    var continuousConversation: Boolean
        get() = preferences.getBoolean(KEY_CONTINUOUS, false)
        set(value) { preferences.edit().putBoolean(KEY_CONTINUOUS, value).apply() }
    val interruptVix: Boolean get() = preferences.getBoolean(KEY_INTERRUPT, true)
    val soundCues: Boolean get() = preferences.getBoolean(KEY_SOUNDS, false)
    val spokenResponses: Boolean get() = preferences.getBoolean(KEY_SPEECH, true)
    fun set(key: String, enabled: Boolean) {
        if (key == KEY_CONTINUOUS || key == KEY_INTERRUPT || key == KEY_SOUNDS || key == KEY_SPEECH) preferences.edit().putBoolean(key, enabled).apply()
    }
    companion object {
        const val KEY_CONTINUOUS = "continuous_conversation"
        const val KEY_INTERRUPT = "interrupt_vix"
        const val KEY_SOUNDS = "sound_cues"
        const val KEY_SPEECH = "spoken_responses"
    }
}
