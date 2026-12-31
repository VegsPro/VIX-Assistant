package com.vegspro.vixassistant.core.agent

import java.text.Normalizer
import java.util.Locale

/**
 * Native Kotlin adaptation of JARVIS DirectMatch's conservative fuzzy matching.
 * It tolerates transliteration, accents, word-order changes and small ASR typos,
 * but reports ambiguity instead of launching an arbitrary app.
 */
object JarvisAppMatcher {
    data class Candidate(val label: String, val packageName: String)
    sealed class Result {
        data class Found(val candidate: Candidate, val score: Int) : Result()
        data class Ambiguous(val candidates: List<Candidate>) : Result()
        data object None : Result()
    }

    private val transliteration = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d",
        'е' to "e", 'ё' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i",
        'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n",
        'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t",
        'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch",
        'ш' to "sh", 'щ' to "shch", 'ы' to "y", 'э' to "e", 'ю' to "yu", 'я' to "ya"
    )

    fun fold(value: String): String {
        val noMarks = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("[\\u0300-\\u036f]"), "")
        return noMarks.map { transliteration[it] ?: it.toString() }
            .joinToString("").replace(Regex("[^a-z0-9]+"), " ").trim()
    }

    fun match(query: String, candidates: List<Candidate>): Result {
        val q = fold(query)
        if (q.isBlank() || candidates.isEmpty()) return Result.None
        val qWords = q.split(' ').filter(String::isNotBlank)
        val ranked = candidates.distinctBy { it.packageName }.map { candidate ->
            val label = fold(candidate.label)
            val pkg = fold(candidate.packageName.substringAfterLast('.'))
            val words = (label.split(' ') + pkg.split(' ')).filter(String::isNotBlank).distinct()
            val exact = when {
                label == q || pkg == q -> 120
                label.startsWith(q) || pkg.startsWith(q) -> 105
                label.contains(q) -> 96
                else -> 0
            }
            val tokenScores = qWords.map { word ->
                words.maxOfOrNull { target ->
                    when {
                        target == word -> 100
                        target.startsWith(word) || word.startsWith(target) -> 88
                        word.length >= 3 && distance(target, word) <= if (word.length >= 8) 2 else 1 ->
                            82 - distance(target, word) * 8
                        else -> 0
                    }
                } ?: 0
            }
            val allTokens = if (tokenScores.isNotEmpty() && tokenScores.all { it >= 74 }) {
                78 + (tokenScores.average().toInt() - 78).coerceIn(0, 20)
            } else 0
            val wholeDistance = distance(label.replace(" ", ""), q.replace(" ", ""))
            val typo = if (q.length >= 4 && wholeDistance <= if (q.length >= 9) 2 else 1)
                84 - wholeDistance * 8 else 0
            candidate to maxOf(exact, allTokens, typo)
        }.sortedByDescending { it.second }

        val top = ranked.firstOrNull() ?: return Result.None
        if (top.second < 76) return Result.None
        val tied = ranked.filter { it.second == top.second }
        return if (tied.size > 1) Result.Ambiguous(tied.take(5).map { it.first })
        else Result.Found(top.first, top.second)
    }

    /** Optimal-string-alignment distance also treats adjacent ASR letter swaps as one typo. */
    private fun distance(a: String, b: String): Int {
        var previousPrevious: IntArray? = null
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            for (j in b.indices) {
                current[j + 1] = minOf(
                    current[j] + 1,
                    previous[j + 1] + 1,
                    previous[j] + if (a[i] == b[j]) 0 else 1
                )
                if (i > 0 && j > 0 && a[i] == b[j - 1] && a[i - 1] == b[j]) {
                    val transposed = previousPrevious?.get(j - 1)
                    if (transposed != null) current[j + 1] = minOf(current[j + 1], transposed + 1)
                }
            }
            previousPrevious = previous
            previous = current
        }
        return previous[b.length]
    }
}
