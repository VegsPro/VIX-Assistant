package com.vegspro.vixassistant

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.exp
import androidx.compose.ui.Modifier
import com.slaviboy.sirianimation.SiriAnimation
import com.slaviboy.sirianimation.SiriAnimationState
import com.slaviboy.sirianimation.SiriAnimationStyle

@Composable
fun AssistantOrb(status: String, modifier: Modifier = Modifier) {
    val state = when {
        status.contains("ошиб", true) || status.contains("недоступ", true) -> SiriAnimationState.IDLE
        status.contains("слуш", true) || status.contains("распозн", true) -> SiriAnimationState.LISTENING
        status.contains("обрабаты", true) || status.contains("планир", true) || status.contains("выполня", true) -> SiriAnimationState.THINKING
        status.contains("говор", true) || status.contains("отвеч", true) -> SiriAnimationState.SPEAKING
        else -> SiriAnimationState.IDLE
    }
    SiriAnimation(style = SiriAnimationStyle.ORB, state = state, modifier = modifier)
}


/** Normalizes PCM speech peaks for the existing orb animation. */
object VixAudioVisualState {
    var level by mutableFloatStateOf(0f)
        private set
    private var reference = 0.43f
    private var lastUpdateNanos = 0L

    fun reset() {
        level = 0f
        reference = 0.43f
        lastUpdateNanos = 0L
    }

    fun updatePcm16(audio: ByteArray) {
        if (audio.size < 2) return
        var peak = 0f
        var i = 0
        while (i + 1 < audio.size) {
            val sample = ((audio[i + 1].toInt() shl 8) or (audio[i].toInt() and 0xff)).toShort()
            peak = maxOf(peak, abs(sample.toInt()) / 32768f)
            i += 2
        }
        val now = System.nanoTime()
        val elapsed = if (lastUpdateNanos == 0L) 0.02f else ((now - lastUpdateNanos) / 1_000_000_000f).coerceIn(0.001f, 0.25f)
        lastUpdateNanos = now
        reference = if (peak > reference) {
            reference + (peak - reference) * (1f - exp(-elapsed / 0.4f))
        } else {
            0.43f + (reference - 0.43f) * exp(-elapsed / 20f)
        }.coerceAtLeast(0.43f)
        level = (peak / reference).coerceIn(0f, 1f)
    }
}
