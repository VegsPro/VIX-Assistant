package com.vegspro.vixassistant.core.agent

import com.vegspro.vixassistant.core.models.ModelClient
import com.vegspro.vixassistant.core.models.ModelConfiguration
import com.vegspro.vixassistant.core.policy.ActionCategory
import org.json.JSONObject

class ModelTaskPlanner(private val client: ModelClient = ModelClient()) {
    fun cancel() = client.cancelCurrentRequest()

    fun plan(request: String, configuration: ModelConfiguration, availableToolIds: List<String>, memoryContext: String = "", onReplyUpdate: (String) -> Unit = {}): TaskPlan {
        val system = """
            Ты планировщик задач Android-ассистента Векс. Верни только JSON-объект без Markdown.
            Формат: {"reply":"краткий ответ пользователю или пустая строка","actions":[{"toolId":"...","input":"...","category":"...","description":"..."}]}.
            Доступные toolId: ${availableToolIds.joinToString()}.
            android.local_command принимает обычную строку команды на русском. android.termux принимает JSON {"command":"shell command"} и всегда требует отдельного подтверждения пользователя. android.workspace принимает JSON: {"operation":"list"}, {"operation":"read","name":"file.txt"} или {"operation":"write","name":"file.txt","content":"текст"}. Рабочая папка доступна только после явного выбора пользователем.\n            android.screen_accessibility принимает JSON {"operation":"inspect"}, {"operation":"tap_text","text":"..."}, {"operation":"back"} или {"operation":"home"}; нажатия всегда требуют подтверждения. internet.https_get принимает JSON {"url":"https://public.example/path"} только для публичного HTTPS GET. android.notifications принимает JSON {"limit":20} только при включённом Notification Access. android.media_controls принимает JSON {"operation":"play|pause|next|previous"} только при активной медиасессии и Notification Access.\n            Не придумывай инструменты. Если задачу нельзя выполнить доступными инструментами, верни {"actions":[]}.
            Категории: READ_LOCAL_DATA, NAVIGATE_OR_OPEN_APP, CREATE_OR_EDIT_LOCAL, REVERSIBLE_SETTING,
            DELETE_OR_BULK_MODIFY, SEND_OR_PUBLISH_EXTERNALLY, PAYMENT_OR_PURCHASE,
            SECURITY_OR_PERMISSION_CHANGE, HIGHLY_DESTRUCTIVE, UNKNOWN.
            Внешняя отправка, удаление, покупки, изменение разрешений и разрушительные действия
            всегда должны получить соответствующую категорию, не маскируй их под безопасные.
        """.trimIndent()
        val prompt = "Недавний контекст диалога:\n" + memoryContext + "\n\nТекущий запрос:\n" + request
        val raw = client.completeStreaming(configuration, system, prompt, onReplyUpdate)
        val jsonText = raw.substringAfter("```" + "json", raw).substringBefore("```").trim()
        val json = JSONObject(jsonText)
        val reply = json.optString("reply").takeIf { it.isNotBlank() }
        val actions = json.optJSONArray("actions") ?: return TaskPlan(emptyList(), assistantReply = reply)
        val planned = (0 until actions.length()).mapNotNull { index ->
            val item = actions.optJSONObject(index) ?: return@mapNotNull null
            val toolId = item.optString("toolId")
            if (toolId !in availableToolIds) return@mapNotNull null
            val input = item.optString("input")
            val proposed = runCatching { ActionCategory.valueOf(item.optString("category")) }.getOrDefault(ActionCategory.UNKNOWN)
            val category = inferCategory(toolId, input, proposed)
            PlannedAction(toolId, input, category, item.optString("description").ifBlank { "Выполнить действие" })
        }
        return TaskPlan(planned, assistantReply = reply)
    }

    /** Never trust a model-supplied safety label for privileged tools. */
    private fun inferCategory(toolId: String, input: String, proposed: ActionCategory): ActionCategory {
        return when (toolId) {
            "android.termux" -> ActionCategory.UNKNOWN
            "android.screen_accessibility" -> runCatching {
                when (JSONObject(input).optString("operation")) {
                    "inspect" -> ActionCategory.READ_LOCAL_DATA
                    "back", "home" -> ActionCategory.NAVIGATE_OR_OPEN_APP
                    else -> ActionCategory.UNKNOWN
                }
            }.getOrDefault(ActionCategory.UNKNOWN)
            "android.workspace" -> runCatching {
                when (JSONObject(input).optString("operation")) {
                    "list", "read" -> ActionCategory.READ_LOCAL_DATA
                    "write" -> ActionCategory.CREATE_OR_EDIT_LOCAL
                    else -> ActionCategory.UNKNOWN
                }
            }.getOrDefault(ActionCategory.UNKNOWN)
            "internet.https_get", "android.notifications" -> ActionCategory.READ_LOCAL_DATA
            "android.media_controls" -> ActionCategory.REVERSIBLE_SETTING
            "android.local_command" -> {
                val command = input.trim().lowercase()
                if (command.startsWith("открой ") || command.startsWith("запусти ")) ActionCategory.NAVIGATE_OR_OPEN_APP
                else ActionCategory.REVERSIBLE_SETTING
            }
            else -> proposed
        }
    }
}