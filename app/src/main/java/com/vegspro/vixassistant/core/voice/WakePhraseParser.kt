package com.vegspro.vixassistant.core.voice

/**
 * Removes a spoken VIX address while preserving a command said in the same utterance.
 * Examples: "Привет, Векс" -> empty, "Векс, включи музыку" -> "включи музыку".
 */
object WakePhraseParser {
    private val prefix = Regex(
        pattern = """(?iu)^(?:эй\\s+|слушай\\s+)?(?:привет\\s+)?векс(?:\\s*[,!.?]\\s*|\\s+|$)"""
    )

    fun extractCommand(utterance: String): String? {
        val normalized = utterance.trim().replace(Regex("""\\s+"""), " ")
        if (normalized.isEmpty()) return null
        val match = prefix.find(normalized) ?: return null
        return normalized.substring(match.range.last + 1).trim()
            .trimStart(',', '.', '!', '?', ':', ';')
            .trim()
            .ifEmpty { null }
    }

    fun isAddressedToVex(utterance: String): Boolean = prefix.containsMatchIn(utterance.trim())
}
