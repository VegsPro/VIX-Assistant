package com.vegspro.vixassistant.core.agent

import com.vegspro.vixassistant.core.policy.ActionCategory

/**
 * Safe offline fallback planner. Unknown requests are marked for a model planner
 * instead of being silently treated as successfully completed.
 */
class RuleBasedPlanner {
    fun plan(request: String): TaskPlan {
        val text = request.trim()
        if (text.isEmpty()) return TaskPlan(emptyList())
        val normalized = text.lowercase()
        val openVerb = normalized.startsWith("открой ") || normalized.startsWith("запусти ")
        if (openVerb) {
            return TaskPlan(
                listOf(
                    PlannedAction(
                        toolId = "android.local_command",
                        input = text,
                        category = ActionCategory.NAVIGATE_OR_OPEN_APP,
                        description = "Открыть приложение или системный экран"
                    )
                )
            )
        }
        val safeLocalCommand = listOf("фонар", "вспышк", "громче", "тише", "таймер", "который час", "сколько времени", "сегодняшн")
            .any(normalized::contains)
        if (safeLocalCommand) {
            val category = if (normalized.contains("таймер")) ActionCategory.REVERSIBLE_SETTING else ActionCategory.REVERSIBLE_SETTING
            return TaskPlan(
                listOf(
                    PlannedAction("android.local_command", text, category, "Выполнить локальную команду Android")
                )
            )
        }
        return TaskPlan(emptyList(), requiresModelReasoning = true)
    }
}
