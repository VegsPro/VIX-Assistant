package com.vegspro.vixassistant.core.agent

import com.vegspro.vixassistant.core.memory.MemoryEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class ContextualCommandResolverTest {
    @Test fun resolvesPronounAfterMusicAppWasIdentified() {
        val now = 1_800_000_000_000L
        val history = listOf(
            MemoryEntry("user", "какое у меня приложение для музыки?", now - 20_000),
            MemoryEntry("assistant", "Ты выбрал KION Музыка.", now - 10_000)
        )
        assertEquals("открой моё музыкальное приложение", ContextualCommandResolver.resolve("открой его", history, now))
    }

    @Test fun resolvesExplicitLaunchAndPlayForSelectedMusicApp() {
        val now = 1_800_000_000_000L
        val history = listOf(
            MemoryEntry("user", "какое у меня приложение для музыки?", now - 20_000),
            MemoryEntry("assistant", "Ты выбрал KION Музыка.", now - 10_000)
        )
        assertEquals("открой моё музыкальное приложение", ContextualCommandResolver.resolve("Открой KION и нажми плей", history, now))
    }

    @Test fun routesExplicitPlayRequestToSavedMusicAppWithoutHistory() {
        assertEquals(
            "открой моё музыкальное приложение",
            ContextualCommandResolver.resolve("Открой KION и нажми плей", emptyList(), preferredMediaAppLabel = "KION Музыка")
        )
    }

    @Test fun resolvesPronounToPersistedPreferredAppWithoutHistory() {
        assertEquals(
            "открой моё музыкальное приложение",
            ContextualCommandResolver.resolve("открой его", emptyList(), preferredMediaAppLabel = "KION Музыка")
        )
    }

    @Test fun doesNotGuessPronounWithoutRecentMusicContext() {
        val now = 1_800_000_000_000L
        val history = listOf(
            MemoryEntry("user", "какое у меня приложение для музыки?", now - 400_000),
            MemoryEntry("assistant", "Ты выбрал KION Музыка.", now - 390_000)
        )
        assertEquals("открой его", ContextualCommandResolver.resolve("открой его", history, now))
    }

    @Test fun leavesUnrelatedAppRequestsUntouched() {
        assertEquals("открой Telegram", ContextualCommandResolver.resolve("открой Telegram", emptyList()))
    }
}
