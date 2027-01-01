package com.vegspro.vixassistant.core.voice

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

/** Persistent, OS-scheduled one-shot reminders. Alarms are restored after device reboot. */
class ScheduledReminderStore(private val context: Context) {
    data class Reminder(val id: Long, val text: String, val triggerAt: Long, val repeatDays: Int = 0, val kind: String = "reminder")

    private val prefs = context.getSharedPreferences("vix_scheduled_reminders", Context.MODE_PRIVATE)
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    @Synchronized fun all(): List<Reminder> = runCatching {
        val array = JSONArray(prefs.getString("items", "[]"))
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val text = o.optString("text").trim()
            val id = o.optLong("id")
            val at = o.optLong("triggerAt")
            if (text.isBlank() || id <= 0L || at <= 0L) null else Reminder(id, text, at, o.optInt("repeatDays", 0).coerceIn(0, 7), o.optString("kind", "reminder"))
        }
    }.getOrDefault(emptyList())

    @Synchronized fun add(text: String, triggerAt: Long): String {
        val clean = text.trim().trimEnd('.', '!', '?').take(240)
        require(clean.isNotBlank()) { "Скажи, о чём напомнить." }
        require(triggerAt > System.currentTimeMillis()) { "Время напоминания уже прошло." }
        val reminder = Reminder(System.currentTimeMillis(), clean, triggerAt)
        val items = all() + reminder
        save(items)
        schedule(reminder)
        val time = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(triggerAt))
        return "Поставил напоминание на $time: «$clean». VIX запланировал системное уведомление, даже если приложение закрыто."
    }

    @Synchronized fun addAlarm(text: String, triggerAt: Long): String {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return "Не могу поставить будильник VIX: уведомления отключены. Сначала разреши уведомления для VIX в настройках Android."
        }
        val clean = text.trim().trimEnd('.', '!', '?').take(240).ifBlank { "Пора просыпаться" }
        require(triggerAt > System.currentTimeMillis()) { "Время будильника уже прошло." }
        val alarm = Reminder(System.currentTimeMillis(), clean, triggerAt, kind = "alarm")
        save(all() + alarm)
        schedule(alarm)
        val time = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.LONG, java.text.DateFormat.SHORT).format(java.util.Date(triggerAt))
        return "Установил VIX будильник-уведомление на $time: «$clean». Он прозвучит как уведомление с сигналом будильника. Android может задержать доставку из-за энергосбережения, поэтому для критически важного пробуждения проверь системные часы."
    }

    @Synchronized fun cancel(query: String): String {
        val items = all()
        val q = query.trim().lowercase(Locale.ROOT)
        val match = items.firstOrNull { it.text.lowercase(Locale.ROOT).contains(q) || it.id.toString() == q }
            ?: return "Не нашёл такое активное напоминание."
        alarmManager.cancel(pending(match.id))
        save(items.filterNot { it.id == match.id })
        return "Отменил ${if (match.kind == "alarm") "будильник" else "напоминание"}: «${match.text}»."
    }

    fun handleCommand(raw: String): String? {
        val command = raw.trim()
        val lower = command.lowercase(Locale("ru"))
        if (lower in listOf("покажи напоминания", "список напоминаний", "мои напоминания")) {
            val items = all().sortedBy { it.triggerAt }
            if (items.isEmpty()) return "Активных напоминаний нет."
            return items.joinToString("\n") { r ->
                val time = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(r.triggerAt))
                "• ${if (r.kind == "alarm") "Будильник" else "Напоминание"} $time: ${r.text}" + if (r.repeatDays == 1) " (каждый день)" else if (r.repeatDays == 7) " (каждую неделю)" else ""
            }
        }
        val alarmTomorrow = Regex("""^(?:(?:поставь|поставить|установи|установить|создай|создать)\s+)?будильник(?:\s+на)?\s+завтра\s+в\s+(\d{1,2})(?::(\d{2}))?(?:\s+(.+))?$""", RegexOption.IGNORE_CASE).find(command)
        if (alarmTomorrow != null) {
            val hour = alarmTomorrow.groupValues[1].toIntOrNull() ?: return null
            val minute = alarmTomorrow.groupValues[2].takeIf { it.isNotBlank() }?.toIntOrNull() ?: 0
            if (hour !in 0..23 || minute !in 0..59) return "Укажи корректное время будильника в формате часы:минуты."
            val cal = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            return addAlarm(alarmTomorrow.groupValues[3], cal.timeInMillis)
        }
        if (lower in setOf("отмени будильник", "удали будильник", "отмени будильник на завтра")) {
            val alarm = all().firstOrNull { it.kind == "alarm" } ?: return "Активного будильника VIX нет."
            alarmManager.cancel(pending(alarm.id))
            save(all().filterNot { it.id == alarm.id })
            return "Отменил будильник VIX: «${alarm.text}»."
        }
        val cancel = Regex("""^(?:отмени|удали) напоминание(?: на)? (.+)$""", RegexOption.IGNORE_CASE).find(command)
        if (cancel != null) return cancel(cancel.groupValues[1])
        val naturalTimed = Regex("""^(?:напомни|поставь напоминание|создай напоминание)(?: мне)?\\s+(.+)$""", RegexOption.IGNORE_CASE).find(command)
        if (naturalTimed != null) {
            val phrase = naturalTimed.groupValues[1]
            val parsedTime = RussianDateTimeParser.time(phrase)
            val hasDate = listOf("сегодня", "завтра", "послезавтра", "понедельник", "вторник", "сред", "четверг", "пятниц", "суббот", "воскрес").any(phrase.lowercase(Locale.ROOT)::contains)
            if (parsedTime != null && hasDate) {
                val (hour, minute) = parsedTime
                val target = RussianDateTimeParser.dateCalendar(phrase, hour, minute)?.timeInMillis
                    ?: return "Не смог определить дату напоминания."
                val text = phrase
                    .replace(Regex("""(?i)\\b(?:сегодня|завтра|послезавтра|понедельник|вторник|среду|среда|четверг|пятницу|пятница|субботу|суббота|воскресенье)\\b"""), "")
                    .replace(Regex("""(?i)\\b(?:в|на)\\s+(?:\\d{1,2}[:.]\\d{2}|[а-я]+(?:\\s+(?:час(?:а|ов)?\\s*)?[а-я]+)?(?:\\s+минут(?:у|ы)?)?)"""), "")
                    .trim().trim(',', '.', ' ')
                if (text.isBlank()) return "О чём напомнить?"
                return add(text, target)
            }
        }
        val recurring = Regex("""^(?:напоминай|напомни|поставь напоминание)(?: мне)?\s+(?:каждый день|ежедневно|каждую неделю)\s+в\s+(\d{1,2}):(\d{2})\s+(?:что\s+)?(.+)$""", RegexOption.IGNORE_CASE).find(command)
        if (recurring != null) {
            val hour = recurring.groupValues[1].toIntOrNull() ?: return null
            val minute = recurring.groupValues[2].toIntOrNull() ?: return null
            if (hour !in 0..23 || minute !in 0..59) return "Укажи корректное время в формате часы:минуты."
            val weekly = lower.contains("каждую неделю")
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, if (weekly) 7 else 1)
            }
            val reminder = Reminder(System.currentTimeMillis(), recurring.groupValues[3].trim().take(240), cal.timeInMillis, if (weekly) 7 else 1)
            if (reminder.text.isBlank()) return "Скажи, о чём напоминать."
            save(all() + reminder)
            schedule(reminder)
            val time = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(reminder.triggerAt))
            return "Поставил повторяющееся напоминание на $time: «${reminder.text}». " + if (weekly) "Буду повторять каждую неделю." else "Буду повторять каждый день."
        }
        val prefix = Regex("""^(?:напомни|поставь напоминание|создай напоминание)(?: мне)?(?:\s+через\s+(\d+)\s*(минут(?:у|ы)?|мин|час(?:а|ов)?|ч))?\s*(?:о том, что|что|про)?\s*(.+)$""", RegexOption.IGNORE_CASE).find(command)
        if (prefix != null) {
            val amount = prefix.groupValues[1].toLongOrNull()
            val unit = prefix.groupValues[2].lowercase(Locale.ROOT)
            val text = prefix.groupValues[3].trim().trimStart(':', ',', ' ')
            if (amount != null && text.isNotBlank()) {
                val multiplier = if (unit.startsWith("час") || unit == "ч") 60L * 60_000L else 60_000L
                return add(text, System.currentTimeMillis() + amount.coerceIn(1, 525600) * multiplier)
            }
        }
        val tomorrow = Regex("""^(?:напомни|поставь напоминание)(?: мне)?\s+завтра\s+в\s+(\d{1,2}):(\d{2})\s+(?:что\s+)?(.+)$""", RegexOption.IGNORE_CASE).find(command)
        if (tomorrow != null) {
            val hour = tomorrow.groupValues[1].toIntOrNull() ?: return null
            val minute = tomorrow.groupValues[2].toIntOrNull() ?: return null
            if (hour !in 0..23 || minute !in 0..59) return "Укажи корректное время в формате часы:минуты."
            val cal = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            return add(tomorrow.groupValues[3], cal.timeInMillis)
        }
        val at = Regex("""^(?:напомни|поставь напоминание)(?: мне)?\s+(?:в\s+)?(\d{1,2}):(\d{2})\s+(?:что\s+)?(.+)$""", RegexOption.IGNORE_CASE).find(command)
        if (at != null) {
            val hour = at.groupValues[1].toIntOrNull() ?: return null
            val minute = at.groupValues[2].toIntOrNull() ?: return null
            if (hour !in 0..23 || minute !in 0..59) return "Укажи корректное время в формате часы:минуты."
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
            }
            return add(at.groupValues[3], cal.timeInMillis)
        }
        return null
    }

    @Synchronized fun rescheduleAll() {
        val now = System.currentTimeMillis()
        all().forEach { if (it.triggerAt > now) schedule(it) else deliver(it.id) }
    }

    @Synchronized fun deliver(id: Long) {
        val reminder = all().firstOrNull { it.id == id } ?: return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            val retry = reminder.copy(triggerAt = System.currentTimeMillis() + 10L * 60_000L)
            save(all().map { if (it.id == id) retry else it })
            schedule(retry)
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        val alarmChannel = reminder.kind == "alarm"
        val channelId = if (alarmChannel) ALARM_CHANNEL else CHANNEL
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Напоминания VIX", NotificationManager.IMPORTANCE_HIGH))
            if (alarmChannel) {
                val channel = NotificationChannel(ALARM_CHANNEL, "Будильники VIX", NotificationManager.IMPORTANCE_HIGH)
                channel.setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                )
                channel.enableVibration(true)
                manager.createNotificationChannel(channel)
            }
        }
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(context.applicationInfo.icon)
            .setCategory(if (alarmChannel) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
            .setContentTitle(if (alarmChannel) "Будильник от VIX" else "Напоминание от VIX")
            .setContentText(reminder.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reminder.text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .apply { if (launch != null) setContentIntent(PendingIntent.getActivity(context, id.toInt(), launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)) }
            .build()
        manager.notify(id.toInt(), notification)
        if (reminder.repeatDays > 0) {
            val next = Calendar.getInstance().apply {
                timeInMillis = reminder.triggerAt
                add(Calendar.DAY_OF_YEAR, reminder.repeatDays)
                while (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, reminder.repeatDays)
            }.timeInMillis
            val repeated = reminder.copy(triggerAt = next)
            save(all().map { if (it.id == id) repeated else it })
            schedule(repeated)
        } else {
            save(all().filterNot { it.id == id })
        }
    }

    private fun schedule(reminder: Reminder) {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).putExtra(EXTRA_ID, reminder.id)
        val pi = PendingIntent.getBroadcast(context, reminder.id.toInt(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.triggerAt, pi)
    }

    private fun pending(id: Long) = PendingIntent.getBroadcast(context, id.toInt(), Intent(context, ReminderAlarmReceiver::class.java).putExtra(EXTRA_ID, id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun save(items: List<Reminder>) {
        val array = JSONArray()
        items.forEach { array.put(JSONObject().put("id", it.id).put("text", it.text).put("triggerAt", it.triggerAt).put("repeatDays", it.repeatDays).put("kind", it.kind)) }
        prefs.edit().putString("items", array.toString()).apply()
    }

    companion object {
        const val EXTRA_ID = "vix.reminder.id"
        const val CHANNEL = "vix_reminders"
        const val ALARM_CHANNEL = "vix_alarm_alerts"
    }
}

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(ScheduledReminderStore.EXTRA_ID, -1L)
        if (id > 0L) ScheduledReminderStore(context).deliver(id)
    }
}

class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            ScheduledReminderStore(context).rescheduleAll()
            TimerStore(context).rescheduleAll()
        }
    }
}
