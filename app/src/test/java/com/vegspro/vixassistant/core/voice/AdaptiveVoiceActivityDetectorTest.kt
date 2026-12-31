package com.vegspro.vixassistant.core.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveVoiceActivityDetectorTest {
    @Test fun speechStartsAboveAmbientNoiseAndEndsAfterQuietTail() {
        val detector = AdaptiveVoiceActivityDetector(endSilenceMs = 700L)
        detector.observe(0.002, 0L)
        detector.observe(0.002, 32L)

        assertFalse(detector.observe(0.025, 64L).speechStarted)
        assertTrue(detector.observe(0.025, 96L).speechStarted)
        assertTrue(detector.observe(0.018, 300L).speechActive)

        assertFalse(detector.observe(0.001, 500L).speechEnded)
        assertTrue(detector.observe(0.001, 1020L).speechEnded)
    }

    @Test fun resetClearsPreviousUtteranceState() {
        val detector = AdaptiveVoiceActivityDetector()
        detector.observe(0.02, 0L)
        detector.observe(0.02, 32L)
        detector.reset()

        assertFalse(detector.observe(0.001, 64L).speechActive)
    }
}
