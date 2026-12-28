package com.vegspro.vixassistant.core.workspace

import com.vegspro.vixassistant.core.agent.AssistantTool
import com.vegspro.vixassistant.core.agent.ToolResult
import org.json.JSONObject

class WorkspaceTool(private val workspace: WorkspaceManager) : AssistantTool {
    override val id: String = "android.workspace"
    override fun isAvailable(): Boolean = workspace.isConfigured()

    override fun execute(input: String): ToolResult = runCatching {
        val request = JSONObject(input)
        when (request.optString("operation")) {
            "list" -> ToolResult(true, workspace.listFiles())
            "read" -> ToolResult(true, workspace.readText(request.getString("name")))
            "write" -> {
                val name = request.getString("name")
                val content = request.getString("content")
                val result = workspace.writeText(name, content)
                ToolResult(true, result, verificationHint = "Проверить содержимое $name")
            }
            else -> ToolResult(false, "Неизвестная операция рабочего пространства.")
        }
    }.getOrElse { ToolResult(false, it.message ?: "Ошибка доступа к файлу.") }

    override fun canRetry(input: String): Boolean = runCatching { JSONObject(input).optString("operation") in setOf("list", "read") }.getOrDefault(false)

    override fun verify(input: String, result: ToolResult): Boolean {
        if (!result.success) return false
        return runCatching {
            val request = JSONObject(input)
            if (request.optString("operation") == "write") workspace.verifyText(request.getString("name"), request.getString("content")) else true
        }.getOrDefault(false)
    }
}