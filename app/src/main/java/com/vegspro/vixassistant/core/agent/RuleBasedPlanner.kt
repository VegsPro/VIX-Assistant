package com.vegspro.vixassistant.core.agent

import com.vegspro.vixassistant.core.policy.ActionCategory
import org.json.JSONObject
import java.util.Locale

/** Offline fallback planner for supported local commands and simple workspace operations. */
class RuleBasedPlanner {
    fun plan(request: String): TaskPlan {
        val text = request.trim()
        if (text.isEmpty()) return TaskPlan(emptyList())
        val normalized = text.lowercase(Locale.ROOT).replace(Regex("[!?.,]+$"), "").trim()

        if (normalized in listOf("привет", "здравствуй", "здравствуйте", "доброе утро", "добрый день", "добрый вечер", "как дела", "ты тут", "ты меня слышишь")) {
            val reply = when (normalized) {
                "доброе утро" -> "Доброе утро! Я на связи. Чем займёмся?"
                "добрый день" -> "Добрый день! Я на связи. Чем могу помочь?"
                "добрый вечер" -> "Добрый вечер! Я слушаю."
                "как дела" -> "Всё работает. Готов помочь!"
                "ты тут", "ты меня слышишь" -> "Да, я здесь и слышу тебя."
                else -> "Привет! Я Векс. Я на связи."
            }
            return TaskPlan(emptyList(), assistantReply = reply)
        }

        if (normalized.contains("разрешаю материться") || normalized.contains("можешь материться") || normalized.contains("включи мат") || normalized.contains("разрешаю мат")) {
            return TaskPlan(listOf(PlannedAction("android.assistant_settings", JSONObject().put("operation", "set_profanity").put("enabled", true).toString(), ActionCategory.REVERSIBLE_SETTING, "Разрешить мат в речи ассистента")))
        }
        if (normalized.contains("не матерись") || normalized.contains("выключи мат") || normalized.contains("запрещаю мат")) {
            return TaskPlan(listOf(PlannedAction("android.assistant_settings", JSONObject().put("operation", "set_profanity").put("enabled", false).toString(), ActionCategory.REVERSIBLE_SETTING, "Отключить мат в речи ассистента")))
        }
        val mediaOperation = when {
            normalized == "пауза" || normalized.contains("на паузу") || normalized.contains("поставь музыку на паузу") -> "pause"
            normalized.contains("останови музыку") || normalized.contains("останови воспроизведение") ||
                normalized.contains("выключи музыку") || normalized.contains("прекрати воспроизведение") ||
                normalized == "стоп музыка" || normalized == "стоп" -> "stop"
            normalized.contains("следующий трек") || normalized.contains("следующую песню") -> "next"
            normalized.contains("предыдущий трек") || normalized.contains("предыдущую песню") -> "previous"
            normalized.contains("продолжи музыку") || normalized.contains("продолжи воспроизведение") || normalized == "воспроизведение" -> "play"
            else -> null
        }
        if (mediaOperation != null) {
            return TaskPlan(listOf(PlannedAction("android.media_controls", JSONObject().put("operation", mediaOperation).toString(), ActionCategory.REVERSIBLE_SETTING, "Управление воспроизведением: $mediaOperation")))
        }
        val notificationRequest = normalized.contains("уведомлен") || normalized.contains("что мне пришло") ||
            normalized.contains("что пришло") || normalized.contains("что нового") || normalized.contains("в шторке")
        if (notificationRequest) {
            val asksToDismiss = listOf(
                "закрой", "смахни", "убери", "очисти", "сверни", "удали", "скрой", "убрать", "очистить"
            ).any(normalized::contains) && (normalized.contains("уведомлен") || normalized.contains("шторк"))
            if (asksToDismiss) {
                return TaskPlan(listOf(PlannedAction(
                    "android.notifications",
                    JSONObject().put("operation", "dismiss_all").toString(),
                    ActionCategory.REVERSIBLE_SETTING,
                    "Убрать все уведомления из шторки Android"
                )))
            }
            val asksAll = normalized.contains("все уведомлен") || normalized.contains("за всё время") ||
                normalized.contains("за все время") || normalized.contains("сколько") || normalized.contains("в общем") ||
                normalized.contains("в шторке") || normalized.contains("какие уведомления у меня") ||
                normalized.contains("что у меня в уведомлениях") || normalized.contains("что у меня в уведомление") ||
                normalized.contains("что отображается") || normalized.contains("что сейчас отображается") ||
                normalized.contains("покажи что в уведомлениях")
            val asksRecent = !asksAll
            val scope = if (asksRecent) "recent" else "active"
            val lastMinute = normalized.contains("что мне пришло") ||
                normalized.contains("за последнюю минуту") || normalized.contains("последнюю минуту") ||
                normalized.contains("за минуту") || normalized.contains("последние 60 секунд")
            val windowMs = if (lastMinute) 60_000L else 120_000L
            val input = if (scope == "recent") JSONObject().put("scope", "recent").put("limit", 3).put("window_ms", windowMs).toString()
                else JSONObject().put("scope", "active").toString()
            val description = if (scope == "recent") {
                val windowLabel = if (lastMinute) "последнюю минуту" else "последние две минуты"
                "Кратко пересказать до трёх уведомлений за $windowLabel"
            } else "Прочитать все уведомления, которые сейчас находятся в шторке"
            return TaskPlan(listOf(PlannedAction("android.notifications", input, ActionCategory.READ_LOCAL_DATA, description)))
        }
        if (normalized.startsWith("загрузи страницу ") || normalized.startsWith("прочитай страницу ")) {
            val url = text.substringAfter("страницу ").trim()
            if (url.startsWith("https://", true)) return TaskPlan(listOf(PlannedAction("internet.https_get", JSONObject().put("url", url).toString(), ActionCategory.READ_LOCAL_DATA, "Получить публичную HTTPS-страницу")))
        }
        if (normalized in listOf("прочитай экран", "что на экране", "посмотри на экран")) {
            return screenAction(JSONObject().put("operation", "inspect"), ActionCategory.READ_LOCAL_DATA, "Прочитать видимый текст экрана")
        }
        if (normalized in listOf("сделай скриншот", "сделай снимок экрана", "скриншот", "сними экран")) {
            return screenAction(JSONObject().put("operation", "screenshot"), ActionCategory.CREATE_OR_EDIT_LOCAL, "Сделать системный снимок экрана")
        }
        if (normalized.startsWith("нажми на ")) {
            val target = text.substringAfter("нажми на ").trim()
            if (target.isNotBlank()) return screenAction(JSONObject().put("operation", "tap_text").put("text", target), ActionCategory.UNKNOWN, "Нажать элемент интерфейса: $target")
        }
        if (normalized in listOf("назад", "вернись назад")) {
            return screenAction(JSONObject().put("operation", "back"), ActionCategory.NAVIGATE_OR_OPEN_APP, "Вернуться назад")
        }
        if (normalized in listOf("домой", "на главный экран")) {
            return screenAction(JSONObject().put("operation", "home"), ActionCategory.NAVIGATE_OR_OPEN_APP, "Перейти на главный экран")
        }
        if (normalized.startsWith("выполни в termux ")) {
            val shellCommand = text.substringAfter("выполни в termux ").trim()
            if (shellCommand.isNotBlank()) return TaskPlan(listOf(PlannedAction("android.termux", JSONObject().put("command", shellCommand).toString(), ActionCategory.UNKNOWN, "Выполнить команду в Termux")))
        }
        if (normalized in listOf("покажи файлы", "список файлов", "покажи файлы в папке", "список файлов в рабочей папке")) {
            return workspaceAction(JSONObject().put("operation", "list"), ActionCategory.READ_LOCAL_DATA, "Показать файлы рабочего пространства")
        }
        if (normalized.startsWith("прочитай файл ")) {
            val name = text.substringAfter("прочитай файл ").trim()
            if (name.isNotBlank()) return workspaceAction(JSONObject().put("operation", "read").put("name", name), ActionCategory.READ_LOCAL_DATA, "Прочитать файл $name")
        }
        if (normalized.startsWith("создай файл ") && normalized.contains(" с текстом ")) {
            val name = text.substringAfter("создай файл ").substringBefore(" с текстом ").trim()
            val body = text.substringAfter(" с текстом ").trim()
            if (name.isNotBlank()) return workspaceAction(JSONObject().put("operation", "write").put("name", name).put("content", body), ActionCategory.CREATE_OR_EDIT_LOCAL, "Создать файл $name")
        }

        val openVerb = normalized.startsWith("открой ") ||
            (normalized.startsWith("запусти ") && !normalized.startsWith("запусти секундомер")) ||
            normalized.startsWith("открывай ") || normalized.startsWith("запусти мне ")
        // Opening is intent resolution, not a string-to-command shortcut. Let the model
        // identify the target (app, system page, chat/contact, file, URL, etc.) and plan
        // any follow-up screen interaction instead of forwarding the raw phrase locally.
        if (openVerb) return TaskPlan(emptyList(), requiresModelReasoning = true)
        // Natural-language scheduling requests must be interpreted by the model first.
        // The offline keyword router cannot reliably resolve relative dates, spoken
        // number words, or conversational context and previously returned rigid prompts.
        val needsSchedulingReasoning = listOf("будильник", "разбуди меня", "напомин", "таймер", "календар", "событи").any(normalized::contains) &&
            (listOf("сегодня", "завтра", "послезавтра", "понедельник", "вторник", "сред", "четверг", "пятниц", "суббот", "воскрес", "через", "утра", "вечера").any(normalized::contains) ||
                Regex("""\\b(?:один|одна|два|две|три|четыре|пять|шесть|семь|восемь|девять|десять|одиннадцать|двенадцать|тринадцать|четырнадцать|пятнадцать|шестнадцать|семнадцать|восемнадцать|девятнадцать|двадцать)\\b""").containsMatchIn(normalized))
        if (needsSchedulingReasoning) return TaskPlan(emptyList(), requiresModelReasoning = true)

        val supportedLocal = listOf(
            "фонар", "вспышк", "громче", "тише", "громкость", "включи звук", "восстанови звук", "таймер", "будильник", "разбуди меня в", "секундомер", "который час",
            "сколько времени", "сегодняшн", "какое сегодня", "какая сегодня",
            "дата", "время", "привет", "здравствуй", "доброе утро",
            "добрый день", "без звука", "выключи звук", "включи музыку",
            "запусти музыку", "открой музыку", "открой моё музыкальное приложение", "запусти моё музыкальное приложение", "открой wi-fi", "открой вайфай",
            "открой bluetooth", "открой блютуз", "открой камеру",
            "добавь в календарь", "создай событие", "запиши в календарь",
            "позвони", "набери номер", "позвони контакту", "найди контакт", "найди человека", "поищи контакт", "прочитай входящие", "прочитай сообщения", "есть ли сообщения", "новые сообщения", "отправь сообщение", "напиши сообщение", "отправь sms", "напиши sms", "отправь смс", "напиши смс", "напиши письмо на", "создай письмо на",
            "построй маршрут до", "проложи маршрут до", "найди адрес", "навигация до",
            "режим полёта", "режим полета", "авиарежим", "заблокируй телефон", "заблокируй экран", "блокировка экрана", "уровень батареи", "заряд батареи", "сколько батареи", "открой youtube", "открой ютуб", "youtube", "найди песню", "найди трек", "поищи песню", "найди видео", "открой видеокамеру", "запусти видеокамеру"
        ).any(normalized::contains)
        if (openVerb || supportedLocal) {
            val category = when {
                normalized.startsWith("отправь sms ") || normalized.startsWith("напиши sms ") || normalized.startsWith("отправь смс ") || normalized.startsWith("напиши смс ") || normalized.startsWith("отправь сообщение ") || normalized.startsWith("напиши сообщение ") || normalized.startsWith("напиши письмо на ") || normalized.startsWith("создай письмо на ") -> ActionCategory.SEND_OR_PUBLISH_EXTERNALLY
                normalized.startsWith("позвони ") || normalized.startsWith("набери номер ") -> ActionCategory.NAVIGATE_OR_OPEN_APP
                normalized.startsWith("построй маршрут до ") || normalized.startsWith("проложи маршрут до ") || normalized.startsWith("найди адрес ") || normalized.startsWith("навигация до ") -> ActionCategory.NAVIGATE_OR_OPEN_APP
                normalized.startsWith("добавь в календарь ") || normalized.startsWith("создай событие ") || normalized.startsWith("запиши в календарь ") -> ActionCategory.CREATE_OR_EDIT_LOCAL
                normalized.contains("батареи") || normalized == "батарея" || normalized.contains("прочитай входящие") || normalized.contains("прочитай сообщения") || normalized.contains("новые сообщения") || normalized.contains("есть ли сообщения") || normalized.startsWith("найди контакт ") || normalized.startsWith("найди человека ") || normalized.startsWith("поищи контакт ") -> ActionCategory.READ_LOCAL_DATA
                openVerb -> ActionCategory.NAVIGATE_OR_OPEN_APP
                else -> ActionCategory.REVERSIBLE_SETTING
            }
            return TaskPlan(listOf(PlannedAction(
                "android.local_command", text, category, "Выполнить локальную команду Android"
            )))
        }
        return TaskPlan(emptyList(), requiresModelReasoning = true)
    }

    private fun screenAction(json: JSONObject, category: ActionCategory, description: String) =
        TaskPlan(listOf(PlannedAction("android.screen_accessibility", json.toString(), category, description)))

    private fun workspaceAction(json: JSONObject, category: ActionCategory, description: String) =
        TaskPlan(listOf(PlannedAction("android.workspace", json.toString(), category, description)))
}
