package com.vegspro.vixassistant.core.voice

/** Matches the configured wake name plus common Russian/English phonetic spellings of VIX. */
object WakePhraseParser {
    fun extractCommand(utterance: String, assistantName: String = "VIX"): String? {
        val normalized = utterance.trim().replace(Regex("""\s+"""), " ")
        if (normalized.isEmpty()) return null
        val match = addressRegex(assistantName).find(normalized) ?: return null
        return normalized.substring(match.range.last + 1)
            .trim().trimStart(',', '.', '!', '?', ':', ';').trim().ifEmpty { null }
    }

    fun isAddressedToVex(utterance: String, assistantName: String = "VIX"): Boolean =
        addressRegex(assistantName).containsMatchIn(utterance.trim())

    private fun addressRegex(name: String): Regex {
        val configured = name.trim().ifBlank { "VIX" }
        val aliases = (listOf(configured, "VIX", "ВИКС", "ВЕКС", "ВИКС АССИСТЕНТ", "ВЕКС АССИСТЕНТ"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .sortedByDescending { it.length }
            .joinToString("|") { Regex.escape(it) }
        return Regex(
            pattern = """(?iu)^(?:эй[,!?.]?\s+|слушай[,!?.]?\s+)?(?:привет[,!?.]?\s+)?(?:$aliases)(?:\s*[,!?.:;]+\s*|\s+|$)"""
        )
    }
}
