package com.vegspro.vixassistant.core.notifications

import android.media.session.PlaybackState
import com.vegspro.vixassistant.core.agent.AssistantTool
import com.vegspro.vixassistant.core.agent.ToolResult
import org.json.JSONObject

class MediaControlsTool : AssistantTool {
    override val id: String = "android.media_controls"
    override fun isAvailable(): Boolean = VixNotificationListenerService.isConnected()

    override fun canRetry(input: String): Boolean = runCatching { JSONObject(input).optString("operation") in setOf("play", "pause") }.getOrDefault(false)

    override fun execute(input: String): ToolResult = runCatching {
        val service = VixNotificationListenerService.instanceOrNull()
            ?: error("Сначала включи доступ VIX к уведомлениям в Android.")
        val controllers = service.activeMediaControllers()
        val controller = controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: controllers.firstOrNull()
            ?: error("Нет активной медиасессии. Сначала запусти музыкальное приложение.")
        val operation = JSONObject(input).getString("operation")
        when (operation) {
            "play" -> controller.transportControls.play()
            "pause" -> controller.transportControls.pause()
            "next" -> controller.transportControls.skipToNext()
            "previous" -> controller.transportControls.skipToPrevious()
            else -> error("Неизвестная команда управления медиа.")
        }
        val app = controller.packageName
        ToolResult(true, "Команда $operation отправлена приложению $app.")
    }.getOrElse { ToolResult(false, it.message ?: "Не удалось управлять воспроизведением.") }
}
