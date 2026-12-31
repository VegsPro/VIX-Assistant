package com.vegspro.vixassistant.core.workspace

import com.vegspro.vixassistant.core.agent.AssistantTool
import com.vegspro.vixassistant.core.agent.ToolResult
import org.json.JSONObject

class WorkspaceTool(private val workspace: WorkspaceManager) : AssistantTool {
    override val id = "android.workspace"
    override fun isAvailable() = workspace.isConfigured()

    override fun execute(input: String): ToolResult = runCatching {
        val req = JSONObject(input)
        when (req.optString("operation")) {
            "list" -> ToolResult(true, workspace.listFiles())
            "read" -> ToolResult(true, workspace.readText(req.getString("name")).also { require(!it.startsWith("Файл не найден:")) { it } })
            "write" -> ToolResult(true, workspace.writeText(req.getString("name"), req.getString("content")))
            "mkdir" -> ToolResult(true, workspace.createFolder(req.getString("name")))
            "delete" -> ToolResult(true, workspace.delete(req.getString("name")))
            "rename" -> ToolResult(true, workspace.rename(req.getString("name"), req.getString("new_name")))
            "search" -> ToolResult(true, workspace.search(req.getString("query")))
            else -> ToolResult(false, "Операции: list, read, write, mkdir, delete, rename, search.")
        }
    }.getOrElse { ToolResult(false, it.message ?: "Ошибка доступа к файлу.") }

    override fun canRetry(input: String) = runCatching { JSONObject(input).optString("operation") in setOf("list","read","search") }.getOrDefault(false)
    override fun verify(input: String, result: ToolResult): Boolean {
        if (!result.success) return false
        return runCatching {
            val req=JSONObject(input)
            if (req.optString("operation")=="write") workspace.verifyText(req.getString("name"),req.getString("content")) else true
        }.getOrDefault(false)
    }
}
