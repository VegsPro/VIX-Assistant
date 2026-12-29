package com.vegspro.vixassistant.core.voice

/** Removes the user-configured spoken assistant name while preserving the command. */
object WakePhraseParser {
    fun extractCommand(utterance: String, assistantName: String = "Векс"): String? {
        val normalized = utterance.trim().replace(Regex("""\s+"""), " ")
        if (normalized.isEmpty()) return null
        val match = addressRegex(assistantName).find(normalized) ?: return null
        return normalized.substring(match.range.last + 1)
            .trim().trimStart(',', '.', '!', '?', ':', ';').trim().ifEmpty { null }
    }

    fun isAddressedToVex(utterance: String, assistantName: String = "Векс"): Boolean =
        addressRegex(assistantName).containsMatchIn(utterance.trim())

    private fun addressRegex(name: String): Regex {
        val safeName = Regex.escape(name.trim().ifBlank { "Векс" })
        return Regex(
            pattern = """(?iu)^(?:эй[,!?.]?\s+|слушай[,!?.]?\s+)?(?:привет[,!?.]?\s+)?$safeName(?:\s*[,!?.:;]+\s*|\s+|$)"""
        )
    }
}
