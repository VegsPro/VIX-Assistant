package com.vegspro.vixassistant.core.notifications

import android.content.Context
import com.vegspro.vixassistant.core.agent.AssistantTool
import com.vegspro.vixassistant.core.agent.ToolResult
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NotificationHistoryTool(private val store: NotificationHistoryStore, private val context: Context) : AssistantTool {
    override val id: String = "android.notifications"
    override fun isAvailable(): Boolean = VixNotificationListenerService.isConnected()
    override val requiredPermission: String? get() = if (isAvailable()) null else "notification_access"

    override fun canRetry(input: String): Boolean = isAvailable()

    override fun execute(input: String): ToolResult = runCatching {
        val request = JSONObject(input)
        val limit = request.optInt("limit", 3).coerceIn(1, 3)
        val now = System.currentTimeMillis()
        val sinceMs = now - 60_000L
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        val entries = store.read()
            .asSequence()
            .filter { it.postedAt in sinceMs..now }
            .sortedByDescending { it.postedAt }
            .take(limit)
            .toList()
        val output = entries.joinToString("\n\n") { entry ->
            val title = entry.title.trim().ifBlank { "Уведомление" }
            val body = entry.text
                .replace(Regex("[\\r\\n\\t]+"), " ")
                .replace(Regex(" +"), " ")
                .trim()
                .take(360)
            val appName = resolveAppName(entry.packageName)?.takeIf { it.isNotBlank() } ?: "Приложение"
            buildString {
                append(appName).append(": ").append(title.take(140))
                if (body.isNotBlank() && !body.equals(title, ignoreCase = true)) append(". ").append(body)
                if (entry.text.length > 360) append("…")
            }
        }
        ToolResult(true, output.ifBlank { "За последнюю минуту новых уведомлений нет." })
    }.getOrElse { ToolResult(false, it.message ?: "Не удалось прочитать уведомления.") }
    
    @Suppress("DEPRECATION")
    private fun resolveAppName(packageName: String): String? = runCatching {
        val info = context.packageManager.getApplicationInfo(packageName, 0)
        context.packageManager.getApplicationLabel(info).toString()
    }.getOrNull()
}

