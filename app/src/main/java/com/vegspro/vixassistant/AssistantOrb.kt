package com.vegspro.vixassistant

import androidx.compose.runtime.Composable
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
