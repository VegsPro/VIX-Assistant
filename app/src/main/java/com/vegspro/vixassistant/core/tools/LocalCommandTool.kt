package com.vegspro.vixassistant.core.tools

import com.vegspro.vixassistant.core.agent.AssistantTool
import com.vegspro.vixassistant.core.agent.ToolResult

class LocalCommandTool(private val executor: LocalCommandExecutor) : AssistantTool {
    override val id: String = "android.local_command"
    override fun isAvailable(): Boolean = true

    override fun execute(input: String): ToolResult {
        val message = executor.execute(input)
        return ToolResult(success = !isFailureMessage(message), message = message)
    }

    override fun verify(input: String, result: ToolResult): Boolean = result.success

    companion object {
        internal fun isFailureMessage(message: String): Boolean = listOf(
            "Пока не умею", "Пока знаю", "Не удалось", "Не получилось",
            "Не нашёл", "На этом телефоне нет", "Нужна длительность",
            "Скажи длительность", "Приложение", "Требуется разрешение"
        ).any { message.startsWith(it, ignoreCase = true) }
    }
}
