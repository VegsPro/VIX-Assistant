package com.vegspro.vixassistant.core.tools

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.hardware.camera2.CameraManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import com.vegspro.vixassistant.core.notifications.NotificationHistoryStore
import com.vegspro.vixassistant.core.notifications.PreferredMediaAppStore
import com.vegspro.vixassistant.core.notifications.VixNotificationListenerService
import com.vegspro.vixassistant.core.voice.ScheduledReminderStore
import com.vegspro.vixassistant.core.voice.RussianDateTimeParser
import com.vegspro.vixassistant.core.voice.TimerStore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** Deterministic Android actions processed on-device. No internet permission or cloud model. */
class LocalCommandExecutor(private val context: Context) {
    private val preferences = context.getSharedPreferences("vix_local_commands", Context.MODE_PRIVATE)
    private var torchEnabled: Boolean
        get() = preferences.getBoolean("torch_enabled", false)
        set(value) { preferences.edit().putBoolean("torch_enabled", value).apply() }

    fun execute(rawCommand: String): String {
        val originalCommand = rawCommand.trim().replace(Regex("""[!?.,]+$"""), "")
        val command = originalCommand.lowercase(Locale("ru"))
        if (command.isBlank()) return "Я слушаю. Что сделать?"
        if (originalCommand.startsWith("{")) {
            val payload = runCatching { org.json.JSONObject(originalCommand) }.getOrNull()
                ?: return "Не удалось разобрать параметры действия."
            when (payload.optString("operation")) {
                "timer_start" -> {
                    val duration = payload.optLong("duration_ms", 0L)
                    if (duration <= 0L) return "Не удалось определить длительность таймера."
                    val result = TimerStore(context).add(duration, payload.optString("label", "Таймер"))
                    return result
                }
                "timer_pause" -> { val result = TimerStore(context).pause(payload.optString("label").takeIf { it.isNotBlank() }); VixIslandOverlay.showTimer(context); return result }
                "timer_resume" -> { val result = TimerStore(context).resume(payload.optString("label").takeIf { it.isNotBlank() }); VixIslandOverlay.showTimer(context); return result }
                "timer_cancel" -> { val result = TimerStore(context).cancel(payload.optString("label").takeIf { it.isNotBlank() }); VixIslandOverlay.showTimer(context); return result }
                "timer_list" -> return TimerStore(context).all().joinToString("\n") { timer ->
                    val left = if (timer.paused) timer.remainingMs else (timer.deadline - System.currentTimeMillis()).coerceAtLeast(0L)
                    "${timer.label}: ${formatTimerDuration(left)}${if (timer.paused) " (пауза)" else ""}"
                }.ifBlank { "Активных таймеров нет." }
                "find_contact" -> return findContacts(payload.optString("query"))
                "call_contact" -> return callContact(payload.optString("query"))
                "prepare_sms" -> return prepareSms(payload.optString("recipient"), payload.optString("body"))
                "read_messages" -> return readIncomingMessages()
            }
        }
        return when {
            command in listOf("привет", "здравствуй", "доброе утро", "добрый день") -> "Привет! Я Векс. Работаю локально."
            command.contains("который час") || command == "время" || command.contains("сколько времени") ->
                "Сейчас ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())}."
            command.contains("какое сегодня число") || command.contains("какая сегодня дата") || command == "дата" ->
                "Сегодня ${SimpleDateFormat("d MMMM yyyy", Locale("ru")).format(Date())}."
            command.contains("фонар") || command.contains("вспышк") -> setTorch(
                when {
                    command.startsWith("выключи") -> false
                    command.startsWith("включи") -> true
                    else -> !torchEnabled
                }
            )
            command.contains("громче") || command.contains("увеличь громкость") -> changeVolume(AudioManager.ADJUST_RAISE)
            command.contains("тише") || command.contains("уменьши громкость") -> changeVolume(AudioManager.ADJUST_LOWER)
            command.contains("выключи звук") || command.contains("без звука") -> changeVolume(AudioManager.ADJUST_MUTE)
            command.contains("включи звук") || command.contains("восстанови звук") -> changeVolume(AudioManager.ADJUST_UNMUTE)
            command.matches(Regex("""громкость(?: на)?\s*\d{1,3}%?""")) -> setVolume(command)
            command.contains("будильник") || command.startsWith("разбуди меня в ") -> setAlarm(originalCommand)
            command.contains("поставь таймер") || command.contains("таймер на") || command.startsWith("засеки ") || command.startsWith("отсчитай ") -> setTimer(command)
            command.contains("секундомер") -> stopwatch(command)
            command.startsWith("добавь в календарь ") || command.startsWith("создай событие ") || command.startsWith("запиши в календарь ") -> addCalendarEvent(originalCommand)
            command.startsWith("позвони ") || command.startsWith("набери номер ") || command.startsWith("позвони по номеру ") || command.startsWith("позвони контакту ") -> dialNumber(originalCommand)
            command.startsWith("найди контакт ") || command.startsWith("найди человека ") || command.startsWith("поищи контакт ") || command == "найди контакт" -> findContact(originalCommand)
            command.contains("прочитай входящие") || command.contains("прочитай сообщения") || command.contains("есть ли сообщения") || command.contains("новые сообщения") -> readIncomingMessages()
            command.startsWith("отправь sms ") || command.startsWith("напиши sms ") || command.startsWith("отправь смс ") || command.startsWith("напиши смс ") || command.startsWith("отправь сообщение ") || command.startsWith("напиши сообщение ") -> composeSms(originalCommand)
            command.startsWith("напиши письмо на ") || command.startsWith("создай письмо на ") -> composeEmail(originalCommand)
            command.startsWith("построй маршрут до ") || command.startsWith("проложи маршрут до ") || command.startsWith("найди адрес ") || command.startsWith("навигация до ") -> openNavigation(originalCommand)
            command.contains("открой настройки") || command == "настройки" -> openSystem(Settings.ACTION_SETTINGS, "Открываю настройки.")
            command.contains("открой wi-fi") || command.contains("открой вайфай") -> openSystem(Settings.ACTION_WIFI_SETTINGS, "Открываю настройки Wi-Fi.")
            command.contains("открой bluetooth") || command.contains("открой блютуз") -> openSystem(Settings.ACTION_BLUETOOTH_SETTINGS, "Открываю Bluetooth.")
            command.contains("режим полёта") || command.contains("режим полета") || command.contains("авиарежим") -> openSystem(Settings.ACTION_AIRPLANE_MODE_SETTINGS, "Открываю настройки режима полёта. Изменение нужно подтвердить в системе.")
            command.contains("заблокируй телефон") || command.contains("заблокируй экран") || command == "блокировка экрана" -> lockScreen()
            command.contains("сколько батареи") || command.contains("уровень батареи") || command.contains("заряд батареи") || command == "батарея" -> batteryStatus()
            command.contains("открой youtube") || command == "youtube" || command.contains("открой ютуб") -> openYouTube()
            command.startsWith("найди песню ") || command.startsWith("найди трек ") || command.startsWith("поищи песню ") || command.startsWith("найди видео ") -> searchMedia(originalCommand)
            command.contains("открой камеру") || command == "камера" -> openSystem(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA, "Открываю камеру.")
            command.contains("открой видеокамеру") || command.contains("запусти видеокамеру") -> openSystem(MediaStore.INTENT_ACTION_VIDEO_CAMERA, "Открываю видеокамеру.")
            command.contains("включи музыку") || command.contains("запусти музыку") || command.contains("открой музыку") || command.contains("музыкальное приложение") -> openMusic()
            command.startsWith("открой ") || command.startsWith("запусти ") -> openApp(command.substringAfter(' ').trim())
            else -> "Не удалось выполнить это действие локально. Попробую понять запрос через выбранную языковую модель."
        }
    }

