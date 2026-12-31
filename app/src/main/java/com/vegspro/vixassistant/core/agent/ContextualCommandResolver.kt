package com.vegspro.vixassistant.core.agent

import com.vegspro.vixassistant.core.memory.MemoryEntry
import java.util.Locale

/** Resolves short follow-ups only when recent dialogue makes the reference unambiguous. */
internal object ContextualCommandResolver {
    fun resolve(request: String, history: List<MemoryEntry>, now: Long = System.currentTimeMillis(), preferredMediaAppLabel: String? = null): String {
        val normalized = request.lowercase(Locale.ROOT).replace(Regex("[!?.,]+$"), "").trim()
        val pronounRequest = normalized in setOf("открой его", "запусти его", "открой её", "запусти её", "открой это приложение", "запусти это приложение")
        val opensAndPlays = (normalized.startsWith("открой ") || normalized.startsWith("запусти ")) &&
            listOf("нажми плей", "нажми play", "нажми воспроизвести").any(normalized::contains)
        if (!pronounRequest && !opensAndPlays) return request

        val recent = history.filter { now - it.timestamp in 0..300_000L }.takeLast(8)
        val askedAboutMusicApp = recent.any {
            it.role == "user" && listOf("какое у меня приложение для музыки", "какое приложение для музыки", "моё музыкальное приложение").any(it.text.lowercase(Locale.ROOT)::contains)
        }
        val selectedReply = recent.lastOrNull {
            it.role == "assistant" && it.text.contains("выбрал", ignoreCase = true) && it.text.contains("музык", ignoreCase = true)
        }?.text
        val selectedName = selectedReply?.substringAfter("выбрал", "")?.trim()?.trimEnd('.', '!', '?', '"', '«', '»')
            ?.takeIf { it.isNotBlank() }
        val explicitlyNamesSelectedApp = selectedName?.split(Regex("\\s+"))?.filter { it.length >= 3 }
            ?.any { normalized.contains(it.lowercase(Locale.ROOT)) } == true
        val explicitlyNamesPreferredApp = preferredMediaAppLabel?.split(Regex("\\s+"))?.filter { it.length >= 3 }
            ?.any { normalized.contains(it.lowercase(Locale.ROOT)) } == true

        return if ((pronounRequest && !preferredMediaAppLabel.isNullOrBlank()) ||
            (opensAndPlays && explicitlyNamesPreferredApp) ||
            (askedAboutMusicApp && selectedReply != null &&
                (pronounRequest || (opensAndPlays && explicitlyNamesSelectedApp)))
        ) "открой моё музыкальное приложение" else request
    }
}
