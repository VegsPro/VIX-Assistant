package com.vegspro.vixassistant.core.notifications

import com.vegspro.vixassistant.core.agent.AssistantTool
import com.vegspro.vixassistant.core.agent.ToolResult
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NotificationHistoryTool(private val store: NotificationHistoryStore) : AssistantTool {
    override val id: String = "android.notifications"
    override fun isAvailable(): Boolean = VixNotificationListenerService.isConnected()
    override val requiredPermission: String? get() = if (isAvailable()) null else "notification_access"

    override fun canRetry(input: String): Boolean = isAvailable()

    override fun execute(input: String): ToolResult = runCatching {
        val limit = JSONObject(input).optInt("limit", 20).coerceIn(1, 40)
        val formatter = SimpleDateFormat("HH:mm dd.MM", Locale.getDefault())
        val entries = store.read().takeLast(limit).asReversed()
        val output = entries.joinToString("\n\n") {
            "[${formatter.format(Date(it.postedAt))}] ${it.packageName}\n${it.title}\n${it.text}"
        }
        ToolResult(true, output.ifBlank { "Сохранённых уведомлений нет." })
    }.getOrElse { ToolResult(false, it.message ?: "Не удалось прочитать уведомления.") }
}
