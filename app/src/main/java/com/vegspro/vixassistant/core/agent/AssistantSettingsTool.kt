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
            "get_user_name" -> ToolResult(true, settings.userName.ifBlank { "Имя пока не указано в профиле." })\n            "set_user_name" -> {\n                val name = json.getString("name").trim()\n                require(name.isNotBlank() && name.length <= 40)\n                settings.userName = name\n                ToolResult(true, "Имя профиля сохранено: $name.")\n            }\n            "set_profanity" -> {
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
