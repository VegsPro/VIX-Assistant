package com.vegspro.vixassistant.core.agent

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.vegspro.vixassistant.core.accessibility.VixAccessibilityService
import org.json.JSONObject
import java.util.Locale

/** Finds and launches installed launchable apps using fuzzy label matching. */
class AndroidAppsTool(private val context: Context) : AssistantTool {
    override val id = "android.apps"
    override fun isAvailable() = true

    @Suppress("DEPRECATION")
    override fun execute(input: String): ToolResult = runCatching {
        val request = JSONObject(input)
        val pm = context.packageManager
        val apps = if (Build.VERSION.SDK_INT >= 33)
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
        else pm.getInstalledApplications(0)
        when (request.optString("operation")) {
            "list" -> {
                val names = apps.mapNotNull { info ->
                    if (info.packageName == context.packageName || pm.getLaunchIntentForPackage(info.packageName) == null) null
                    else pm.getApplicationLabel(info).toString().trim().takeIf { it.isNotBlank() }
                }.distinct().sortedBy { it.lowercase(Locale.ROOT) }
                ToolResult(true, buildString {
                    append("Найдено ${names.size} запускаемых приложений. ")
                    append("Названия для поиска: ")
                    append(names.take(140).joinToString(", "))
                    if (names.size > 140) append(". Остальные приложения доступны через поиск по названию.")
                })
            }
            "find", "launch" -> {
                val query = request.getString("app").trim()
                val candidates = apps.mapNotNull { info ->
                    if (pm.getLaunchIntentForPackage(info.packageName) == null) null
                    else Candidate(pm.getApplicationLabel(info).toString(), info.packageName)
                }
                val match = bestMatch(query, candidates) ?: error("Не нашёл приложение, похожее на «$query».")
                if (request.optString("operation") == "find") {
                    ToolResult(true, "Нашёл приложение «${match.label}».")
                } else {
                    val intent = pm.getLaunchIntentForPackage(match.packageName)
                        ?: error("У приложения нет доступного экрана запуска.")
                    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    ToolResult(true, "Открываю ${match.label}.")
                }
            }
            "vix" -> {
                val intent = pm.getLaunchIntentForPackage(context.packageName) ?: error("Не удалось открыть VIX.")
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                ToolResult(true, "Возвращаюсь в VIX Assistant.")
            }
            "home" -> {
                context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ToolResult(true, "Возвращаюсь на главный экран Android.")
            }
            "back" -> {
                val service = VixAccessibilityService.instance() ?: error("Для системной команды «Назад» включи службу доступности VIX.")
                require(service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
                ToolResult(true, "Выполнен переход назад.")
            }
            else -> ToolResult(false, "Неизвестная операция приложения.")
        }
    }.getOrElse { ToolResult(false, it.message ?: "Не удалось выполнить действие с приложением.") }

    private data class Candidate(val label: String, val packageName: String)

    private fun bestMatch(query: String, candidates: List<Candidate>): Candidate? {
        val q = normalize(query)
        if (q.isBlank()) return null
        val queryWords = query.lowercase(Locale.ROOT)
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .map(::normalize).filter { it.length >= 2 }
        return candidates.map { candidate ->
            val label = normalize(candidate.label)
            val packageName = normalize(candidate.packageName.substringAfterLast('.'))
            val labelWords = candidate.label.lowercase(Locale.ROOT)
                .split(Regex("[^\\p{L}\\p{N}]+"))
                .map(::normalize).filter { it.isNotBlank() }
            val candidateWords = (labelWords + packageName).distinct()
            val exact = when {
                label == q || packageName == q -> 110
                label.startsWith(q) || packageName.startsWith(q) -> 98
                label.contains(q) || q.contains(label) -> 90
                else -> 0
            }
            val wordScores = queryWords.map { word ->
                candidateWords.maxOfOrNull { target ->
                    when {
                        target == word -> 100
                        target.startsWith(word) || word.startsWith(target) -> 88
                        word.length >= 4 && levenshtein(target, word) <= if (word.length >= 8) 2 else 1 ->
                            78 - levenshtein(target, word) * 8
                        else -> 0
                    }
                } ?: 0
            }
            val tokenScore = if (wordScores.isNotEmpty() && wordScores.all { it >= 70 }) {
                76 + (wordScores.average().toInt() - 76).coerceIn(0, 20)
            } else 0
            val distance = levenshtein(label, q)
            val typoScore = if (q.length >= 4 && distance <= if (q.length >= 9) 2 else 1) 82 - distance * 8 else 0
            candidate to maxOf(exact, tokenScore, typoScore)
        }.maxByOrNull { it.second }?.takeIf { it.second >= 74 }?.first
    }

    private fun normalize(value: String): String {
        val cyrillic = mapOf(
            'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d",
            'е' to "e", 'ё' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i",
            'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n",
            'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t",
            'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch",
            'ш' to "sh", 'щ' to "shch", 'ы' to "y", 'э' to "e", 'ю' to "yu", 'я' to "ya"
        )
        return value.lowercase().map { cyrillic[it] ?: it.toString() }
            .joinToString("").replace(Regex("[^a-z0-9]"), "")
    }

    private fun levenshtein(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            for (j in b.indices) current[j + 1] = minOf(
                current[j] + 1, previous[j + 1] + 1,
                previous[j] + if (a[i] == b[j]) 0 else 1
            )
            previous = current
        }
        return previous[b.length]
    }
}
