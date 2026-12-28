package com.vegspro.vixassistant.core.tools

import com.vegspro.vixassistant.core.agent.AssistantTool
import com.vegspro.vixassistant.core.agent.ToolResult

class LocalCommandTool(private val executor: LocalCommandExecutor) : AssistantTool {
    override val id: String = "android.local_command"
    override fun isAvailable(): Boolean = true

    override fun execute(input: String): ToolResult {
        val message = executor.execute(input)
        val unsupported = message.startsWith("Пока не умею")
        return ToolResult(success = !unsupported, message = message)
    }

    override fun verify(input: String, result: ToolResult): Boolean = result.success
}
