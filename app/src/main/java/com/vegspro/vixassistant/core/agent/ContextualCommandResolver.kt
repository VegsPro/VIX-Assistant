package com.vegspro.vixassistant.core.agent

import com.vegspro.vixassistant.core.memory.MemoryEntry
import java.util.Locale

/** Resolves a narrow set of short follow-ups only when the recent dialogue makes the reference unambiguous. */
internal object ContextualCommandResolver {
    fun resolve(request: String, history: List<MemoryEntry>, now: Long = System.currentTimeMillis()): String {
        val normalized = request.lowercase(Locale.ROOT).replace(Regex("[!?.,]+$"), "").trim()
        if (normalized !in setOf("открой его", "запусти его", "открой её", "запусти её", "открой это приложение", "запусти это приложение")) {
            return request
        }
        val recent = history.filter { now - it.timestamp in 0..300_000L }.takeLast(8)
        val askedAboutMusicApp = recent.any {
            it.role == "user" && listOf("какое у меня приложение для музыки", "какое приложение для музыки", "моё музыкальное приложение").any(it.text.lowercase(Locale.ROOT)::contains)
        }
        val assistantConfirmedSelection = recent.any {
            it.role == "assistant" && it.text.contains("выбрал", ignoreCase = true) && it.text.contains("музык", ignoreCase = true)
        }
        return if (askedAboutMusicApp && assistantConfirmedSelection) "открой моё музыкальное приложение" else request
    }
}
