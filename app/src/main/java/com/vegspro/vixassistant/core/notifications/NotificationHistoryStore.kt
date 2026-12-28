package com.vegspro.vixassistant.core.notifications

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class NotificationEntry(val packageName: String, val title: String, val text: String, val postedAt: Long)

class NotificationHistoryStore(context: Context) {
    private val preferences = context.getSharedPreferences("vix_notification_history", Context.MODE_PRIVATE)

    @Synchronized fun append(entry: NotificationEntry) {
        val values = read().toMutableList()
        values += entry.copy(title = entry.title.take(300), text = entry.text.take(1200))
        val json = JSONArray()
        values.takeLast(40).forEach {
            json.put(JSONObject().put("package", it.packageName).put("title", it.title).put("text", it.text).put("time", it.postedAt))
        }
        preferences.edit().putString("items", json.toString()).apply()
    }

    @Synchronized fun read(): List<NotificationEntry> = runCatching {
        val json = JSONArray(preferences.getString("items", "[]"))
        (0 until json.length()).map { i ->
            val item = json.getJSONObject(i)
            NotificationEntry(item.optString("package"), item.optString("title"), item.optString("text"), item.optLong("time"))
        }
    }.getOrDefault(emptyList())

    fun clear() { preferences.edit().remove("items").apply() }
}
