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

    fun handleCommand(raw: String, executor: LocalCommandExecutor): String? {
        val command = raw.trim()
        val lower = command.lowercase(java.util.Locale("ru"))
        when {
            lower.startsWith("запиши новый сценарий ") || lower.startsWith("создай сценарий ") ->
                return begin(command.substringAfter("сценарий", "").trim())
            lower in listOf("заверши сценарий", "закончи сценарий", "сохрани сценарий", "останови запись сценария") -> return finish()
            lower in listOf("отмени запись сценария", "отмени сценарий") -> {
                val name = recordingName ?: return "Сейчас нет активной записи сценария."
                prefs.edit().remove("recording_name").apply()
                delete(name)
                return "Запись сценария «$name» отменена."
            }
            lower in listOf("покажи сценарии", "список сценариев", "какие сценарии сохранены") ->
                return all().takeIf { it.isNotEmpty() }?.joinToString("\n") { "• ${it.name}: ${it.steps.size} шагов" } ?: "Пока нет сохранённых сценариев."
        }
        if (recordingName != null) {
            val step = if (lower.startsWith("добавь шаг ")) command.substringAfter("добавь шаг ", "") else command
            return append(step)
        }
        val launchPrefix = listOf("запусти сценарий ", "выполни сценарий ", "запусти ")
        val prefix = launchPrefix.firstOrNull { lower.startsWith(it) }
        val name = if (prefix == null) command else command.substring(prefix.length).trim()
        val scenario = all().firstOrNull { it.name.equals(name, true) }
            ?: return if (prefix == null) null else if (all().any { it.name.contains(name, true) }) "Неоднозначное название сценария. Укажи точное имя." else null
        if (scenario.steps.isEmpty()) return "Сценарий «${scenario.name}» пока пустой. Добавь команды в настройках или запиши их голосом."
        val results = mutableListOf<String>()
        scenario.steps.forEachIndexed { index, step ->
            val pause = Regex("""(?:подожди|пауза|ожидай)\s+(\d+)\s*(?:секунд|сек|с)""", RegexOption.IGNORE_CASE).find(step)
            val result = if (pause != null) {
                val seconds = pause.groupValues[1].toIntOrNull()?.coerceIn(1, 15) ?: 1
                Thread.sleep(seconds * 1000L)
                "Пауза ${seconds} сек."
            } else executor.execute(step)
            results += "${index + 1}. $step → $result"
            if (result.startsWith("Пока не умею") || result.startsWith("Не удалось") || result.startsWith("Ошибка")) {
                results += "Цепочка остановлена на шаге ${index + 1}, чтобы не выполнять следующие действия вслепую."
                return results.joinToString("\n")
            }
            if (index < scenario.steps.lastIndex && pause == null) Thread.sleep(350L)
        }
        return "Сценарий «${scenario.name}» выполнен:\n" + results.joinToString("\n")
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
