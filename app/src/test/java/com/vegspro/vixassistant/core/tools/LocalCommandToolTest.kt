package com.vegspro.vixassistant.core.tools

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCommandToolTest {
    @Test fun recognizesIntentAndHardwareFailures() {
        assertTrue(LocalCommandTool.isFailureMessage("Не удалось открыть нужный экран."))
        assertTrue(LocalCommandTool.isFailureMessage("Не получилось открыть Telegram."))
        assertTrue(LocalCommandTool.isFailureMessage("На этом телефоне нет доступной вспышки."))
        assertTrue(LocalCommandTool.isFailureMessage("Приложение не установлено."))
    }

    @Test fun recognizesUnsupportedAndIncompleteCommands() {
        assertTrue(LocalCommandTool.isFailureMessage("Пока не умею выполнять эту команду офлайн."))
        assertTrue(LocalCommandTool.isFailureMessage("Нужна длительность таймера."))
    }

    @Test fun keepsSuccessfulResponsesSuccessful() {
        assertFalse(LocalCommandTool.isFailureMessage("Фонарик включён."))
        assertFalse(LocalCommandTool.isFailureMessage("Открываю настройки."))
        assertFalse(LocalCommandTool.isFailureMessage("Делаю громче."))
    }
}
