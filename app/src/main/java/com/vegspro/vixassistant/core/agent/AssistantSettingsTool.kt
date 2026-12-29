package com.vegspro.vixassistant.core.agent

import com.vegspro.vixassistant.core.voice.AssistantPreferencesStore
import org.json.JSONObject

/** Applies only assistant preferences that the user directly asks to change. */
class AssistantSettingsTool(private val settings: AssistantPreferencesStore) : AssistantTool {
    override val id: String = "android.assistant_settings"
    override fun isAvailable(): Boolean = true

    override fun execute(input: String): ToolResult = runCatching {
        val json = JSONObject(input)
        when (json.optString("operation")) {
            "get_user_name" -> ToolResult(true, settings.userName.ifBlank { "Имя пока не указано в профиле." })
            "get_location" -> ToolResult(true, settings.weatherLocation.ifBlank { "Местоположение не задано. Спроси пользователя, в каком городе или районе он хочет получать погоду." })
            "set_location" -> {
                val location = json.getString("location").trim()
                require(location.isNotBlank() && location.length <= 120) { "Укажи город или район длиной до 120 символов." }
                settings.weatherLocation = location
                ToolResult(true, "Местоположение для погоды и локального поиска сохранено: ${settings.weatherLocation}.")
            }
            "set_user_name" -> {
                val name = json.getString("name").trim()
                require(name.isNotBlank() && name.length <= 40)
                settings.userName = name
                ToolResult(true, "Имя профиля сохранено: $name.")
            }
            "set_profanity" -> {
                settings.profanityEnabled = json.getBoolean("enabled")
                ToolResult(true, if (settings.profanityEnabled) "Неформальная речь и мат разрешены настройками." else "Мат отключён.")
            }
            "set_name" -> {
                val name = json.getString("name").trim()
                require(name.isNotBlank() && name.length <= 32) { "Имя должно содержать от 1 до 32 символов." }
                settings.assistantName = name
                ToolResult(true, "Имя ассистента изменено на «${settings.assistantName}».")
            }
            "set_context" -> {
                val count = json.getInt("messages")
                require(count in 2..40) { "Контекст должен быть от 2 до 40 сообщений." }
                settings.contextMessages = count
                ToolResult(true, "Размер контекста установлен: $count сообщений.")
            }
            "set_memory" -> {
                settings.memoryEnabled = json.getBoolean("enabled")
                ToolResult(true, if (settings.memoryEnabled) "Локальная память диалогов включена." else "Сохранение памяти отключено.")
            }
            else -> ToolResult(false, "Неизвестная настройка ассистента.")
        }
    }.getOrElse { ToolResult(false, it.message ?: "Не удалось изменить настройку.") }
}
