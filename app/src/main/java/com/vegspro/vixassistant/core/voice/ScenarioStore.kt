package com.vegspro.vixassistant.core.voice

import android.content.Context
import com.vegspro.vixassistant.core.tools.LocalCommandExecutor
import org.json.JSONArray
import org.json.JSONObject

/** User-authored persistent command chains. */
class ScenarioStore(context: Context) {
    data class Scenario(val name: String, val steps: List<String>)
    private val prefs = context.getSharedPreferences("vix_scenarios", Context.MODE_PRIVATE)

    @Synchronized
    fun all(): List<Scenario> = runCatching {
        val array = JSONArray(prefs.getString("items", "[]"))
        (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            val name = item.optString("name").trim()
            val stepsArray = item.optJSONArray("steps") ?: JSONArray()
            val steps = (0 until stepsArray.length()).map { stepsArray.optString(it).trim() }.filter { it.isNotBlank() }
            if (name.isBlank()) null else Scenario(name, steps)
        }
    }.getOrDefault(emptyList())

    val recordingName: String?
        get() = prefs.getString("recording_name", null)?.trim()?.takeIf { it.isNotBlank() }

    @Synchronized
    fun upsert(name: String, steps: List<String>) {
        val cleanName = name.trim().take(64)
        require(cleanName.isNotBlank()) { "Укажи название сценария." }
        val cleanSteps = steps.map { it.trim().take(500) }.filter { it.isNotBlank() }.take(40)
        save(all().filterNot { it.name.equals(cleanName, true) } + Scenario(cleanName, cleanSteps))
    }

    @Synchronized
    fun delete(name: String) = save(all().filterNot { it.name.equals(name, true) })

    @Synchronized
    fun begin(name: String): String {
        val cleanName = name.trim().take(64)
        if (cleanName.isBlank()) return "Назови сценарий: «Запиши новый сценарий утро»."
        upsert(cleanName, emptyList())
        prefs.edit().putString("recording_name", cleanName).apply()
        return "Записываю сценарий «$cleanName». Теперь говори команды по одной. Когда закончишь, скажи «Заверши сценарий»."
    }

    @Synchronized
    fun append(command: String): String {
        val name = recordingName ?: return "Сейчас запись сценария не включена."
        val step = command.trim().take(500)
        if (step.isBlank()) return "Пустой шаг не добавлен."
        val steps = (all().firstOrNull { it.name.equals(name, true) }?.steps.orEmpty() + step).take(40)
        upsert(name, steps)
        return "Добавил шаг ${steps.size}: $step"
    }

    @Synchronized
    fun finish(): String {
        val name = recordingName ?: return "Сейчас нет активной записи сценария."
        prefs.edit().remove("recording_name").apply()
        val count = all().firstOrNull { it.name.equals(name, true) }?.steps?.size ?: 0
        return "Сценарий «$name» сохранён. Шагов: $count. Его можно запустить командой «Запусти сценарий $name»."
    }

    fun handleCommand(raw: String): String? {
        val command = raw.trim()
        val lower = command.lowercase(java.util.Locale("ru"))
        when {
            lower.startsWith("запиши новый сценарий ") || lower.startsWith("создай сценарий ") ->
                return begin(command.substringAfter("сценарий", "").trim().removePrefix(":").trim())
            lower in listOf("заверши сценарий", "закончи сценарий", "сохрани сценарий", "останови запись сценария") -> return finish()
            lower in listOf("отмени запись сценария", "отмени сценарий") -> {
                val name = recordingName ?: return "Сейчас нет активной записи сценария."
                prefs.edit().remove("recording_name").apply()
                delete(name)
                return "Запись сценария «$name» отменена."
            }
            lower in listOf("отмени выполнение сценария", "останови выполнение сценария") -> {
                clearExecution()
                return "Выполнение сценария остановлено."
            }
            lower in listOf("покажи сценарии", "список сценариев", "какие сценарии сохранены") ->
                return all().takeIf { it.isNotEmpty() }?.joinToString("\n") { "• ${it.name}: ${it.steps.size} шагов" } ?: "Пока нет сохранённых сценариев."
        }
        if (recordingName != null) {
            val step = if (lower.startsWith("добавь шаг ")) command.substringAfter("добавь шаг ", "") else command
            return append(step)
        }
        return null
    }

    fun findLaunch(raw: String): Scenario? {
        if (recordingName != null) return null
        val command = raw.trim()
        val lower = command.lowercase(java.util.Locale("ru"))
        val prefixes = listOf("запусти сценарий ", "выполни сценарий ", "запусти ")
        val prefix = prefixes.firstOrNull { lower.startsWith(it) }
        val name = if (prefix == null) command else command.substring(prefix.length).trim()
        return all().firstOrNull { it.name.equals(name, true) }
    }

    @Synchronized
    fun beginOrResumeExecution(name: String): Int {
        val savedName = prefs.getString("execution_name", null)
        if (!savedName.equals(name, true)) {
            prefs.edit().putString("execution_name", name).putInt("execution_index", 0).apply()
            return 0
        }
        return prefs.getInt("execution_index", 0).coerceAtLeast(0)
    }

    @Synchronized
    fun setExecutionIndex(name: String, index: Int) {
        prefs.edit().putString("execution_name", name).putInt("execution_index", index.coerceAtLeast(0)).apply()
    }

    @Synchronized
    fun clearExecution() {
        prefs.edit().remove("execution_name").remove("execution_index").apply()
    }
    private fun save(scenarios: List<Scenario>) {
        val array = JSONArray()
        scenarios.forEach { scenario ->
            val steps = JSONArray()
            scenario.steps.forEach(steps::put)
            array.put(JSONObject().put("name", scenario.name).put("steps", steps))
        }
        prefs.edit().putString("items", array.toString()).apply()
    }
}
