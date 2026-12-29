package com.vegspro.vixassistant.core.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Lightweight speech input backed by Android's installed speech service.
 * Prefers the on-device recognizer when available. VIX does not bundle or
 * download a separate speech model on first launch.
 */
class LocalSpeechEngine(
    context: Context,
    private val onStatus: (String) -> Unit,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onError: (String) -> Unit,
) : AutoCloseable {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var lastPartial = ""

    private val partialFallback = Runnable {
        if (listening && lastPartial.isNotBlank()) {
            val result = lastPartial.trim()
            listening = false
            lastPartial = ""
            onStatus("Фраза распознана")
            onFinal(result)
        }
    }

    private fun createRecognizer(): SpeechRecognizer {
        recognizer?.destroy()
        val instance = if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
        ) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
        } else {
            SpeechRecognizer.createSpeechRecognizer(appContext)
        }
        instance.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                onStatus("Слушаю тебя…")
            }

            override fun onBeginningOfSpeech() {
                onStatus("Распознаю речь…")
            }

            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                onStatus("Обрабатываю фразу…")
                mainHandler.removeCallbacks(partialFallback)
                mainHandler.postDelayed(partialFallback, 1800L)
            }

            override fun onError(error: Int) {
                mainHandler.removeCallbacks(partialFallback)
                val partial = lastPartial.trim()
                listening = false
                lastPartial = ""
                if (partial.isNotBlank()) onFinal(partial) else onError(errorMessage(error))
            }

            override fun onResults(results: Bundle?) {
                mainHandler.removeCallbacks(partialFallback)
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val result = matches?.firstOrNull { it.isNotBlank() }?.trim()
                    .orEmpty().ifBlank { lastPartial.trim() }
                listening = false
                lastPartial = ""
                if (result.isNotBlank()) {
                    onStatus("Фраза распознана")
                    onFinal(result)
                } else {
                    onError("Не удалось разобрать речь. Попробуй сказать ещё раз.")
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val partial = matches?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                if (partial.isNotBlank()) {
                    lastPartial = partial
                    onPartial(partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        recognizer = instance
        return instance
    }

    fun startListening() {
        if (listening) return
        mainHandler.removeCallbacks(partialFallback)
        lastPartial = ""
        listening = true
        try {
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                listening = false
                onError("На устройстве не найден сервис распознавания речи Android.")
                return
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            }
            onStatus("Запускаю распознавание…")
            createRecognizer().startListening(intent)
        } catch (error: Throwable) {
            listening = false
            onError(error.message ?: "Не удалось запустить распознавание речи.")
        }
    }

    fun stopListening() {
        mainHandler.removeCallbacks(partialFallback)
        listening = false
        lastPartial = ""
        runCatching { recognizer?.cancel() }
    }

    override fun close() {
        stopListening()
        recognizer?.destroy()
        recognizer = null
    }

    private fun errorMessage(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Ошибка аудиозаписи."
        SpeechRecognizer.ERROR_CLIENT -> "Распознавание было остановлено."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Нет разрешения на микрофон."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Сервис распознавания недоступен. Проверь подключение или установи офлайн-языковой пакет Android."
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "Не удалось разобрать речь. Попробуй сказать ещё раз."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Распознаватель занят. Попробуй ещё раз."
        SpeechRecognizer.ERROR_SERVER -> "Сервис распознавания вернул ошибку."
        else -> "Ошибка распознавания речи (код $code)."
    }
}
