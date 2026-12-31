package com.vegspro.vixassistant.core.voice

import java.text.Normalizer
import java.util.Locale

/** Normalizes Russian/English spellings and extracts the command after a custom wake phrase. */
object WakePhraseParser {
    fun extractCommand(utterance: String, assistantName: String = "Викс"): String? {
        val normalized = clean(utterance)
        val match = addressRegex(assistantName).find(normalized) ?: return null
        return normalized.substring(match.range.last + 1)
            .trim().trimStart(',', '.', '!', '?', ':', ';').trim().ifEmpty { null }
    }

    fun isAddressedToVex(utterance: String, assistantName: String = "Викс"): Boolean =
        addressRegex(assistantName).containsMatchIn(clean(utterance))

    fun normalizeForMatch(value: String): String = clean(value)
        .lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun clean(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC)
        .replace('ё', 'е').replace('Ё', 'Е')
        .replace(Regex("""\s+"""), " ").trim()

    private fun addressRegex(name: String): Regex {
        val configured = name.trim().ifBlank { "Викс" }
        val vixAliases = listOf("Викс", "Векс", "Фикс", "Фекс", "Vix", "Vex", "Викс ассистент", "Векс ассистент")
        val useVixAliases = vixAliases.any { normalizeForMatch(it) == normalizeForMatch(configured) }
        val aliases = ((if (useVixAliases) vixAliases else emptyList()) + configured)
            .map { clean(it) }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .sortedByDescending { it.length }
            .joinToString("|") { Regex.escape(it) }
        return Regex(
            pattern = """(?iu)^(?:(?:эй|слушай|ну|а)[,!?.]?\s+)?(?:привет[,!?.]?\s+)?(?:$aliases)(?:\s*[,!?.:;]+\s*|\s+|$)"""
        )
    }
}
