package com.vegspro.vixassistant.core.voice

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.os.Bundle

/**
 * Android requires a real RecognitionService in the VoiceInteractionService metadata.
 *
 * VIX delegates platform recognition to an installed external recognizer instead of
 * recursively selecting itself. This keeps SpeechRecognizer-based input functional
 * after VIX becomes the default assistant.
 */
class VixRecognitionService : RecognitionService() {
    private var delegate: SpeechRecognizer? = null

    override fun onStartListening(intent: Intent?, listener: Callback?) {
        val callback = listener ?: return
        stopDelegate()

        val component = findExternalRecognitionService()
        if (component == null) {
            callback.error(SpeechRecognizer.ERROR_CLIENT)
            return
        }

        runCatching {
            SpeechRecognizer.createSpeechRecognizer(this, component).also { recognizer ->
                delegate = recognizer
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = callback.readyForSpeech(params)
                    override fun onBeginningOfSpeech() = callback.beginningOfSpeech()
                    override fun onRmsChanged(rmsdB: Float) = callback.rmsChanged(rmsdB)
                    override fun onBufferReceived(buffer: ByteArray?) {
                        if (buffer != null) callback.bufferReceived(buffer)
                    }
                    override fun onEndOfSpeech() = callback.endOfSpeech()
                    override fun onError(error: Int) {
                        callback.error(error)
                        stopDelegate()
                    }
                    override fun onResults(results: Bundle?) {
                        if (results != null) callback.results(results)
                        stopDelegate()
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        if (partialResults != null) callback.partialResults(partialResults)
                    }
                    // RecognitionListener requires onEvent, but RecognitionService.Callback
                    // has no matching event() method to forward to.
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
                recognizer.startListening(
                    intent ?: Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                )
            }
        }.onFailure {
            stopDelegate()
            callback.error(SpeechRecognizer.ERROR_CLIENT)
        }
    }

    override fun onStopListening(listener: Callback?) {
        runCatching { delegate?.stopListening() }
    }

    override fun onCancel(listener: Callback?) {
        stopDelegate()
    }

    override fun onDestroy() {
        stopDelegate()
        super.onDestroy()
    }

    private fun findExternalRecognitionService(): ComponentName? {
        val intent = Intent(RecognitionService.SERVICE_INTERFACE)
        return packageManager.queryIntentServices(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .asSequence()
            .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
            .firstOrNull { it.packageName != packageName }
    }

    private fun stopDelegate() {
        val current = delegate ?: return
        delegate = null
        runCatching { current.cancel() }
        runCatching { current.destroy() }
    }
}