    private fun setTorch(enabled: Boolean): String {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return "Требуется разрешение: camera"
        }
        return try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return "На этом телефоне нет доступной вспышки."
            if (torchEnabled == enabled) return if (enabled) "Фонарик уже включён." else "Фонарик уже выключен."
            manager.setTorchMode(id, enabled)
            torchEnabled = enabled
            if (enabled) "Фонарик включён." else "Фонарик выключен."
        } catch (e: Exception) {
            "Не удалось переключить фонарик. Возможно, нет разрешения камеры."
        }
    }

    private fun setVolume(command: String): String {
        val percent = Regex("""\d{1,3}""").find(command)?.value?.toIntOrNull()
            ?: return "Скажи уровень громкости от 0 до 100 процентов."
        if (percent !in 0..100) return "Громкость должна быть от 0 до 100 процентов."
        return try {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val level = (maximum * percent / 100.0).toInt().coerceIn(0, maximum)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, AudioManager.FLAG_SHOW_UI)
            "Установил громкость мультимедиа на $percent%."
        } catch (e: Exception) { "Не удалось установить громкость." }
    }

    private fun changeVolume(direction: Int): String = try {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        when (direction) {
            AudioManager.ADJUST_RAISE -> "Делаю громче."
            AudioManager.ADJUST_LOWER -> "Делаю тише."
            AudioManager.ADJUST_MUTE -> "Выключаю звук мультимедиа."
            AudioManager.ADJUST_UNMUTE -> "Включаю звук мультимедиа."
            else -> "Изменяю громкость мультимедиа."
        }
    } catch (e: Exception) { "Не удалось изменить громкость." }

    private fun stopwatch(command: String): String {
        val currentBoot = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) }.getOrDefault(-1)
        val savedBoot = preferences.getInt("stopwatch_boot_count", -1)
        if (currentBoot >= 0 && savedBoot >= 0 && currentBoot != savedBoot) {
            preferences.edit().putBoolean("stopwatch_running", false).putLong("stopwatch_elapsed", 0L).putLong("stopwatch_started", 0L).apply()
        }
        val running = preferences.getBoolean("stopwatch_running", false)
        val accumulated = preferences.getLong("stopwatch_elapsed", 0L)
        val started = preferences.getLong("stopwatch_started", 0L)
        val normalized = command.lowercase(Locale("ru"))
        return when {
            normalized.contains("сброс") || normalized.contains("обнули") -> {
                preferences.edit().putBoolean("stopwatch_running", false).putLong("stopwatch_elapsed", 0L).putLong("stopwatch_started", 0L).apply()
                "Секундомер сброшен."
            }
            normalized.contains("останов") || normalized.contains("стоп") || normalized.contains("пауза") -> {
                if (!running) return "Секундомер уже остановлен. " + formatStopwatch(accumulated)
                val elapsed = accumulated + (SystemClock.elapsedRealtime() - started).coerceAtLeast(0L)
                preferences.edit().putBoolean("stopwatch_running", false).putLong("stopwatch_elapsed", elapsed).putLong("stopwatch_started", 0L).apply()
                "Секундомер остановлен. " + formatStopwatch(elapsed)
            }
            normalized.contains("сколько") || normalized.contains("покажи") || normalized.contains("время") -> {
                val elapsed = if (running) accumulated + (SystemClock.elapsedRealtime() - started).coerceAtLeast(0L) else accumulated
                (if (running) "Секундомер идёт. " else "Секундомер остановлен. ") + formatStopwatch(elapsed)
            }
            else -> {
                if (running) "Секундомер уже запущен. " + formatStopwatch(accumulated + (SystemClock.elapsedRealtime() - started).coerceAtLeast(0L))
                else {
                    preferences.edit().putBoolean("stopwatch_running", true).putLong("stopwatch_started", SystemClock.elapsedRealtime()).putInt("stopwatch_boot_count", currentBoot).apply()
                    "Секундомер запущен."
                }
            }
        }
    }

    private fun formatStopwatch(milliseconds: Long): String {
        val totalSeconds = milliseconds / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        val tenths = (milliseconds % 1000L) / 100L
        return if (hours > 0) String.format(Locale.ROOT, "%d:%02d:%02d.%d", hours, minutes, seconds, tenths)
        else String.format(Locale.ROOT, "%02d:%02d.%d", minutes, seconds, tenths)
    }

    private fun setAlarm(command: String): String {
        val parsed = RussianDateTimeParser.time(command)
            ?: return "Не смог разобрать время. Например: «Поставь будильник сегодня в семь пятьдесят девять»."
        val (hour, minute) = parsed
        if (hour !in 0..23 || minute !in 0..59) return "Укажи время от 00:00 до 23:59."
        val target = RussianDateTimeParser.dateCalendar(command, hour, minute)?.timeInMillis
            ?: return "Не смог определить дату будильника."
        val label = command.substringAfter("будильник", "").trim()
            .replace(Regex("""(?i)^(?:на|в)\s*"""), "")
            .replace(Regex("""(?i)\b(?:сегодня|завтра|послезавтра|понедельник|вторник|среду|среда|четверг|пятницу|пятница|субботу|суббота|воскресенье)\b"""), "")
            .trim().ifBlank { "Пора просыпаться" }
        return try {
            ScheduledReminderStore(context).addAlarm(label, target)
        } catch (e: Exception) {
            "Не удалось поставить будильник: ${e.message ?: "ошибка Android"}"
        }
    }

    private fun setTimer(command: String): String {
        val parts = Regex("""(\d+)\s*(час(?:а|ов)?|ч|минут(?:а|у|ы)?|мин|секунд(?:а|у|ы)?|сек|с)""").findAll(command).toList()
        if (parts.isEmpty()) return "Скажи длительность, например: «Поставь таймер на 10 минут»."
        val seconds = parts.sumOf { match ->
            val amount = match.groupValues[1].toLongOrNull() ?: 0L
            val unit = match.groupValues[2]
            val multiplier = when {
                unit.startsWith("час") || unit == "ч" -> 3600L
                unit.startsWith("мин") -> 60L
                else -> 1L
            }
            amount * multiplier
        }
        if (seconds !in 1L..86400L) return "Таймер поддерживает длительность от 1 секунды до 24 часов."
        return try {
            TimerStore(context).add(seconds * 1000L, "Таймер VIX")
        } catch (e: Exception) {
            "Не удалось запустить таймер: ${e.message ?: "ошибка Android"}"
        }
    }

    private fun openNavigation(command: String): String {
        val normalized = command.lowercase(Locale("ru"))
        val prefix = when {
            normalized.startsWith("построй маршрут до ") -> "построй маршрут до "
            normalized.startsWith("проложи маршрут до ") -> "проложи маршрут до "
            normalized.startsWith("найди адрес ") -> "найди адрес "
            else -> "навигация до "
        }
        val destination = command.drop(prefix.length).trim()
        if (destination.isBlank()) return "Назови адрес или место назначения."
        return try {
            val uri = Uri.parse("geo:0,0?q=" + Uri.encode(destination))
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "Открываю карту для маршрута до «$destination». Выбери подходящий маршрут в приложении карт."
        } catch (e: Exception) { "Не удалось открыть приложение карт. Проверь, установлено ли оно." }
    }

    private fun hasContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    private data class ContactMatch(val name: String, val number: String, val score: Double)

    private fun normalizeContactName(value: String): String = value.lowercase(Locale.ROOT)
        .replace('ё', 'е').replace(Regex("[^\\p{L}\\p{N}]"), "")

    private fun levenshtein(a: String, b: String): Int {
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1); current[0] = i + 1
            for (j in b.indices) current[j + 1] = minOf(current[j] + 1, previous[j + 1] + 1, previous[j] + if (a[i] == b[j]) 0 else 1)
            previous = current
        }
        return previous[b.length]
    }

    private fun findContactMatches(query: String): List<ContactMatch> {
        if (!hasContactsPermission()) return emptyList()
        val wanted = normalizeContactName(query)
        if (wanted.isBlank()) return emptyList()
        val projection = arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER)
        val rows = mutableListOf<ContactMatch>()
        context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, projection, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numberIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext() && rows.size < 1200) {
                val name = cursor.getString(nameIndex).orEmpty()
                val number = cursor.getString(numberIndex).orEmpty()
                val candidate = normalizeContactName(name)
                val tokens = name.lowercase(Locale.ROOT).replace('ё', 'е')
                    .split(Regex("[^\\\\p{L}\\\\p{N}]+"))
                    .filter { it.isNotBlank() }
                    .map(::normalizeContactName)
                val distance = levenshtein(wanted, candidate)
                val score = when {
                    candidate == wanted -> 1.0
                    tokens.any { it == wanted } -> 0.98
                    candidate.startsWith(wanted) -> 0.91
                    tokens.any { it.startsWith(wanted) } -> 0.88
                    wanted.length >= 5 && 1.0 - distance.toDouble() / maxOf(wanted.length, candidate.length, 1) >= 0.80 ->
                        1.0 - distance.toDouble() / maxOf(wanted.length, candidate.length, 1)
                    else -> 0.0
                }
                if (score >= 0.80) rows += ContactMatch(name, number, score)
            }
        }
        return rows.sortedByDescending { it.score }
            .distinctBy { it.name.lowercase(Locale.ROOT) to it.number }
            .take(8)
    }

    private fun savePendingContactChoices(matches: List<ContactMatch>) {
        val json = JSONArray()
        matches.take(5).forEach { match ->
            json.put(JSONObject().put("name", match.name).put("number", match.number).put("score", match.score))
        }
        preferences.edit().putString("pending_contact_choices", json.toString()).apply()
    }

    private fun selectedPendingContact(query: String): ContactMatch? {
        val ordinal = when (normalizeContactName(query)) {
            "первый", "первому", "первого", "первая", "первой", "первую", "номеродин", "1", "первыйконтакт" -> 0
            "второй", "второму", "второго", "вторая", "вторую", "номердва", "2" -> 1
            "третий", "третьему", "третьего", "третья", "третью", "номер три", "3" -> 2
            "четвертый", "четвертому", "четвертого", "четвертая", "четвертую", "4" -> 3
            "пятый", "пятому", "пятого", "пятая", "пятую", "5" -> 4
            else -> return null
        }
        val choices = runCatching { JSONArray(preferences.getString("pending_contact_choices", "[]")) }.getOrNull()
            ?: return null
        if (ordinal !in 0 until choices.length()) return null
        val item = choices.optJSONObject(ordinal) ?: return null
        return ContactMatch(item.optString("name"), item.optString("number"), item.optDouble("score", 1.0))
    }

    private fun dialResolvedContact(contact: ContactMatch): String = try {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${contact.number.replace(Regex("""[^+0-9*#]"""), "")}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        preferences.edit().remove("pending_contact_choices").apply()
        "Открыл номер ${contact.number} для контакта ${contact.name}."
    } catch (e: Exception) { "Не удалось открыть приложение телефона." }

    private fun findContacts(query: String): String {
        if (query.isBlank()) return "Не удалось определить имя контакта."
        if (!hasContactsPermission()) return "Требуется разрешение: contacts"
        val matches = findContactMatches(query)
        if (matches.isEmpty()) return "Не нашёл контакт «$query»."
        savePendingContactChoices(matches)
        return matches.joinToString("\\n") { "${it.name}: ${it.number}" }
    }

    private fun callContact(query: String): String {
        if (query.isBlank()) return "Не удалось определить, кому позвонить."
        if (!hasContactsPermission()) return "Требуется разрешение: contacts"
        selectedPendingContact(query)?.let { return dialResolvedContact(it) }
        val matches = findContactMatches(query)
        if (matches.isEmpty()) return "Не нашёл контакт «$query»."
        val first = matches.first()
        val second = matches.getOrNull(1)
        if (first.score < 0.90 || (second != null && first.score - second.score < 0.08)) {
            savePendingContactChoices(matches)
            return "Нашёл несколько точных совпадений:\\n" +
                matches.take(5).mapIndexed { index, match -> "${index + 1}. ${match.name}: ${match.number}" }.joinToString("\\n") +
                "\\nСкажи номер или «первому», «второму»."
        }
        return dialResolvedContact(first)
    }

    private fun prepareSms(recipient: String, body: String): String {
        if (recipient.isBlank() || body.isBlank()) return "Не хватает получателя или текста сообщения."
        val number = recipient.replace(Regex("""[^+0-9]"""), "")
        val selected = selectedPendingContact(recipient)
        val resolved = selected ?: if (number.count { it.isDigit() } >= 3) ContactMatch(recipient, number, 1.0) else {
            if (!hasContactsPermission()) return "Требуется разрешение: contacts"
            val matches = findContactMatches(recipient)
            if (matches.isEmpty()) return "Не нашёл контакт «$recipient»."
            val first = matches.first(); val second = matches.getOrNull(1)
            if (first.score < 0.90 || (second != null && first.score - second.score < 0.08)) {
                savePendingContactChoices(matches)
                return "Нашёл несколько точных совпадений:\\n" +
                    matches.take(5).mapIndexed { index, match -> "${index + 1}. ${match.name}: ${match.number}" }.joinToString("\\n") +
                    "\\nСкажи номер или «первому», «второму»."
            }
            first
        }
        return try {
            context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${resolved.number.replace(Regex("""[^+0-9]"""), "")}"))
                .putExtra("sms_body", body).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            preferences.edit().remove("pending_contact_choices").apply()
            "Открыл сообщение для ${resolved.name} с готовым текстом. Нажми «Отправить» в приложении сообщений."
        } catch (e: Exception) { "Не удалось открыть приложение сообщений." }
    }

    private fun formatTimerDuration(ms: Long): String {
        val total = (ms.coerceAtLeast(0L) + 999L) / 1000L
        val h = total / 3600L; val m = (total % 3600L) / 60L; val sec = total % 60L
        return when { h > 0 -> "${h} ч ${m} мин"; m > 0 -> "${m} мин ${sec} сек"; else -> "${sec} сек" }
    }

    private fun findContactNumber(query: String): Pair<String, String>? =
        findContactMatches(query).firstOrNull()?.let { it.name to it.number }

    private fun openContactSearch(query: String): String = try {
        val uri = ContactsContract.Contacts.CONTENT_FILTER_URI.buildUpon().appendPath(query).build()
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        "Открыл поиск контактов «$query»."
    } catch (e: Exception) { "Не удалось открыть контакты." }

    private fun findContact(command: String): String {
        val query = command.substringAfter("контакт", "").trim().ifBlank { command.substringAfter("человека", "").trim() }
        return findContacts(query)
    }

    private fun dialNumber(command: String): String {
        val target = command.substringAfterLast(" ").trim()
        val digits = target.replace(Regex("""[^+0-9*#]"""), "")
        if (digits.count { it.isDigit() } >= 3) {
            return try {
                context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Открыл номер $digits в звонилке."
            } catch (e: Exception) { "Не удалось открыть приложение телефона." }
        }
        return callContact(target)
    }

    private fun composeSms(command: String): String {
        val target = command.substringAfter("сообщение").substringBefore(" текст ").trim()
        val body = command.substringAfter(" текст ", "").trim()
        if (target.isBlank() || body.isBlank()) return "Не удалось определить получателя и текст сообщения."
        return prepareSms(target, body)
    }

    private fun readIncomingMessages(): String {
        if (!VixNotificationListenerService.isConnected()) {
            return "Чтобы читать входящие сообщения, включи доступ VIX к уведомлениям в настройках Android."
        }
        val recent = NotificationHistoryStore(context).read()
            .filter { it.postedAt >= System.currentTimeMillis() - 24L * 60L * 60L * 1000L }
            .sortedByDescending { it.postedAt }.take(12)
        if (recent.isEmpty()) return "За последние 24 часа сохранённых уведомлений с сообщениями нет."
        return recent.joinToString("\n") { entry ->
            val app = runCatching {
                val info = context.packageManager.getApplicationInfo(entry.packageName, 0)
                context.packageManager.getApplicationLabel(info).toString()
            }.getOrDefault(entry.packageName)
            "$app: ${entry.title.ifBlank { "Сообщение" }}. ${entry.text}".take(500)
        }
    }

    private fun composeEmail(command: String): String {
        val match = Regex("""^(?:напиши|создай) письмо на ([^ ]+)\s+тема\s+(.+?)\s+текст\s+(.+)$""", RegexOption.IGNORE_CASE).find(command)
            ?: return "Скажи: «Напиши письмо на адрес, тема тема письма, текст содержание»."
        val address = match.groupValues[1].trim()
        val subject = match.groupValues[2].trim().take(180)
        val body = match.groupValues[3].trim().take(12000)
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(address).matches()) return "Проверь адрес электронной почты."
        return try {
            context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
                .putExtra(Intent.EXTRA_EMAIL, arrayOf(address))
                .putExtra(Intent.EXTRA_SUBJECT, subject)
                .putExtra(Intent.EXTRA_TEXT, body)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "Открыл письмо для $address с готовыми темой и текстом. Проверь и отправь его в почтовом приложении."
        } catch (e: Exception) { "Не удалось открыть почтовое приложение." }
    }

    private fun addCalendarEvent(command: String): String {
        val normalized = command.lowercase(Locale("ru"))
        val rawTitle = when {
            normalized.startsWith("добавь в календарь ") -> command.substringAfter("добавь в календарь ")
            normalized.startsWith("создай событие ") -> command.substringAfter("создай событие ")
            else -> command.substringAfter("запиши в календарь ")
        }.trim().trimEnd('.', '!', '?').take(180)
        if (rawTitle.isBlank()) return "Назови событие, которое нужно добавить в календарь."
        val parsedTime = RussianDateTimeParser.time(rawTitle)
        val timePhrase = Regex("""(?i)(?:сегодня|завтра|послезавтра|понедельник|вторник|среду|среда|четверг|пятницу|пятница|субботу|суббота|воскресенье)?\s*(?:в|на)\s+(?:\d{1,2}[:.]\d{2}|[а-я]+(?:\s+(?:час(?:а|ов)?\s*)?[а-я]+)?(?:\s+минут(?:у|ы)?)?)""")
            .find(rawTitle)
        val title = rawTitle.replace(timePhrase?.value.orEmpty(), "")
            .replace(Regex("""(?i)\b(?:сегодня|завтра|послезавтра)\b"""), "")
            .trim().trim(',', '-', ' ')
        val beginAt = parsedTime?.let { (hour, minute) ->
            if (hour !in 0..23 || minute !in 0..59) return "Укажи корректное время события."
            RussianDateTimeParser.dateCalendar(rawTitle, hour, minute)?.timeInMillis
                ?: return "Не смог определить дату события."
        }
        if (title.isBlank()) return "Добавь название события."
        return try {
            val intent = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE, title)
                .putExtra(CalendarContract.Events.DESCRIPTION, "Создано голосовой командой VIX Assistant")
                .apply {
                    if (beginAt != null) {
                        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, beginAt)
                        putExtra(CalendarContract.EXTRA_EVENT_END_TIME, beginAt + 60L * 60L * 1000L)
                    }
                }
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            "Открыл форму календаря для события «$title»" +
                if (beginAt != null) ". Проверь дату и время и подтверди сохранение." else ". Укажи дату и время и подтверди сохранение."
        } catch (e: Exception) { "Не удалось открыть приложение календаря." }
    }

    private fun openSystem(action: String, success: String): String = try {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        success
    } catch (e: Exception) { "Не удалось открыть нужный экран." }

    private fun lockScreen(): String {
        if (Build.VERSION.SDK_INT < 28) return "Блокировка через службу доступности требует Android 9 или новее."
        val service = com.vegspro.vixassistant.core.accessibility.VixAccessibilityService.instance()
            ?: return "Для блокировки экрана включи службу специальных возможностей VIX в настройках Android."
        return if (service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)) {
            "Отправил Android команду блокировки экрана."
        } else "Android не разрешил заблокировать экран."
    }

    private fun batteryStatus(): String {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return "Не удалось получить состояние аккумулятора."
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val percent = (level * 100 / scale).coerceIn(0, 100)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val source = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "от сети"
            BatteryManager.BATTERY_PLUGGED_USB -> "по USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "беспроводная зарядка"
            else -> "не подключён"
        }
        return "Заряд аккумулятора $percent%. " + if (charging) "Идёт зарядка ($source)." else "Зарядка не подключена."
    }

    private fun searchMedia(command: String): String {
        val normalized = command.lowercase(Locale("ru"))
        val prefix = when {
            normalized.startsWith("найди песню ") -> "найди песню "
            normalized.startsWith("найди трек ") -> "найди трек "
            normalized.startsWith("поищи песню ") -> "поищи песню "
            else -> "найди видео "
        }
        val query = command.drop(prefix.length).trim()
        if (query.isBlank()) return "Что именно найти?"
        return try {
            val url = "https://www.youtube.com/results?search_query=" + Uri.encode(query)
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "Ищу «$query» на YouTube."
        } catch (e: Exception) { "Не удалось открыть поиск видео." }
    }

    private fun openYouTube(): String {
        val launch = context.packageManager.getLaunchIntentForPackage("com.google.android.youtube")
        return try {
            if (launch != null) {
                context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Открываю YouTube."
            } else {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Открываю YouTube в браузере."
            }
        } catch (e: Exception) { "Не удалось открыть YouTube." }
    }

    private fun openMusic(): String {
        val preferred = PreferredMediaAppStore(context).get()
            ?: return "Музыкальное приложение не выбрано. Открой Настройки → Ассистент → Музыка и выбери свой проигрыватель. Я не буду запускать YouTube Music вместо тебя."
        val target = preferred.packageName.takeIf { context.packageManager.getLaunchIntentForPackage(it) != null }
            ?: return "Выбранное музыкальное приложение «${preferred.label}» не установлено или не имеет доступного экрана запуска. Выбери другое приложение в настройках музыки VIX."
        val launch = context.packageManager.getLaunchIntentForPackage(target)
            ?: return "У выбранного музыкального приложения нет доступного экрана запуска."
        return try {
            context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val label = preferred.label
            val service = VixNotificationListenerService.instanceOrNull()
            if (service != null) {
                var controller = service.activeMediaControllers().firstOrNull { it.packageName == target }
                // Some players publish their MediaSession only after their first screen is ready.
                repeat(20) {
                    if (controller == null) {
                        Thread.sleep(250)
                        controller = service.activeMediaControllers().firstOrNull { it.packageName == target }
                    }
                }
                if (controller != null) {
                    val mediaController = controller!!
                    mediaController.transportControls.play()
                    var isPlaying = false
                    repeat(8) {
                        if (mediaController.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING) {
                            isPlaying = true
                        } else {
                            Thread.sleep(200)
                            mediaController.transportControls.play()
                        }
                    }
                    if (isPlaying || mediaController.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING) {
                        "Открыл «$label». Android подтвердил, что воспроизведение началось."
                    } else {
                        "Открыл выбранное приложение «$label» и отправил Play, но оно не подтвердило начало воспроизведения. Возможно, сначала нужно выбрать трек."
                    }
                } else {
                    // Some music apps expose no MediaSession until the user presses
                    // their visible Play control. Use accessibility only when the
                    // screen exposes an unambiguous Play label.
                    val accessibility = com.vegspro.vixassistant.core.accessibility.VixAccessibilityService.instance()
                    val visibleLines = runCatching { accessibility?.readVisibleText().orEmpty().lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList() }.getOrDefault(emptyList())
                    val playLabel = visibleLines.firstOrNull {
                        it.equals("play", true) || it.equals("плей", true) ||
                            it.equals("воспроизвести", true) || it.equals("начать воспроизведение", true)
                    }
                    val tapped = playLabel != null && runCatching { accessibility?.clickText(playLabel) == true }.getOrDefault(false)
                    if (tapped) {
                        var started = false
                        repeat(12) {
                            val refreshed = service.activeMediaControllers().firstOrNull { it.packageName == target }
                            if (refreshed?.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING) started = true
                            if (!started) Thread.sleep(250)
                        }
                        if (started) "Открыл «$label», нажал «$playLabel». Android подтвердил начало воспроизведения."
                        else "Открыл «$label» и нажал «$playLabel», но приложение не подтвердило воспроизведение."
                    } else {
                        "Открыл выбранное приложение «$label», но не нашёл доступную медиасессию или однозначную кнопку Play. Проверь, выбран ли трек и включён ли специальный доступ VIX."
                    }
                }
            } else {
                "Открыл выбранное приложение «$label». Для команды Play включи доступ VIX к уведомлениям Android."
            }
        } catch (e: Exception) { "Не удалось открыть выбранное музыкальное приложение: ${e.message ?: "ошибка Android"}" }
    }

    private fun openApp(name: String): String {
        val result = com.vegspro.vixassistant.core.agent.AndroidAppsTool(context)
            .execute(org.json.JSONObject().put("operation", "launch").put("app", name).toString())
        return result.message
    }
}
