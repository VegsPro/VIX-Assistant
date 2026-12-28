package com.vegspro.vixassistant.core.agent

import com.vegspro.vixassistant.core.memory.ConversationMemory
import com.vegspro.vixassistant.core.models.ModelConfigStore
import com.vegspro.vixassistant.core.policy.ActionCategory
import com.vegspro.vixassistant.core.policy.AutonomyPolicy
import com.vegspro.vixassistant.core.policy.AutonomySettings
import com.vegspro.vixassistant.core.policy.AutonomySettingsStore
import com.vegspro.vixassistant.core.tools.LocalCommandExecutor
import com.vegspro.vixassistant.core.tools.LocalCommandTool

class AssistantEngine(
    localExecutor: LocalCommandExecutor,
    private val memory: ConversationMemory,
    private val modelConfig: ModelConfigStore,
    private val autonomyStore: AutonomySettingsStore,
    private val observer: (AgentEvent) -> Unit = {}
) {
    private val registry = ToolRegistry(listOf(LocalCommandTool(localExecutor)))
    private val offlinePlanner = RuleBasedPlanner()
    private val modelPlanner = ModelTaskPlanner()

    fun run(request: String): String {
        memory.append("user", request)
        val localPlan = offlinePlanner.plan(request)
        val plan = if (localPlan.requiresModelReasoning) {
            val configuration = modelConfig.load()
                ?: return rememberAnswer("Для этой задачи нужна выбранная модель. Пока могу выполнять встроенные офлайн-команды.")
            runCatching { modelPlanner.plan(request, configuration, registry.all().map { it.id }) }
                .getOrElse { error -> return rememberAnswer("Не удалось связаться с моделью: " + (error.message ?: "ошибка запроса")) }
        } else localPlan

        if (plan.actions.isEmpty()) return rememberAnswer("Не нашёл безопасный способ выполнить эту задачу доступными инструментами.")
        val enabled = registry.all().filter { autonomyStore.isToolEnabled(it.id) }.map { it.id }.toSet()
        val settings = AutonomySettings(mode = autonomyStore.mode, enabledTools = enabled, requireVerification = true)
        val coordinator = TaskCoordinator(
            registry = registry,
            policy = AutonomyPolicy(settings),
            approval = ActionApproval { action -> action.category in setOf(
                ActionCategory.READ_LOCAL_DATA, ActionCategory.NAVIGATE_OR_OPEN_APP,
                ActionCategory.CREATE_OR_EDIT_LOCAL, ActionCategory.REVERSIBLE_SETTING
            ) },
            observer = observer
        )
        val results = coordinator.run(AgentTask(System.nanoTime().toString(), request), plan)
        return rememberAnswer(results.lastOrNull()?.message ?: "Задача не выполнена.")
    }

    private fun rememberAnswer(answer: String): String { memory.append("assistant", answer); return answer }
}