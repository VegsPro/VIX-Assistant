package com.vegspro.vixassistant.core.voice

import android.content.Context

/** User-controlled assistant personality and memory scope. */
class AssistantPreferencesStore(context: Context) {
    private val prefs = context.getSharedPreferences("vix_assistant_preferences", Context.MODE_PRIVATE)
    var assistantName: String
        get() = prefs.getString("assistant_name", "VIX")?.trim().orEmpty().ifBlank { "VIX" }
        set(value) { prefs.edit().putString("assistant_name", value.trim().take(32).ifBlank { "VIX" }).apply() }
    var profanityEnabled: Boolean
        get() = prefs.getBoolean("profanity_enabled", false)
        set(value) { prefs.edit().putBoolean("profanity_enabled", value).apply() }
    var contextMessages: Int
        get() = prefs.getInt("context_messages", 12).coerceIn(2, 40)
        set(value) { prefs.edit().putInt("context_messages", value.coerceIn(2, 40)).apply() }
    var memoryEnabled: Boolean
        get() = prefs.getBoolean("memory_enabled", true)
        set(value) { prefs.edit().putBoolean("memory_enabled", value).apply() }
}
