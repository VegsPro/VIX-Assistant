package com.vegspro.vixassistant.core.voice

import android.content.Context

class WakeListenerSettings(context: Context) {
    companion object {
        const val MODE_FAST = "FAST"
        const val MODE_PRECISE = "PRECISE"
    }
    private val preferences = context.getSharedPreferences("vix_wake_settings", Context.MODE_PRIVATE)
    var enabled: Boolean
        get() = preferences.getBoolean("enabled", false)
        set(value) { preferences.edit().putBoolean("enabled", value).apply() }

    /** User-requested quiet mode: only a wake phrase may reactivate the assistant. */
    var silenced: Boolean
        get() = preferences.getBoolean("silenced", false)
        set(value) { preferences.edit().putBoolean("silenced", value).apply() }

    /** Explicit opt-in gate shown before the always-on microphone listener can be enabled. */
    var backgroundAllowed: Boolean
        get() = preferences.getBoolean("background_allowed", false)
        set(value) { preferences.edit().putBoolean("background_allowed", value).apply() }

    var wakePhrase: String
        get() = preferences.getString("wake_phrase", "Викс")?.trim().orEmpty().ifBlank { "Викс" }
        set(value) { preferences.edit().putString("wake_phrase", value.trim().take(80)).apply() }

    var wakeResponse: String
        get() = preferences.getString("wake_response", "Слушаю")?.trim().orEmpty().ifBlank { "Слушаю" }
        set(value) { preferences.edit().putString("wake_response", value.trim().take(80)).apply() }

    var tileSpeakResponse: Boolean
        get() = preferences.getBoolean("tile_speak_response", false)
        set(value) { preferences.edit().putBoolean("tile_speak_response", value).apply() }

    var wakeMode: String
        get() = preferences.getString("wake_mode", MODE_FAST) ?: MODE_FAST
        set(value) { preferences.edit().putString("wake_mode", if (value == MODE_PRECISE) MODE_PRECISE else MODE_FAST).apply() }

    var preferKeywordModel: Boolean
        get() = preferences.getBoolean("prefer_keyword_model", true)
        set(value) { preferences.edit().putBoolean("prefer_keyword_model", value).apply() }
}
