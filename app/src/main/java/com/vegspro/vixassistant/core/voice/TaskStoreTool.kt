package com.vegspro.vixassistant.core.voice

import com.vegspro.vixassistant.core.agent.AssistantTool
import com.vegspro.vixassistant.core.agent.ToolResult
import org.json.JSONObject

/** Structured task-list operations exposed to the language model. */
class TaskStoreTool(private val store: TaskStore) : AssistantTool {
    override val id: String = "android.tasks"
    override fun isAvailable(): Boolean = true

    override fun execute(input: String): ToolResult = runCatching {
        val request = JSONObject(input)
        val message = when (request.optString("operation")) {
            "list" -> store.list()
            "today" -> store.todayList()
            "add" -> store.add(request.getString("text"))
            "complete" -> store.complete(request.getString("query"))
            "delete" -> store.delete(request.getString("query"))
            else -> error("Операции со списком задач: list, today, add, complete, delete.")
        }
        ToolResult(true, message)
    }.getOrElse { ToolResult(false, it.message ?: "Не удалось изменить список задач.") }

    override fun verify(input: String, result: ToolResult): Boolean = result.success
}
