package com.vegspro.vixassistant.core.memory

import com.vegspro.vixassistant.core.agent.AssistantTool
import com.vegspro.vixassistant.core.agent.ToolResult
import org.json.JSONObject

/** Read/write tool for the user's private Markdown memory library. */
class MemoryLibraryTool(private val library: MemoryLibraryStore) : AssistantTool {
    override val id = "memory.library"
    override fun isAvailable() = true

    override fun execute(input: String): ToolResult = runCatching {
        val request = JSONObject(input)
        when (request.optString("operation")) {
            "list" -> ToolResult(true, library.documents().joinToString("\n") {
                "${it.path} • ${it.sizeBytes} Б • ${it.summary}"
            }.ifBlank { "Библиотека пока пуста." })
            "read" -> {
                val content = library.read(request.getString("path"))
                ToolResult(true, if (content.length > 18_000) content.take(18_000) + "\\n\\n[Показана первая часть документа. Полный текст доступен в редакторе библиотеки.]" else content)
            }
            "write" -> ToolResult(true, library.write(request.getString("path"), request.getString("content")))
            "delete" -> ToolResult(true, library.delete(request.getString("path")))
            "rename" -> ToolResult(true, library.rename(request.getString("path"), request.getString("new_path")))
            "search" -> {
                val query = request.getString("query")
                val hits = library.search(query)
                var remaining = 14_000
                val excerpts = hits.take(8).mapNotNull { document ->
                    if (remaining <= 0) return@mapNotNull null
                    val content = library.read(document.path)
                    val index = content.indexOf(query, ignoreCase = true).coerceAtLeast(0)
                    val startOffset = (index - 500).coerceAtLeast(0)
                    val excerpt = content.substring(startOffset, minOf(content.length, startOffset + minOf(2500, remaining)))
                    remaining -= excerpt.length
                    "**${document.path}**\\n${excerpt}"
                }
                ToolResult(true, excerpts.joinToString("\\n\\n").ifBlank { "Совпадений нет." })
            }
            "context_read" -> ToolResult(true, library.contextRules())
            "context_write" -> ToolResult(true, library.saveContextRules(request.getString("content")))
            else -> ToolResult(false, "Операции memory.library: list, read, write, delete, rename, search, context_read, context_write.")
        }
    }.getOrElse { ToolResult(false, it.message ?: "Ошибка библиотеки памяти.") }

    override fun verify(input: String, result: ToolResult): Boolean {
        if (!result.success) return false
        return runCatching {
            val request = JSONObject(input)
            when (request.optString("operation")) {
                "write" -> library.read(request.getString("path")) == request.getString("content")
                "context_write" -> library.contextRules() == request.getString("content")
                "delete" -> library.documents().none { it.path == request.optString("path") }
                "rename" -> library.documents().any { it.path == request.optString("new_path") }
                else -> true
            }
        }.getOrDefault(false)
    }

    override fun canRetry(input: String) = runCatching {
        JSONObject(input).optString("operation") in setOf("list", "read", "search", "context_read")
    }.getOrDefault(false)
}
