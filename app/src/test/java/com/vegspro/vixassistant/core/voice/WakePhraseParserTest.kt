package com.vegspro.vixassistant.core.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WakePhraseParserTest {
    @Test fun extractsCommandAfterWakeWord() {
        assertEquals("включи музыку", WakePhraseParser.extractCommand("Векс, включи музыку"))
    }

    @Test fun acceptsGreetingAndAttentionPrefix() {
        assertEquals("открой Telegram", WakePhraseParser.extractCommand("Эй, привет, Векс, открой Telegram"))
    }

    @Test fun addressOnlyHasNoCommand() {
        assertNull(WakePhraseParser.extractCommand("Привет, Векс"))
    }

    @Test fun acceptsWakeWordWithColonAndRepeatedPunctuation() {
        assertEquals("поставь таймер на 5 минут", WakePhraseParser.extractCommand("Векс:!!! поставь таймер на 5 минут"))
    }

    @Test fun acceptsWakeWordAtEndWithTrailingWhitespace() {
        assertNull(WakePhraseParser.extractCommand("Эй, Векс   "))
    }

    @Test fun ignoresUtteranceWithoutWakeWord() {
        assertNull(WakePhraseParser.extractCommand("включи музыку"))
    }

    @Test fun acceptsLatinVixAndRussianViksVariants() {
        assertEquals("пауза", WakePhraseParser.extractCommand("VIX, пауза"))
        assertEquals("пауза", WakePhraseParser.extractCommand("Викс, пауза"))
        assertEquals("пауза", WakePhraseParser.extractCommand("Векс, пауза"))
    }
    
    @Test fun acceptsEnglishVexSpelling() {
        assertEquals("открой Telegram", WakePhraseParser.extractCommand("Vex, открой Telegram"))
    }

    @Test fun acceptsUserDefinedMultiWordWakePhrase() {
        assertEquals("открой настройки", WakePhraseParser.extractCommand("Эй компьютер, открой настройки", "Эй компьютер"))
    }
    
    @Test fun customPhraseAndVixAreBothAccepted() {
        org.junit.Assert.assertTrue(WakePhraseParser.isAddressedToVex("Vex, открой настройки", "Эй компьютер"))
        org.junit.Assert.assertTrue(WakePhraseParser.isAddressedToVex("Эй компьютер, открой настройки", "Эй компьютер"))
    }

    @Test fun recognizesQuietCommandsAndRejectsOrdinaryCommands() {
        listOf("Стоп", "Цыц", "Замолчи", "Хватит", "Тише", "Прекрати слушать", "Отключись", "Stop", "Quiet").forEach {
            org.junit.Assert.assertTrue("$it should activate quiet mode", WakePhraseParser.isSilenceCommand(it))
        }
        org.junit.Assert.assertFalse(WakePhraseParser.isSilenceCommand("Открой Telegram"))
        org.junit.Assert.assertFalse(WakePhraseParser.isSilenceCommand("Останови музыку"))
    }

    @Test fun vixAliasStillWorksWhenCustomWakePhraseIsConfigured() {
        assertEquals("стоп", WakePhraseParser.extractCommand("VIX, стоп", "Привет Луна"))
        assertEquals("открой Telegram", WakePhraseParser.extractCommand("Викс, открой Telegram", "Привет Луна"))
    }

    @Test fun normalizesYoAndRepeatedSpacesForModelMatching() {
        assertEquals(
            WakePhraseParser.normalizeForMatch("Привет   Луна"),
            WakePhraseParser.normalizeForMatch("Привет Луна")
        )
    }

    @Test fun acceptsWakeWordWithoutPunctuationBeforeCommand() {
        assertEquals("следующий трек", WakePhraseParser.extractCommand("Викс следующий трек"))
    }

    @Test fun recognizesWakeAddressOnlyAtTheBeginning() {
        org.junit.Assert.assertTrue(WakePhraseParser.isAddressedToVex("Эй, Векс, открой настройки"))
        org.junit.Assert.assertFalse(WakePhraseParser.isAddressedToVex("включи музыку"))
        org.junit.Assert.assertFalse(WakePhraseParser.isAddressedToVex("я слышал слово Векс вчера"))
    }

}
