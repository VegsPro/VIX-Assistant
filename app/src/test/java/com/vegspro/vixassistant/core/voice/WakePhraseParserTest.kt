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

    @Test fun ignoresUtteranceWithoutWakeWord() {
        assertNull(WakePhraseParser.extractCommand("включи музыку"))
    }
}
