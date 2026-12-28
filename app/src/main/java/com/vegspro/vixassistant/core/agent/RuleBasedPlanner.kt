package com.vegspro.vixassistant.core.agent

import com.vegspro.vixassistant.core.policy.ActionCategory

/** Offline fallback planner for every command currently supported by LocalCommandExecutor. */
class RuleBasedPlanner {
    fun plan(request: String): TaskPlan {
        val text = request.trim()
        if (text.isEmpty()) return TaskPlan(emptyList())
        val normalized = text.lowercase()
        val openVerb = normalized.startsWith("открой ") || normalized.startsWith("запусти ")
        val supportedLocal = listOf(
            "фонар", "вспышк", "громче", "тише", "таймер", "который час",
            "сколько времени", "сегодняшн", "какое сегодня", "какая сегодня",
            "дата", "время", "привет", "здравствуй", "доброе утро",
            "добрый день", "без звука", "выключи звук", "включи музыку",
            "запусти музыку", "открой музыку", "открой wi-fi", "открой вайфай",
            "открой bluetooth", "открой блютуз", "открой камеру"
        ).any(normalized::contains)
        if (openVerb || supportedLocal) {
            val category = if (openVerb) ActionCategory.NAVIGATE_OR_OPEN_APP else ActionCategory.REVERSIBLE_SETTING
            return TaskPlan(
                listOf(PlannedAction(
                    toolId = "android.local_command",
                    input = text,
                    category = category,
                    description = "Выполнить локальную команду Android"
                ))
            )
        }
        return TaskPlan(emptyList(), requiresModelReasoning = true)
    }
}
