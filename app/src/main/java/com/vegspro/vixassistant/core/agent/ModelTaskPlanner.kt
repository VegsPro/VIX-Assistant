package com.vegspro.vixassistant.core.agent

import com.vegspro.vixassistant.core.models.ModelClient
import com.vegspro.vixassistant.core.models.ModelConfiguration
import com.vegspro.vixassistant.core.policy.ActionCategory
import org.json.JSONObject

class ModelTaskPlanner(private val client: ModelClient = ModelClient()) {
    fun plan(request: String, configuration: ModelConfiguration, availableToolIds: List<String>, memoryContext: String = ""): TaskPlan {
        val system = """
            Ты планировщик задач Android-ассистента Векс. Верни только JSON-объект без Markdown.
            Формат: {"reply":"краткий ответ пользователю или пустая строка","actions":[{"toolId":"...","input":"...","category":"...","description":"..."}]}.
            Доступные toolId: ${availableToolIds.joinToString()}.
            android.local_command принимает обычную строку команды на русском. android.termux принимает JSON {"command":"shell command"} и всегда требует отдельного подтверждения пользователя. android.workspace принимает JSON: {"operation":"list"}, {"operation":"read","name":"file.txt"} или {"operation":"write","name":"file.txt","content":"текст"}. Рабочая папка доступна только после явного выбора пользователем.\n            Не придумывай инструменты. Если задачу нельзя выполнить доступными инструментами, верни {"actions":[]}.
            Категории: READ_LOCAL_DATA, NAVIGATE_OR_OPEN_APP, CREATE_OR_EDIT_LOCAL, REVERSIBLE_SETTING,
            DELETE_OR_BULK_MODIFY, SEND_OR_PUBLISH_EXTERNALLY, PAYMENT_OR_PURCHASE,
            SECURITY_OR_PERMISSION_CHANGE, HIGHLY_DESTRUCTIVE, UNKNOWN.
            Внешняя отправка, удаление, покупки, изменение разрешений и разрушительные действия
            всегда должны получить соответствующую категорию, не маскируй их под безопасные.
        """.trimIndent()
        val prompt = "Недавний контекст диалога:\n" + memoryContext + "\n\nТекущий запрос:\n" + request
        val raw = client.complete(configuration, system, prompt)
        val jsonText = raw.substringAfter("```" + "json", raw).substringBefore("```").trim()
        val json = JSONObject(jsonText)
        val reply = json.optString("reply").takeIf { it.isNotBlank() }
        val actions = json.optJSONArray("actions") ?: return TaskPlan(emptyList(), assistantReply = reply)
        val planned = (0 until actions.length()).mapNotNull { index ->
            val item = actions.optJSONObject(index) ?: return@mapNotNull null
            val toolId = item.optString("toolId")
            if (toolId !in availableToolIds) return@mapNotNull null
            val category = runCatching { ActionCategory.valueOf(item.optString("category")) }.getOrDefault(ActionCategory.UNKNOWN)
            PlannedAction(toolId, item.optString("input"), category, item.optString("description").ifBlank { "Выполнить действие" })
        }
        return TaskPlan(planned, assistantReply = reply)
    }
}