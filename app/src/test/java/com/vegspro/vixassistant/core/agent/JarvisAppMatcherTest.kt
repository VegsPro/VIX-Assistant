package com.vegspro.vixassistant.core.agent

import org.junit.Assert.*
import org.junit.Test

class JarvisAppMatcherTest {
    private val apps = listOf(
        JarvisAppMatcher.Candidate("Telegram", "org.telegram.messenger"),
        JarvisAppMatcher.Candidate("Pinterest", "com.pinterest"),
        JarvisAppMatcher.Candidate("Telegram X", "org.thunderdog.challegram")
    )

    @Test fun matchesCyrillicNameToEnglishApp() {
        val result = JarvisAppMatcher.match("телеграм", apps)
        assertTrue(result is JarvisAppMatcher.Result.Found)
        assertEquals("Telegram", (result as JarvisAppMatcher.Result.Found).candidate.label)
    }

    @Test fun matchesSmallSpeechRecognitionTypo() {
        val result = JarvisAppMatcher.match("pintrest", apps)
        assertTrue(result is JarvisAppMatcher.Result.Found)
        assertEquals("Pinterest", (result as JarvisAppMatcher.Result.Found).candidate.label)
    }

    @Test fun matchesKionAfterOneCharacterSpeechRecognitionError() {
        val result = JarvisAppMatcher.match(
            "kiom",
            listOf(JarvisAppMatcher.Candidate("KION Музыка", "com.kion.music"))
        )
        assertTrue(result is JarvisAppMatcher.Result.Found)
        assertEquals("KION Музыка", (result as JarvisAppMatcher.Result.Found).candidate.label)
    }

    @Test fun refusesToGuessBetweenSimilarApps() {
        val result = JarvisAppMatcher.match("telegram", apps + JarvisAppMatcher.Candidate("Telegram", "org.telegram.plus"))
        assertTrue(result is JarvisAppMatcher.Result.Ambiguous)
    }

    @Test fun ignoresUnrelatedQueries() {
        assertTrue(JarvisAppMatcher.match("calculator", apps) is JarvisAppMatcher.Result.None)
    }
}
