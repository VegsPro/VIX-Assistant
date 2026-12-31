package com.vegspro.vixassistant.core.voice

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** User-authored persistent command chains. */
class ScenarioStore(context: Context) {
    data class Scenario(val name: String, val steps: List<String>)
    data class ReportStep(val index: Int, val command: String, val status: String, val result: String)
    data class ExecutionReport(val name: String, val status: String, val startedAt: Long, val updatedAt: Long, val steps: List<ReportStep>)
    private val prefs = context.getSharedPreferences("vix_scenarios", Context.MODE_PRIVATE)

    init {
        val current = all().toMutableList()
        val renames = mapOf(
            "тг" to "Открыть Telegram",
            "погода" to "Погода Омск",
            "музыка" to "Включить музыку"
        )
        renames.forEach { (oldName, newName) ->
            val oldScenario = current.firstOrNull { it.name.equals(oldName, true) }
            if (oldScenario != null && current.none { it.name.equals(newName, true) }) {
                val index = current.indexOf(oldScenario)
                current[index] = oldScenario.copy(name = newName)
            }
        }
        val existing = current.map { it.name.lowercase(java.util.Locale.ROOT) }.toMutableSet()
        val starter = listOf(
            Scenario("Открыть Telegram", listOf("Открой Telegram")),
            Scenario("Погода Омск", listOf("Какая погода в Омске?")),
            Scenario("Включить музыку", listOf("Открой [название музыкального приложения]", "Включи воспроизведение")),
            Scenario("Запуск", listOf("Открой VIX")),
            Scenario("Заметка", listOf("Сохрани следующую диктовку как заметку в библиотеку памяти"))
        )
        val missing = starter.filter { existing.add(it.name.lowercase(java.util.Locale.ROOT)) }
        if (current != all() || missing.isNotEmpty()) save(current + missing)
    }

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
    fun beginReport(name: String) {
        val existing = lastExecutionReport()
        if (existing != null && existing.name.equals(name, true) && existing.status in setOf("RUNNING", "WAITING_FOR_PERMISSION")) return
        saveReport(ExecutionReport(name, "RUNNING", System.currentTimeMillis(), System.currentTimeMillis(), emptyList()))
    }

    @Synchronized
    fun recordReportStep(name: String, index: Int, command: String, status: String, result: String) {
        val current = lastExecutionReport()?.takeIf { it.name.equals(name, true) }
            ?: ExecutionReport(name, "RUNNING", System.currentTimeMillis(), System.currentTimeMillis(), emptyList())
        val step = ReportStep(index + 1, command.take(500), status, result.take(1200))
        val updated = current.steps.filterNot { it.index == index + 1 } + step
        saveReport(current.copy(status = if (status == "WAITING_FOR_PERMISSION") "WAITING_FOR_PERMISSION" else "RUNNING", updatedAt = System.currentTimeMillis(), steps = updated.sortedBy { it.index }))
    }

    @Synchronized
    fun finishReport(name: String, status: String) {
        val current = lastExecutionReport()?.takeIf { it.name.equals(name, true) }
            ?: ExecutionReport(name, status, System.currentTimeMillis(), System.currentTimeMillis(), emptyList())
        saveReport(current.copy(status = status, updatedAt = System.currentTimeMillis()))
    }

    @Synchronized
    fun lastExecutionReport(): ExecutionReport? {
        val raw = prefs.getString("last_execution_report", null) ?: return null
        return runCatching {
            val item = JSONObject(raw)
            val stepsJson = item.optJSONArray("steps") ?: JSONArray()
            val steps = (0 until stepsJson.length()).mapNotNull { i ->
                val step = stepsJson.optJSONObject(i) ?: return@mapNotNull null
                ReportStep(step.optInt("index"), step.optString("command"), step.optString("status"), step.optString("result"))
            }
            ExecutionReport(item.optString("name"), item.optString("status"), item.optLong("started_at"), item.optLong("updated_at"), steps)
        }.getOrNull()
    }

    private fun saveReport(report: ExecutionReport) {
        val steps = JSONArray()
        report.steps.forEach { step ->
            steps.put(JSONObject().put("index", step.index).put("command", step.command).put("status", step.status).put("result", step.result))
        }
        prefs.edit().putString("last_execution_report", JSONObject()
            .put("name", report.name).put("status", report.status)
            .put("started_at", report.startedAt).put("updated_at", report.updatedAt)
            .put("steps", steps).toString()).apply()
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
