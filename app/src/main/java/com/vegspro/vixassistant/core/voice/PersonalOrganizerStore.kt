package com.vegspro.vixassistant.core.voice

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Lightweight offline notes and shopping list storage for voice capture. */
class PersonalOrganizerStore(context: Context) {
    data class Note(val id: Long, val title: String, val body: String, val createdAt: Long)
    data class ShoppingItem(val id: Long, val text: String, val done: Boolean)

    private val prefs = context.getSharedPreferences("vix_personal_organizer", Context.MODE_PRIVATE)

    @Synchronized fun notes(): List<Note> = runCatching {
        val a = JSONArray(prefs.getString("notes", "[]"))
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val title = o.optString("title").trim()
            if (title.isBlank()) null else Note(o.optLong("id"), title, o.optString("body"), o.optLong("createdAt"))
        }
    }.getOrDefault(emptyList())

    @Synchronized fun shopping(): List<ShoppingItem> = runCatching {
        val a = JSONArray(prefs.getString("shopping", "[]"))
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val text = o.optString("text").trim()
            if (text.isBlank()) null else ShoppingItem(o.optLong("id"), text, o.optBoolean("done"))
        }
    }.getOrDefault(emptyList())

    fun handleCommand(raw: String): String? {
        val command = raw.trim()
        val lower = command.lowercase(Locale("ru"))
        val noteAdd = Regex("""^(?:запиши|сохрани|создай|добавь) заметку(?:\s+с\s+названием)?\s+(.+)$""", RegexOption.IGNORE_CASE).find(command)
        if (noteAdd != null) {
            val value = noteAdd.groupValues[1].trim().take(2000)
            if (value.isBlank()) return "Что записать в заметку?"
            val title = value.substringBefore(":", value).take(100)
            val body = if (value.contains(":")) value.substringAfter(":").trim() else value
            val items = notes().toMutableList()
            val note = Note(System.currentTimeMillis(), title, body, System.currentTimeMillis())
            items.add(note)
            saveNotes(items)
            return "Сохранил заметку «$title»."
        }
        if (lower in listOf("покажи заметки", "список заметок", "мои заметки")) {
            val items = notes().takeLast(30).reversed()
            if (items.isEmpty()) return "Заметок пока нет."
            return items.mapIndexed { i, n -> "${i + 1}. ${n.title}" + if (n.body.isNotBlank() && n.body != n.title) ": ${n.body.take(180)}" else "" }.joinToString("\n")
        }
        val readNote = Regex("""^(?:прочитай|открой|покажи) заметку\s+(.+)$""", RegexOption.IGNORE_CASE).find(command)
        if (readNote != null) {
            val query = readNote.groupValues[1].trim().trim('"')
            val items = notes().sortedByDescending { it.createdAt }
            val index = query.removePrefix("номер ").toIntOrNull()
            val note = if (index != null) items.getOrNull(index - 1) else items.firstOrNull {
                it.title.contains(query, true) || it.body.contains(query, true)
            }
            return note?.let { "Заметка «${it.title}»:\n${it.body.ifBlank { it.title }}" }
                ?: "Не нашёл заметку «$query»."
        }
        val deleteNote = Regex("""^(?:удали|убери) заметку\s+(.+)$""", RegexOption.IGNORE_CASE).find(command)
        if (deleteNote != null) {
            val query = deleteNote.groupValues[1].trim().trim('"')
            val items = notes()
            val index = query.removePrefix("номер ").toIntOrNull()
            val note = if (index != null) items.sortedByDescending { it.createdAt }.getOrNull(index - 1)
                else items.firstOrNull { it.title.contains(query, true) }
            if (note == null) return "Не нашёл заметку «$query»."
            saveNotes(items.filterNot { it.id == note.id })
            return "Удалил заметку «${note.title}»."
        }
        val editNote = Regex("""^(измени|обнови|дополни) заметку\s+(.+?)\s+(?:на|текст|текстом)\s+(.+)$""", RegexOption.IGNORE_CASE).find(command)
        if (editNote != null) {
            val mode = editNote.groupValues[1].lowercase(Locale.ROOT)
            val query = editNote.groupValues[2].trim().trim('"')
            val replacement = editNote.groupValues[3].trim().take(2000)
            val items = notes().toMutableList()
            val index = query.removePrefix("номер ").toIntOrNull()
            val noteIndex = if (index != null) {
                val newest = items.indices.sortedByDescending { items[it].createdAt }
                newest.getOrNull(index - 1)
            } else items.indexOfFirst { it.title.contains(query, true) }.takeIf { it >= 0 }
            if (noteIndex == null) return "Не нашёл заметку «$query»."
            val note = items[noteIndex]
            val body = if (mode == "дополни") listOf(note.body, replacement).filter { it.isNotBlank() }.joinToString("\n") else replacement
            items[noteIndex] = note.copy(body = body, createdAt = System.currentTimeMillis())
            saveNotes(items)
            return if (mode == "дополни") "Дополнил заметку «${note.title}»." else "Обновил текст заметки «${note.title}»."
        }
        val shoppingAdd = Regex("""^(?:добавь|запиши) (?:в список покупок|в покупки)\s+(.+)$""", RegexOption.IGNORE_CASE).find(command)
        if (shoppingAdd != null) {
            val values = shoppingAdd.groupValues[1].split(Regex("""\s*,\s*|\s+и\s+""")).map { it.trim().trimEnd('.') }.filter { it.isNotBlank() }
            val items = shopping().toMutableList()
            val added = mutableListOf<String>()
            values.forEach { value ->
                if (items.none { !it.done && it.text.equals(value, true) }) {
                    items.add(ShoppingItem(System.currentTimeMillis() + items.size, value.take(120), false))
                    added += value
                }
            }
            if (added.isNotEmpty()) saveShopping(items)
            return if (added.isEmpty()) "Эти товары уже есть в списке покупок." else "Добавил в покупки: ${added.joinToString(", ")}."
        }
        if (lower in listOf("что купить", "покажи покупки", "список покупок", "что в списке покупок")) {
            val items = shopping()
            val pending = items.filterNot { it.done }
            if (items.isEmpty()) return "Список покупок пуст."
            return buildString {
                append("Нужно купить ( ${pending.size} ):\n")
                pending.forEachIndexed { i, item -> append("${i + 1}. ${item.text}\n") }
                val done = items.count { it.done }
                if (done > 0) append("Уже куплено: $done")
            }.trim()
        }
        val bought = Regex("""^(?:отметь|пометь) (.+?) как куплен(?:ный|ное|а|ы)?$""", RegexOption.IGNORE_CASE).find(command)
        if (bought != null) return updateShopping(bought.groupValues[1], true)
        val restore = Regex("""^(?:верни|сними отметку с) (.+?)(?: в список покупок| из покупок)?$""", RegexOption.IGNORE_CASE).find(command)
        if (restore != null && (lower.startsWith("верни ") || lower.startsWith("сними отметку с "))) {
            return updateShopping(restore.groupValues[1], false)
        }
        val remove = Regex("""^(?:удали|убери) (.+?) из списка покупок$""", RegexOption.IGNORE_CASE).find(command)
        if (remove != null) {
            val q = remove.groupValues[1].trim().lowercase(Locale.ROOT)
            val items = shopping()
            val item = items.firstOrNull { it.text.lowercase(Locale.ROOT).contains(q) } ?: return "Не нашёл этот товар в списке."
            saveShopping(items.filterNot { it.id == item.id })
            return "Убрал «${item.text}» из покупок."
        }
        return null
    }

    private fun updateShopping(query: String, done: Boolean): String {
        val q = query.trim().lowercase(Locale.ROOT)
        val items = shopping().toMutableList()
        val index = items.indexOfFirst { it.text.lowercase(Locale.ROOT).contains(q) && it.done != done }
        if (index < 0) return "Не нашёл подходящий товар в списке покупок."
        items[index] = items[index].copy(done = done)
        saveShopping(items)
        return if (done) "Отметил «${items[index].text}» как купленное." else "Вернул «${items[index].text}» в список."
    }

    private fun saveNotes(items: List<Note>) {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("id", it.id).put("title", it.title).put("body", it.body).put("createdAt", it.createdAt)) }
        prefs.edit().putString("notes", a.toString()).apply()
    }

    private fun saveShopping(items: List<ShoppingItem>) {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("id", it.id).put("text", it.text).put("done", it.done)) }
        prefs.edit().putString("shopping", a.toString()).apply()
    }
}
