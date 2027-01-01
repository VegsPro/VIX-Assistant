package com.vegspro.vixassistant.core.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.util.Calendar

class RussianDateTimeParserTest {
    @Test fun parsesNumericClockTime() {
        assertEquals(7 to 59, RussianDateTimeParser.time("сегодня в 7:59"))
    }

    @Test fun parsesSpokenHourAndMinute() {
        assertEquals(2 to 13, RussianDateTimeParser.time("поставь будильник сегодня в два тринадцать"))
    }

    @Test fun parsesCompoundSpokenMinutes() {\n        assertEquals(7 to 59, RussianDateTimeParser.time("сегодня в семь пятьдесят девять"))\n    }\n\n    @Test fun parsesSpokenHourWithMinutesWord() {
        assertEquals(7 to 30, RussianDateTimeParser.time("напомни завтра в семь часов тридцать минут"))
    }

    @Test fun resolvesTomorrowAtRequestedTime() {
        val now = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 10); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val target = RussianDateTimeParser.dateCalendar("завтра в семь", 7, 0, now)
        assertNotNull(target)
        val cal = target!!
        val today = Calendar.getInstance().apply { timeInMillis = now }
        assertEquals(today.get(Calendar.DAY_OF_YEAR) + 1, cal.get(Calendar.DAY_OF_YEAR))
        assertEquals(7, cal.get(Calendar.HOUR_OF_DAY))
    }
}
