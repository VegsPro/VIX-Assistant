package com.vegspro.vixassistant.core.memory

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class MemoryEntry(
    val role: String,
    val text: String,
    val timestamp: Long
)

/** Small, on-device conversation history. It is never uploaded automatically. */
class ConversationMemory(context: Context, private val maxEntries: Int = 80) {
    private val preferences = context.getSharedPreferences("vix_conversation_memory", Context.MODE_PRIVATE)

    fun append(role: String, text: String, timestamp: Long = System.currentTimeMillis()) {
        require(role == "user" || role == "assistant" || role == "system")
        if (text.isBlank()) return
        val entries = read().toMutableList()
        entries += MemoryEntry(role, text.take(12_000), timestamp)
        val bounded = entries.takeLast(maxEntries.coerceIn(1, 500))
        val json = JSONArray()
        bounded.forEach { entry ->
            json.put(JSONObject().put("role", entry.role).put("text", entry.text).put("timestamp", entry.timestamp))
        }
        preferences.edit().putString(KEY_ENTRIES, json.toString()).apply()
    }

    fun read(): List<MemoryEntry> {
        val raw = preferences.getString(KEY_ENTRIES, null) ?: return emptyList()
        return runCatching {
            val json = JSONArray(raw)
            (0 until json.length()).map { index ->
                val item = json.getJSONObject(index)
                MemoryEntry(item.getString("role"), item.getString("text"), item.getLong("timestamp"))
            }
        }.getOrDefault(emptyList())
    }

    fun clear() {
        preferences.edit().remove(KEY_ENTRIES).apply()
    }

    companion object { private const val KEY_ENTRIES = "entries" }
}
