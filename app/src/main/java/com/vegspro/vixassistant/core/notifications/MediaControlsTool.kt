package com.vegspro.vixassistant.core.notifications

import android.media.session.PlaybackState
import com.vegspro.vixassistant.core.agent.AssistantTool
import com.vegspro.vixassistant.core.agent.ToolResult
import org.json.JSONObject

class MediaControlsTool : AssistantTool {
    override val id: String = "android.media_controls"
    override fun isAvailable(): Boolean = VixNotificationListenerService.isConnected()
    override val requiredPermission: String? get() = if (isAvailable()) null else "notification_access"

    override fun canRetry(input: String): Boolean = runCatching { JSONObject(input).optString("operation") in setOf("play", "pause") }.getOrDefault(false)

    override fun verify(input: String, result: ToolResult): Boolean {
        if (!result.success) return false
        val operation = runCatching { JSONObject(input).optString("operation") }.getOrDefault("")
        if (operation !in setOf("play", "pause")) return true
        val expectedPlaying = operation == "play"
        val targetPackage = result.message.substringAfter("приложению ", "").trim().trimEnd(' ', '.').takeIf { it.isNotBlank() }
        repeat(8) { attempt ->
            val states = VixNotificationListenerService.instanceOrNull()?.activeMediaControllers().orEmpty()
                .filter { targetPackage == null || it.packageName == targetPackage }
                .mapNotNull { it.playbackState?.state }
            if (states.any { if (expectedPlaying) it == PlaybackState.STATE_PLAYING else it != PlaybackState.STATE_PLAYING }) return true
            if (attempt < 7) Thread.sleep(150)
        }
        return false
    }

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
