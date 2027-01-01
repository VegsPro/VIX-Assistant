package com.vegspro.vixassistant.core.voice

import java.util.Calendar
import java.util.Locale

/** Parses common Russian date/time phrases without guessing missing values. */
object RussianDateTimeParser {
    private val numbers = mapOf(
        "ноль" to 0, "один" to 1, "одна" to 1, "одно" to 1, "два" to 2, "две" to 2,
        "три" to 3, "четыре" to 4, "пять" to 5, "шесть" to 6, "семь" to 7, "восемь" to 8,
        "девять" to 9, "десять" to 10, "одиннадцать" to 11, "двенадцать" to 12,
        "тринадцать" to 13, "четырнадцать" to 14, "пятнадцать" to 15, "шестнадцать" to 16,
        "семнадцать" to 17, "восемнадцать" to 18, "девятнадцать" to 19, "двадцать" to 20,
        "тридцать" to 30, "сорок" to 40, "пятьдесят" to 50
    )

    fun time(text: String): Pair<Int, Int>? {
        val value = text.lowercase(Locale("ru")).replace('ё', 'е')
        Regex("""(?<!\d)(\d{1,2})[:.](\d{2})(?!\d)""").find(value)?.let {
            val h = it.groupValues[1].toIntOrNull() ?: return@let
            val m = it.groupValues[2].toIntOrNull() ?: return@let
            if (h in 0..23 && m in 0..59) return h to m
        }

        // Parse the words immediately following the last time preposition.
        val marker = Regex("""(?:^|\s)(?:в|на|к)\s+""").findAll(value).lastOrNull()
        if (marker != null) {
            val tail = value.substring(marker.range.last + 1)
                .replace(Regex("""\bчас(?:а|ов)?\b"""), " ")
                .replace(Regex("""\bминут(?:а|ы|у)?\b"""), " ")
                .trim()
            val tokens = tail.split(Regex("""\s+""")).filter { it.isNotBlank() }
            if (tokens.isNotEmpty()) {
                val h = number(tokens[0])
                val firstMinutePart = tokens.getOrNull(1)?.let(::number)
                val secondMinutePart = tokens.getOrNull(2)?.let(::number)
                // Spoken compound minutes are commonly split into tens and ones:
                // "семь пятьдесят девять" means 07:59, not 07:50.
                val m = when {
                    firstMinutePart == null -> if (tokens.size == 1) 0 else null
                    firstMinutePart in 20..50 && secondMinutePart != null && secondMinutePart in 1..9 ->
                        firstMinutePart + secondMinutePart
                    else -> firstMinutePart
                }
                if (h != null && m != null && h in 0..23 && m in 0..59) return h to m
            }
        }

        val explicit = Regex("""([а-я]+)\s+час(?:а|ов)?(?:\s+([а-я]+(?:[ -][а-я]+)?)\s+минут(?:у|ы)?)?""").find(value)
        if (explicit != null) {
            val h = number(explicit.groupValues[1]) ?: return null
            val m = explicit.groupValues[2].takeIf { it.isNotBlank() }?.let(::number) ?: 0
            if (h in 0..23 && m in 0..59) return h to m
        }
        return null
    }

    fun dateCalendar(text: String, hour: Int, minute: Int, now: Long = System.currentTimeMillis()): Calendar? {
        val value = text.lowercase(Locale("ru")).replace('ё', 'е')
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        when {
            value.contains("послезавтра") -> cal.add(Calendar.DAY_OF_YEAR, 2)
            value.contains("завтра") -> cal.add(Calendar.DAY_OF_YEAR, 1)
            value.contains("сегодня") -> Unit
            else -> {
                val weekdays = listOf("понедельник", "вторник", "сред", "четверг", "пятниц", "суббот", "воскрес")
                val target = weekdays.indexOfFirst { value.contains(it) }
                if (target >= 0) {
                    val calendarDay = if (target == 6) Calendar.SUNDAY else target + 2
                    var delta = (calendarDay - cal.get(Calendar.DAY_OF_WEEK) + 7) % 7
                    if (delta == 0) delta = 7
                    cal.add(Calendar.DAY_OF_YEAR, delta)
                }
            }
        }
        if (cal.timeInMillis <= now && !value.contains("сегодня")) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal
    }

    private fun number(token: String): Int? {
        val normalized = token.trim().replace('ё', 'е').trim(',', '.', '!', '?', ';', ':')
        normalized.toIntOrNull()?.let { return it }
        numbers[normalized]?.let { return it }
        val parts = normalized.split(Regex("""[ -]"""))
        if (parts.size == 2) {
            val tens = numbers[parts[0]] ?: return null
            val ones = numbers[parts[1]] ?: return null
            if (tens >= 20 && ones in 1..9) return tens + ones
        }
        return null
    }
}
