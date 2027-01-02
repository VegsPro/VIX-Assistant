package com.vegspro.vixassistant.core.voice

import android.content.Intent
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * Android requires every VoiceInteractionService to declare a RecognitionService.
 *
 * VIX currently owns speech capture and transcription through WakeWordService. This
 * bridge deliberately reports that the platform recognition endpoint is unavailable
 * instead of opening a second microphone session or recursively invoking the selected
 * default recognizer. The assistant's own wake-word and conversation pipeline remains
 * responsible for speech input.
 */
class VixRecognitionService : RecognitionService() {
    override fun onStartListening(intent: Intent?, listener: Callback?) {
        listener?.error(SpeechRecognizer.ERROR_CLIENT)
    }

    override fun onStopListening(listener: Callback?) = Unit

    override fun onCancel(listener: Callback?) = Unit
}
