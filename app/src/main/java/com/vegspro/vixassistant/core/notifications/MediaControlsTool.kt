package com.vegspro.vixassistant.core.notifications

import android.media.Rating
import android.media.session.PlaybackState
import com.vegspro.vixassistant.core.agent.AssistantTool
import com.vegspro.vixassistant.core.agent.ToolResult
import org.json.JSONObject

/** Media transport controls, pinned to the user's remembered music app when one is selected. */
class MediaControlsTool : AssistantTool {
    override val id: String = "android.media_controls"
    override fun isAvailable(): Boolean = VixNotificationListenerService.isConnected()
    override val requiredPermission: String? get() = if (isAvailable()) null else "notification_access"

    override fun canRetry(input: String): Boolean =
        runCatching { JSONObject(input).optString("operation") in setOf("play", "pause") }.getOrDefault(false)

    override fun verify(input: String, result: ToolResult): Boolean {
        if (!result.success) return false
        val operation = runCatching { JSONObject(input).optString("operation") }.getOrDefault("")
        if (operation !in setOf("play", "pause", "stop")) return true
        val expected = when (operation) {
            "play" -> PlaybackState.STATE_PLAYING
            "pause", "stop" -> PlaybackState.STATE_PAUSED
            else -> return true
        }
        val connectedService = VixNotificationListenerService.instanceOrNull()
        val targetPackage = connectedService?.let { PreferredMediaAppStore(it).get()?.packageName }
            ?: result.message.substringAfter("приложению ", "").trim().trimEnd(' ', '.').takeIf { it.isNotBlank() }
        repeat(8) { attempt ->
            val states = VixNotificationListenerService.instanceOrNull()?.activeMediaControllers().orEmpty()
                .filter { targetPackage == null || it.packageName == targetPackage }
                .mapNotNull { it.playbackState?.state }
            if (states.any { it == expected || (operation == "stop" && it in setOf(PlaybackState.STATE_STOPPED, PlaybackState.STATE_NONE)) }) return true
            if (attempt < 7) Thread.sleep(150)
        }
        return false
    }

    override fun execute(input: String): ToolResult = runCatching {
        val service = VixNotificationListenerService.instanceOrNull()
            ?: error("Сначала включи доступ VIX к уведомлениям в Android.")
        val operation = JSONObject(input).getString("operation")
        val preferred = PreferredMediaAppStore(service).get()
        var controllers = service.activeMediaControllers()
        if (preferred != null && controllers.none { it.packageName == preferred.packageName }) {
            // Launch the app the user actually selected. Do not silently fall back to
            // another active player (especially YouTube Music).
            val launchIntent = service.packageManager.getLaunchIntentForPackage(preferred.packageName)
                ?: error("Не могу открыть выбранное музыкальное приложение «${preferred.label}»: Android не предоставил экран запуска.")
            service.startActivity(launchIntent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            repeat(16) { attempt ->
                controllers = service.activeMediaControllers()
                if (controllers.any { it.packageName == preferred.packageName }) return@repeat
                if (attempt < 15) Thread.sleep(250)
            }
        }
        val controller = if (preferred != null) {
            controllers.firstOrNull { it.packageName == preferred.packageName }
                ?: error("Открыл «${preferred.label}», но приложение пока не создало медиасессию. Выбери трек в нём один раз, затем VIX сможет отправлять команды Play/Pause именно этому приложению.")
        } else {
            controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: controllers.firstOrNull()
                ?: error("Нет активной медиасессии. Сначала запусти музыкальное приложение или выбери его в настройках VIX.")
        }

        when (operation) {
            "play" -> controller.transportControls.play()
            "pause" -> controller.transportControls.pause()
            "stop" -> {
                val actions = controller.playbackState?.actions ?: 0L
                if (actions and PlaybackState.ACTION_STOP == 0L) error("Приложение «${preferred?.label ?: controller.packageName}» не поддерживает команду полной остановки через Android MediaSession.")
                controller.transportControls.stop()
            }
            "next" -> controller.transportControls.skipToNext()
            "previous" -> controller.transportControls.skipToPrevious()
            "favorite" -> {
                val actions = controller.playbackState?.actions ?: 0L
                if (actions and PlaybackState.ACTION_SET_RATING == 0L) {
                    error("Приложение «${preferred?.label ?: controller.packageName}» не поддерживает добавление текущего трека в избранное через Android MediaSession.")
                }
                controller.transportControls.setRating(Rating.newHeartRating(true))
            }
            else -> error("Неизвестная команда управления медиа.")
        }
        val app = preferred?.label ?: controller.packageName
        val confirmation = if (operation == "favorite") "Отправил приложению $app запрос добавить текущий трек в избранное." else "Команда $operation отправлена приложению $app."
        ToolResult(true, confirmation)
    }.getOrElse { ToolResult(false, it.message ?: "Не удалось управлять воспроизведением.") }
}
