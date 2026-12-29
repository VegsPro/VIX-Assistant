package com.vegspro.vixassistant.core.agent

import com.vegspro.vixassistant.core.policy.ActionCategory
import com.vegspro.vixassistant.core.policy.AutonomyPolicy
import com.vegspro.vixassistant.core.policy.PolicyDecision

data class AgentTask(val id: String, val userRequest: String)

data class PlannedAction(
    val toolId: String,
    val input: String,
    val category: ActionCategory,
    val description: String
)

data class TaskPlan(val actions: List<PlannedAction>, val requiresModelReasoning: Boolean = false, val assistantReply: String? = null)

data class ToolResult(
    val success: Boolean,
    val message: String,
    val verificationHint: String? = null
)

data class AgentEvent(
    val taskId: String,
    val actionIndex: Int,
    val totalActions: Int,
    val state: State,
    val description: String,
    val detail: String? = null
) {
    enum class State { PLANNING, WAITING_FOR_APPROVAL, RUNNING, VERIFYING, SUCCEEDED, FAILED, BLOCKED, CANCELLED }
}

interface AssistantTool {
    val id: String
    fun isAvailable(): Boolean
    val requiredPermission: String? get() = null
    fun execute(input: String): ToolResult
    fun verify(input: String, result: ToolResult): Boolean = result.success
    fun canRetry(input: String): Boolean = false
}

fun interface ActionApproval {
    fun approve(action: PlannedAction): Boolean
}

class ToolRegistry(tools: List<AssistantTool>) {
    private val byId = tools.associateBy { it.id }

    init {
        require(byId.size == tools.size) { "Tool IDs must be unique" }
    }

    fun find(id: String): AssistantTool? = byId[id]
    fun all(): List<AssistantTool> = byId.values.toList()
}

class TaskCoordinator(
    private val registry: ToolRegistry,
    private val policy: AutonomyPolicy,
    private val approval: ActionApproval,
    private val observer: (AgentEvent) -> Unit = {},
    private val maxActions: Int = 20,
    private val maxRetriesPerStep: Int = 0
) {
    @Volatile private var cancelled = false

    fun cancel() { cancelled = true }

    fun run(task: AgentTask, plan: TaskPlan): List<ToolResult> {
        cancelled = false
        val actions = plan.actions.take(maxActions.coerceIn(1, 100))
        observer(AgentEvent(task.id, 0, actions.size, AgentEvent.State.PLANNING, "План готов", "${actions.size} действий"))
        val results = mutableListOf<ToolResult>()

        actions.forEachIndexed { index, action ->
            if (cancelled) {
                observer(event(task, index, actions.size, AgentEvent.State.CANCELLED, action.description))
                return results
            }

            val tool = registry.find(action.toolId)
            if (tool == null) {
                val failure = ToolResult(false, "Инструмент «${action.toolId}» не зарегистрирован.")
                results += failure
                observer(event(task, index, actions.size, AgentEvent.State.FAILED, action.description, failure.message))
                return results
            }
            if (!tool.isAvailable()) {
                val permission = tool.requiredPermission
                val failure = ToolResult(false, if (permission != null) "Требуется разрешение: $permission" else "Инструмент «${action.toolId}» сейчас недоступен.")
                results += failure
                observer(event(task, index, actions.size, AgentEvent.State.FAILED, action.description, failure.message))
                return results
            }

            when (policy.decide(action.category, action.toolId, tool.isAvailable())) {
                PolicyDecision.BLOCK -> {
                    val failure = ToolResult(false, "Действие заблокировано настройками автономности.")
                    results += failure
                    observer(event(task, index, actions.size, AgentEvent.State.BLOCKED, action.description, failure.message))
                    return results
                }
                PolicyDecision.REQUIRE_APPROVAL -> {
                    observer(event(task, index, actions.size, AgentEvent.State.WAITING_FOR_APPROVAL, action.description))
                    if (!approval.approve(action)) {
                        val failure = ToolResult(false, "Пользователь не подтвердил действие.")
                        results += failure
                        observer(event(task, index, actions.size, AgentEvent.State.CANCELLED, action.description, failure.message))
                        return results
                    }
                }
                PolicyDecision.ALLOW -> Unit
            }

            var attempt = 0
            var result: ToolResult
            var verified = false
            while (true) {
                observer(event(task, index, actions.size, AgentEvent.State.RUNNING, action.description, if (attempt == 0) null else "Повторная попытка $attempt"))
                result = try {
                    tool.execute(action.input)
                } catch (error: Exception) {
                    ToolResult(false, error.message ?: "Неизвестная ошибка инструмента.")
                }
                verified = result.success && runCatching { tool.verify(action.input, result) }.getOrDefault(false)
                if (verified || !tool.canRetry(action.input) || attempt >= maxRetriesPerStep.coerceIn(0, 10)) break
                attempt++
            }
            results += result
            observer(event(task, index, actions.size, AgentEvent.State.VERIFYING, action.description, result.message))
            if (!verified) {
                observer(event(task, index, actions.size, AgentEvent.State.FAILED, action.description, "Проверка результата не пройдена."))
                return results
            }
            observer(event(task, index, actions.size, AgentEvent.State.SUCCEEDED, action.description, result.message))
        }
        return results
    }

    private fun event(task: AgentTask, index: Int, total: Int, state: AgentEvent.State, description: String, detail: String? = null) =
        AgentEvent(task.id, index + 1, total, state, description, detail)
}
