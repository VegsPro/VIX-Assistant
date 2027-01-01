package com.vegspro.vixassistant.core.voice

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.Calendar

/** Small persistent task list stored locally in the app's files directory. */
class TaskStore(private val context: Context) {
    data class Task(val id: Long, val text: String, val createdAt: Long, val done: Boolean, val dueAt: Long = 0L)

    private val directory = File(context.filesDir, "tasks").apply { mkdirs() }
    private val file = File(directory, "tasks.json")
    private val prefs = context.getSharedPreferences("vix_task_reminders", Context.MODE_PRIVATE)

    @Synchronized
    fun all(): List<Task> = runCatching {
        val raw = file.takeIf { it.isFile }?.readText(Charsets.UTF_8) ?: return emptyList()
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val text = o.optString("text").trim()
            if (text.isBlank()) null else Task(o.optLong("id"), text, o.optLong("createdAt"), o.optBoolean("done"), o.optLong("dueAt", 0L))
        }
    }.getOrDefault(emptyList())

    @Synchronized
    fun add(text: String): String {
        val clean = text.trim().trimEnd('.', '!', '?').take(300)
        require(clean.isNotBlank()) { "Скажи, какую задачу записать." }
        val items = all().toMutableList()
        val task = Task(System.currentTimeMillis(), clean, System.currentTimeMillis(), false)
        items.add(task)
        save(items)
        return "Записал задачу №${items.size}: «${task.text}»."
    }

    @Synchronized
    fun complete(query: String): String {
        val items = all().toMutableList()
        val index = resolve(items, query)
        if (index < 0) return "Не нашёл такую незавершённую задачу. Скажи «покажи задачи», чтобы увидеть список."
        if (items[index].done) return "Эта задача уже отмечена выполненной."
        items[index] = items[index].copy(done = true)
        save(items)
        return "Готово. Зачеркнул задачу: «${items[index].text}»."
    }

    @Synchronized
    fun delete(query: String): String {
        val items = all().toMutableList()
        val index = resolve(items, query, pendingOnly = false)
        if (index < 0) return "Не нашёл такую задачу."
        val removed = items.removeAt(index)
        save(items)
        return "Удалил задачу: «${removed.text}»."
    }

    /** Compact live snapshot injected into the model context on every request. */
    fun contextSnapshot(): String {
        val items = all()
        val pending = items.filterNot { it.done }
        val done = items.filter { it.done }
        return buildString {
            appendLine("СПИСОК ЗАДАЧ VIX (актуальные данные из локального хранилища):")
            appendLine("Невыполнено: ${pending.size}")
            pending.forEachIndexed { i, task -> appendLine("PENDING ${i + 1}. ${task.text} [id=${task.id}] [dueAt=${task.dueAt}]") }
            appendLine("Выполнено: ${done.size}")
            done.takeLast(30).forEach { appendLine("DONE: ${it.text} [id=${it.id}]") }
            append("Правило: отвечай о задачах только по этому списку. Не утверждай, что добавил/завершил задачу, пока TaskStore не подтвердил операцию.")
        }
    }

    fun list(): String {
        val items = all()
        if (items.isEmpty()) return "Список задач пока пуст."
        val pending = items.filterNot { it.done }
        val done = items.filter { it.done }
        return buildString {
            append("Невыполненные (${pending.size}):\n")
            pending.forEachIndexed { i, task -> append("${i + 1}. ${task.text}\n") }
            if (done.isNotEmpty()) {
                append("\nВыполненные (${done.size}):\n")
                done.takeLast(20).forEach { append("✓ ${it.text}\n") }
            }
        }.trim()
    }

    fun todayList(now: Long = System.currentTimeMillis()): String {
        val start = java.util.Calendar.getInstance().apply {
            timeInMillis = now
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }
        val end = (start.clone() as java.util.Calendar).apply { add(java.util.Calendar.DAY_OF_YEAR, 1) }.timeInMillis
        val items = all().filterNot { it.done }.filter { it.dueAt == 0L || it.dueAt in start.timeInMillis until end }
        if (items.isEmpty()) return "На сегодня задач нет."
        return buildString {
            append("План на сегодня ( ${items.size} ):\n")
            items.forEachIndexed { index, task -> append("${index + 1}. ${task.text}\n") }
        }.trim()
    }

    /** Returns a spoken reminder at most once per eight hours while unfinished tasks exist. */
    @Synchronized
    fun reminderIfDue(now: Long = System.currentTimeMillis()): String? {
        val pending = all().filterNot { it.done }
        if (pending.isEmpty()) return null
        val last = prefs.getLong("last_reminder_at", 0L)
        if (now - last < REMINDER_INTERVAL_MS) return null
        prefs.edit().putLong("last_reminder_at", now).apply()
        val visible = pending.take(5)
        return buildString {
            append("У тебя ${pending.size} невыполненных задач. ")
            append("Вот что осталось: ")
            append(visible.mapIndexed { i, task -> "${i + 1}: ${task.text}" }.joinToString("; "))
            if (pending.size > visible.size) append("; и ещё ${pending.size - visible.size}.")
            else append(".")
            append(" Скажи «покажи задачи», чтобы открыть полный список, или назови задачу, которую нужно отметить выполненной.")
        }
    }

    fun handleCommand(raw: String): String? {
        val command = raw.trim()
        val lower = command.lowercase(Locale("ru"))
        if (lower in listOf("покажи дела на сегодня", "что у меня сегодня", "какие дела сегодня", "список дел на сегодня", "покажи задачи на сегодня", "что запланировано на сегодня")) return todayList()
        val datedAdd = Regex("""^(?:запиши|добавь|создай|поставь)\s+(?:мне\s+)?задач[ауи]?\s+(.+?)\s+на\s+(сегодня|завтра|послезавтра)$""", RegexOption.IGNORE_CASE).find(command)
        if (datedAdd != null) {
            val due = java.util.Calendar.getInstance().apply {
                when (datedAdd.groupValues[2].lowercase(Locale.ROOT)) {
                    "завтра" -> add(Calendar.DAY_OF_YEAR, 1)
                    "послезавтра" -> add(Calendar.DAY_OF_YEAR, 2)
                }
                set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59); set(Calendar.MILLISECOND, 999)
            }.timeInMillis
            val clean = datedAdd.groupValues[1].trim()
            require(clean.isNotBlank()) { "Скажи, какую задачу записать." }
            val items = all().toMutableList()
            items.add(Task(System.currentTimeMillis(), clean.take(300), System.currentTimeMillis(), false, due))
            save(items)
            return "Записал задачу на ${datedAdd.groupValues[2]}: «$clean»."
        }
        if (lower in listOf("покажи задачи", "список задач", "какие у меня задачи", "мои задачи", "что у меня по задачам", "посмотри задачи", "посмотри мои задачи", "какие задачи остались", "что осталось сделать", "что мне надо сделать", "что нужно выполнить", "какие дела", "список дел")) return list()
        if (Regex("""^(?:покажи|посмотри|перечисли|прочитай|напомни|проверь).{0,50}(?:задач|дел)""", RegexOption.IGNORE_CASE).containsMatchIn(command)) return list()
        val add = Regex("""^(?:запиши|добавь|создай|поставь)\s+(?:мне\s+)?задач[ауи]?\s*[:,-]?\s*(.+)$""", RegexOption.IGNORE_CASE).find(command)
            ?: Regex("""^(?:запиши|добавь|сохрани)\s+(?:мне\s+)?(?:в\s+)?(?:список\s+)?задач[ауи]?\s*[:,-]?\s*(.+)$""", RegexOption.IGNORE_CASE).find(command)
            ?: Regex("""^(?:запомни|не забудь|мне нужно не забыть|мне надо не забыть)\s*(?:что\s+)?(.+)$""", RegexOption.IGNORE_CASE).find(command)
        if (add != null) return add(add.groupValues[1])
        if (lower in listOf("запиши задачу", "добавь задачу", "создай задачу")) return "Какую задачу записать?"
        val completeMatch = Regex("""^(?:зачеркни|отметь|выполни|закрой)\s+(?:задачу\s+)?(.+?)(?:\s+(?:как\s+)?выполненн(?:ой|ым|ая|ено|ена)?)?$""", RegexOption.IGNORE_CASE).find(command)
        if (completeMatch != null && (lower.startsWith("зачеркни ") || lower.startsWith("отметь задачу ") || lower.startsWith("выполни задачу ") || lower.startsWith("закрой задачу "))) return complete(completeMatch.groupValues[1])
        val delete = Regex("""^(?:удали|убери)\s+задачу\s+(.+)$""", RegexOption.IGNORE_CASE).find(command)
        if (delete != null) return delete(delete.groupValues[1])
        return null
    }

    private fun resolve(items: List<Task>, query: String, pendingOnly: Boolean = true): Int {
        val q = query.trim().trim('"', '\'').trim().lowercase(Locale.ROOT)
        val candidates = items.indices.filter { !pendingOnly || !items[it].done }
        val number = q.removePrefix("номер ").toIntOrNull()
        if (number != null) return candidates.getOrNull(number - 1) ?: -1
        return candidates.firstOrNull { items[it].text.lowercase(Locale.ROOT).contains(q) || q.contains(items[it].text.lowercase(Locale.ROOT)) } ?: -1
    }

    private fun save(items: List<Task>) {
        val array = JSONArray()
        items.forEach { task ->
            array.put(JSONObject().put("id", task.id).put("text", task.text).put("createdAt", task.createdAt).put("done", task.done))
        }
        val temp = File(directory, "tasks.json.tmp")
        temp.writeText(array.toString(2), Charsets.UTF_8)
        if (file.exists()) file.delete()
        check(temp.renameTo(file)) { "Не удалось сохранить файл задач." }
    }

    companion object { private const val REMINDER_INTERVAL_MS = 8L * 60L * 60L * 1000L }
}
