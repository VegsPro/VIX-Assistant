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
        val scope = request.optString("scope", "recent")
        if (request.optString("operation") == "dismiss_all") {
            val service = VixNotificationListenerService.instanceOrNull()
                ?: return ToolResult(false, "Нет доступа к шторке уведомлений. Включи доступ VIX к уведомлениям в настройках Android.")
            val dismissed = service.dismissAllActiveNotifications()
            return ToolResult(true, if (dismissed == 0) "В шторке уже нет уведомлений." else "Убрал уведомления из шторки. Удалено: $dismissed.")
        }
        val now = System.currentTimeMillis()
        val entries = if (scope == "active") {
            VixNotificationListenerService.instanceOrNull()?.activeNotificationsSnapshot().orEmpty()
        } else {
            store.read().asSequence()
                .filter { it.postedAt in (now - request.optLong("window_ms", 120_000L).coerceIn(1_000L, 600_000L))..now }
                .sortedByDescending { it.postedAt }
                .take(request.optInt("limit", 3).coerceIn(1, 3))
                .toList()
        }
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        val output = entries.joinToString("\n\n") { entry ->
            val title = entry.title.trim().ifBlank { "Уведомление" }
            val body = entry.text.replace(Regex("[\\r\\n\\t]+"), " ")
                .replace(Regex(" +"), " ").trim().take(360)
            val appName = resolveAppName(entry.packageName)?.takeIf { it.isNotBlank() } ?: "Приложение"
            buildString {
                append(appName).append(": ").append(title.take(140))
                if (body.isNotBlank() && !body.equals(title, ignoreCase = true)) append(". ").append(body)
                append(". ").append(formatter.format(Date(entry.postedAt)))
                if (entry.text.length > 360) append("…")
            }
        }
        val empty = if (scope == "active") "Сейчас в шторке нет доступных уведомлений." else "За последние две минуты новых уведомлений нет."
        ToolResult(true, if (output.isBlank()) empty else "Найдено уведомлений: ${entries.size}.\n\n$output")
    }.getOrElse { ToolResult(false, it.message ?: "Не удалось прочитать уведомления.") }

    @Suppress("DEPRECATION")
    private fun resolveAppName(packageName: String): String? = runCatching {
        val info = context.packageManager.getApplicationInfo(packageName, 0)
        context.packageManager.getApplicationLabel(info).toString()
    }.getOrNull()
}

