package com.vegspro.vixassistant.core.voice

/**
 * Relative-level voice gate for noisy microphones.
 *
 * The ambient RMS baseline adapts only while speech is inactive. Speech uses
 * hysteresis so quieter syllables are not cut off once a phrase has started.
 */
internal class AdaptiveVoiceActivityDetector(
    private val minimumSpeechRms: Double = 0.006,
    private val minimumContinuationRms: Double = 0.0045,
    private val onsetMultiplier: Double = 2.0,
    private val continuationMultiplier: Double = 1.35,
    private val endSilenceMs: Long = 750L,
    private val minimumSpeechFrames: Int = 2,
) {
    private var noiseFloor = 0.003
    private var candidateFrames = 0
    private var speechActive = false
    private var lastVoiceAt = 0L

    data class State(val speechActive: Boolean, val speechStarted: Boolean, val speechEnded: Boolean)

    fun observe(rms: Double, nowMs: Long): State {
        val level = rms.coerceAtLeast(0.0)
        val onset = maxOf(minimumSpeechRms, noiseFloor * onsetMultiplier)
        val continuation = maxOf(minimumContinuationRms, noiseFloor * continuationMultiplier)

        if (!speechActive) {
            if (level >= onset) {
                candidateFrames++
                if (candidateFrames >= minimumSpeechFrames) {
                    speechActive = true
                    lastVoiceAt = nowMs
                    return State(true, true, false)
                }
            } else {
                candidateFrames = 0
                // Fast downward adaptation, slow upward adaptation prevents a
                // sudden background sound from permanently raising the gate.
                val alpha = if (level < noiseFloor) 0.18 else 0.035
                noiseFloor = (noiseFloor * (1.0 - alpha) + level * alpha).coerceIn(0.0005, 0.04)
            }
            return State(false, false, false)
        }

        if (level >= continuation) {
            lastVoiceAt = nowMs
            return State(true, false, false)
        }

        if (nowMs - lastVoiceAt >= endSilenceMs) {
            speechActive = false
            candidateFrames = 0
            noiseFloor = (noiseFloor * 0.85 + level * 0.15).coerceIn(0.0005, 0.04)
            return State(false, false, true)
        }
        return State(true, false, false)
    }

    fun reset() {
        noiseFloor = 0.003
        candidateFrames = 0
        speechActive = false
        lastVoiceAt = 0L
    }
}
