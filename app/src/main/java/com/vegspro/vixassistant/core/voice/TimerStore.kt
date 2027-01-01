package com.vegspro.vixassistant.core.voice

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Persistent multi-timer store. AlarmManager wakes the device when a timer expires. */
class TimerStore(private val context: Context) {
    data class Timer(val id: Long, val label: String, val remainingMs: Long, val deadline: Long, val paused: Boolean)

    private val prefs = context.getSharedPreferences("vix_timers", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)

    @Synchronized fun all(): List<Timer> = runCatching {
        val array = JSONArray(prefs.getString("items", "[]"))
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optLong("id")
            val deadline = o.optLong("deadline")
            val remaining = o.optLong("remaining")
            if (id <= 0L || (deadline <= 0L && remaining <= 0L)) null
            else Timer(id, o.optString("label", "Таймер"), remaining, deadline, o.optBoolean("paused"))
        }
    }.getOrDefault(emptyList())

    @Synchronized fun add(durationMs: Long, label: String = "Таймер"): String {
        require(durationMs in 1_000L..(7L * 24 * 60 * 60_000)) { "Длительность таймера должна быть от 1 секунды до 7 дней." }
        val timer = Timer(System.currentTimeMillis(), label.ifBlank { "Таймер" }.take(80), 0L, System.currentTimeMillis() + durationMs, false)
        save(all() + timer)
        schedule(timer)
        return "Запустил таймер «${timer.label}» на ${format(durationMs)}."
    }

    @Synchronized fun pause(query: String? = null): String {
        val timer = find(query) ?: return "Нет активного таймера, который можно поставить на паузу."
        if (timer.paused) return "Таймер «${timer.label}» уже на паузе."
        val left = (timer.deadline - System.currentTimeMillis()).coerceAtLeast(0L)
        alarms.cancel(pending(timer.id))
        save(all().map { if (it.id == timer.id) it.copy(remainingMs = left, deadline = 0L, paused = true) else it })
        return "Поставил таймер «${timer.label}» на паузу. Осталось ${format(left)}."
    }

    @Synchronized fun resume(query: String? = null): String {
        val timer = find(query) ?: return "Не нашёл таймер для продолжения."
        if (!timer.paused) return "Таймер «${timer.label}» уже запущен."
        val updated = timer.copy(remainingMs = 0L, deadline = System.currentTimeMillis() + timer.remainingMs, paused = false)
        save(all().map { if (it.id == timer.id) updated else it })
        schedule(updated)
        return "Продолжил таймер «${timer.label}». Осталось ${format(timer.remainingMs)}."
    }

    @Synchronized fun cancel(query: String? = null): String {
        val timer = find(query) ?: return "Активных таймеров не найдено."
        alarms.cancel(pending(timer.id))
        save(all().filterNot { it.id == timer.id })
        return "Отменил таймер «${timer.label}»."
    }

    fun handleCommand(raw: String): String? {
        val command = raw.trim()
        val lower = command.lowercase(Locale("ru"))
        if (lower in setOf("покажи таймеры", "список таймеров", "мои таймеры", "сколько осталось")) {
            val items = all()
            return if (items.isEmpty()) "Активных таймеров нет." else items.joinToString("\n") {
                "• ${it.label}: ${if (it.paused) "пауза, " else ""}${format(if (it.paused) it.remainingMs else (it.deadline - System.currentTimeMillis()).coerceAtLeast(0L))}"
            }
        }
        if (lower in setOf("пауза", "пауза таймера", "поставь таймер на паузу", "приостанови таймер", "приостановить таймер")) return pause()
        if (lower in setOf("продолжи таймер", "возобнови таймер", "сними таймер с паузы", "продолжить таймер")) return resume()
        if (lower in setOf("отмени таймер", "останови таймер", "удали таймер", "отменить таймер")) return cancel()
        val start = Regex("""^(?:(?:поставь|запусти|создай|установи)\s+)?таймер(?:\s+на)?\s+(.+)$""", RegexOption.IGNORE_CASE).find(command)
        if (start != null) {
            val parsed = parseDuration(start.groupValues[1]) ?: return "Не понял длительность. Например: «Поставь таймер на 10 минут»."
            return add(parsed)
        }
        return null
    }

    @Synchronized fun rescheduleAll() {
        all().forEach { if (!it.paused && it.deadline > System.currentTimeMillis()) schedule(it) else if (!it.paused) deliver(it.id) }
    }

    @Synchronized fun deliver(id: Long) {
        val timer = all().firstOrNull { it.id == id } ?: return
        if (timer.paused || timer.deadline > System.currentTimeMillis()) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, "Таймеры VIX", NotificationManager.IMPORTANCE_HIGH)
            channel.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            channel.enableVibration(true)
            manager.createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(context.applicationInfo.icon)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentTitle("Таймер VIX завершён")
            .setContentText(timer.label)
            .setStyle(NotificationCompat.BigTextStyle().bigText("Время вышло: ${timer.label}"))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setAutoCancel(true)
            .build()
        manager.notify(timer.id.toInt(), notification)
        save(all().filterNot { it.id == id })
        com.vegspro.vixassistant.VixIslandOverlay.showTimer(context)
    }

    private fun find(query: String?): Timer? {
        val items = all()
        if (query.isNullOrBlank()) return items.firstOrNull { !it.paused } ?: items.firstOrNull()
        return items.firstOrNull { it.label.contains(query, true) || it.id.toString() == query.trim() }
    }

    private fun schedule(timer: Timer) {
        val intent = Intent(context, TimerAlarmReceiver::class.java).putExtra(EXTRA_ID, timer.id)
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timer.deadline, PendingIntent.getBroadcast(context, timer.id.toInt(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    }

    private fun pending(id: Long) = PendingIntent.getBroadcast(context, id.toInt(), Intent(context, TimerAlarmReceiver::class.java).putExtra(EXTRA_ID, id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun save(items: List<Timer>) {
        val array = JSONArray()
        items.forEach { array.put(JSONObject().put("id", it.id).put("label", it.label).put("remaining", it.remainingMs).put("deadline", it.deadline).put("paused", it.paused)) }
        prefs.edit().putString("items", array.toString()).apply()
    }

    private fun format(ms: Long): String {
        val total = (ms.coerceAtLeast(0L) + 999) / 1000
        val h = total / 3600; val m = (total % 3600) / 60; val s = total % 60
        return when { h > 0 -> "${h} ч ${m} мин ${s} сек"; m > 0 -> "${m} мин ${s} сек"; else -> "${s} сек" }
    }

    private fun parseDuration(value: String): Long? {
        val regex = Regex("""(\d+)\s*(дн(?:ей|я)?|д|час(?:а|ов)?|ч|минут(?:а|ы)?|мин|секунд(?:а|ы)?|сек|с)""", RegexOption.IGNORE_CASE)
        val matches = regex.findAll(value.lowercase(Locale("ru"))).toList()
        if (matches.isEmpty() || value.replace(regex, "").replace(Regex("[,и+ ]"), "").isNotEmpty()) return null
        var total = 0L
        for (m in matches) {
            val n = m.groupValues[1].toLongOrNull() ?: return null
            val unit = m.groupValues[2]
            val factor = when { unit.startsWith("д") -> 86_400_000L; unit.startsWith("ч") -> 3_600_000L; unit.startsWith("мин") -> 60_000L; else -> 1_000L }
            total = (total + n.coerceAtMost(604800) * factor).coerceAtMost(7L * 24 * 60 * 60_000)
        }
        return total.takeIf { it > 0L }
    }

    companion object { const val EXTRA_ID = "vix.timer.id"; const val CHANNEL = "vix_timer_alerts" }
}

class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(TimerStore.EXTRA_ID, -1L)
        if (id > 0L) TimerStore(context).deliver(id)
    }
}
