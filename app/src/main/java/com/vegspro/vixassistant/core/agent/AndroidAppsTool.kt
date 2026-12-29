package com.vegspro.vixassistant.core.agent

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.vegspro.vixassistant.core.accessibility.VixAccessibilityService
import org.json.JSONObject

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
                val count = apps.count { it.packageName != context.packageName && pm.getLaunchIntentForPackage(it.packageName) != null }
                ToolResult(true, "Доступно $count установленных приложений. Ищу нужное по названию автоматически.")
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
        return candidates.map { candidate ->
            val label = normalize(candidate.label)
            val packageName = normalize(candidate.packageName.substringAfterLast('.'))
            val score = when {
                label == q || packageName == q -> 100
                label.startsWith(q) || q.startsWith(label) -> 90
                label.contains(q) || q.contains(label) -> 82
                else -> {
                    val tokenScore = candidate.label.lowercase().split(Regex("[^\\\\p{L}\\\\p{N}]+"))
                        .maxOfOrNull { token ->
                            val t = normalize(token)
                            if (t.isBlank()) 0 else if (t.startsWith(q) || q.startsWith(t)) 76
                            else 68 - levenshtein(t, q).coerceAtMost(12) * 5
                        } ?: 0
                    val distance = levenshtein(label, q)
                    maxOf(tokenScore, 68 - distance.coerceAtMost(14) * 4)
                }
            }
            candidate to score
        }.maxByOrNull { it.second }?.takeIf { it.second >= 48 }?.first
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
