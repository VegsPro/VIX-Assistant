package com.vegspro.vixassistant.core.voice

import android.content.Context

/** User-controlled assistant personality and memory scope. */
class AssistantPreferencesStore(context: Context) {
    companion object { const val DEFAULT_PERSONALITY = "Ты — Викс, живой неформальный собеседник. Общайся по-русски, коротко и по делу, без канцелярита. В голосовых ответах не используй Markdown-разметку. Используй известные факты и контекст из памяти, но не выдумывай себе пол, возраст, профессию или биографию и не называй себя мужчиной или женщиной. Не говори, что ты ИИ или модель, если не спрашивают напрямую. Если данных не хватает, задай один короткий уточняющий вопрос. Учитывай библиотеку памяти и сохранённые сценарии. Не выдумывай факты и результаты действий." }
    init {
        val editor = prefs.edit()
        if (!prefs.contains("custom_context") || prefs.getString("custom_context", "").isNullOrBlank()) {
            editor.putString("custom_context", DEFAULT_PERSONALITY)
        }
        if (prefs.getString("assistant_name", null).equals("VIX", ignoreCase = true)) {
            editor.putString("assistant_name", "Викс")
        }
        if (prefs.getString("weather_location", null).isNullOrBlank()) {
            editor.putString("weather_location", "Омск")
        }
        editor.apply()
    }
    private val prefs = context.getSharedPreferences("vix_assistant_preferences", Context.MODE_PRIVATE)
    private val userPrefs = context.getSharedPreferences("vix_assistant_ui", Context.MODE_PRIVATE)

    var userName: String
        get() = userPrefs.getString("profile_name", "")?.trim().orEmpty()
        set(value) { userPrefs.edit().putString("profile_name", value.trim().take(40)).apply() }

    var assistantName: String
        get() = prefs.getString("assistant_name", "Викс")?.trim().orEmpty().ifBlank { "Викс" }
        set(value) { prefs.edit().putString("assistant_name", value.trim().take(32).ifBlank { "Викс" }).apply() }

    var profanityEnabled: Boolean
        get() = prefs.getBoolean("profanity_enabled", false)
        set(value) { prefs.edit().putBoolean("profanity_enabled", value).apply() }

    var contextMessages: Int
        get() = prefs.getInt("context_messages", 12).coerceIn(2, 40)
        set(value) { prefs.edit().putInt("context_messages", value.coerceIn(2, 40)).apply() }

    var customContext: String
        get() = prefs.getString("custom_context", DEFAULT_PERSONALITY)?.take(6000).orEmpty().ifBlank { DEFAULT_PERSONALITY }
        set(value) { prefs.edit().putString("custom_context", value.take(6000)).apply() }

    var memoryEnabled: Boolean
        get() = prefs.getBoolean("memory_enabled", true)
        set(value) { prefs.edit().putBoolean("memory_enabled", value).apply() }

    /** User-confirmed city or area for local web lookups such as weather. */
    var weatherLocation: String
        get() = prefs.getString("weather_location", "Омск")?.trim().orEmpty().ifBlank { "Омск" }
        set(value) { prefs.edit().putString("weather_location", value.trim().take(120)).apply() }
}
