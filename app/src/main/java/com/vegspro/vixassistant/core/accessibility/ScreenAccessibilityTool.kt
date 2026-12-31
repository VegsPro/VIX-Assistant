package com.vegspro.vixassistant.core.accessibility

import com.vegspro.vixassistant.core.agent.AssistantTool
import com.vegspro.vixassistant.core.agent.ToolResult
import android.os.Build
import org.json.JSONObject

class ScreenAccessibilityTool : AssistantTool {
    override val id: String = "android.screen_accessibility"
    override fun isAvailable(): Boolean = VixAccessibilityService.instance() != null
    override val requiredPermission: String? get() = if (isAvailable()) null else "accessibility"

    override fun canRetry(input: String): Boolean = runCatching { JSONObject(input).optString("operation") == "inspect" }.getOrDefault(false)

    override fun execute(input: String): ToolResult = runCatching {
        val service = VixAccessibilityService.instance() ?: error("Сначала включи службу доступности VIX в настройках Android.")
        val request = JSONObject(input)
        when (request.optString("operation")) {
            "inspect" -> ToolResult(true, service.readVisibleText())
            "set_text" -> {
                val target = request.optString("field")
                val value = request.getString("value")
                val changed = service.setText(target, value)
                ToolResult(changed, if (changed) "Текст введён." else "Не удалось найти редактируемое поле: $target")
            }
            "scroll" -> {
                val direction = request.getString("direction")
                val moved = service.scroll(direction)
                ToolResult(moved, if (moved) "Экран прокручен." else "Не найден прокручиваемый элемент.")
            }
            "tap_text" -> {
                val target = request.getString("text")
                val clicked = service.clickText(target)
                ToolResult(clicked, if (clicked) "Нажат элемент: $target" else "Не удалось нажать элемент: $target")
            }
            "back" -> ToolResult(service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK), "Команда Назад отправлена.")
            "home" -> ToolResult(service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME), "Команда Домой отправлена.")
            "screenshot" -> {
                if (Build.VERSION.SDK_INT < 28) ToolResult(false, "Системный снимок экрана через доступность требует Android 9 или новее.")
                else {
                    val taken = service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
                    ToolResult(taken, if (taken) "Передал Android команду сделать системный снимок экрана." else "Android не выполнил команду снимка экрана.")
                }
            }
            else -> ToolResult(false, "Неизвестная операция экрана.")
        }
    }.getOrElse { ToolResult(false, it.message ?: "Ошибка службы доступности.") }
}
