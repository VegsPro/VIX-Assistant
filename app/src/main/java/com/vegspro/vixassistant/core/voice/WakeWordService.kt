package com.vegspro.vixassistant.core.voice

import androidx.core.app.NotificationCompat
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import com.vegspro.vixassistant.MainActivity
import com.vegspro.vixassistant.core.agent.AndroidAppsTool
import org.json.JSONObject
import com.vegspro.vixassistant.core.tools.LocalCommandExecutor

/**
 * User-enabled microphone foreground service. It follows the selected local
 * recognizer: Android's Russian on-device service for the lightweight option,
 * or a downloaded Soniqo model. Background wake never uploads audio to cloud STT.
 */
class WakeWordService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var listening = false
    private var stopped = false
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var awaitingFollowUpCommand = false
    private var followUpExpiresAt = 0L
    private var localSpeechEngine: LocalSpeechEngine? = null
    private var systemRecognizer: SpeechRecognizer? = null
    private var useSystemRussian = false
    private var pendingWakeIntent: PendingIntent? = null
    private val localExecutor by lazy { LocalCommandExecutor(applicationContext) }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("Подготавливаю локальное распознавание…"))
        textToSpeech = TextToSpeech(this) { status ->
            handler.post {
                val tts = textToSpeech
                var languageStatus = if (status == TextToSpeech.SUCCESS) tts?.setLanguage(Locale("ru", "RU")) ?: TextToSpeech.ERROR else TextToSpeech.ERROR
                if (languageStatus < 0) languageStatus = tts?.setLanguage(Locale.getDefault()) ?: TextToSpeech.ERROR
                if (languageStatus < 0) languageStatus = tts?.setLanguage(Locale.US) ?: TextToSpeech.ERROR
                ttsReady = status == TextToSpeech.SUCCESS && languageStatus >= 0
            }
        }
        useSystemRussian = SpeechRecognitionSettingsStore(this).sttModelId == SpeechRecognitionSettingsStore.ANDROID_RUSSIAN
        if (useSystemRussian) {
            initializeSystemRecognizer()
        } else {
            localSpeechEngine = LocalSpeechEngine(
                context = this,
                initialSttModel = SpeechRecognitionSettingsStore(this).sttModel,
                onStatus = { value ->
                    if (value.contains("Слушаю", true)) updateNotification("Ожидаю имя «" + AssistantPreferencesStore(this).assistantName + "»")
                    if (value.contains("Загружаю", true)) updateNotification(value)
                },
                onPartial = { },
                onFinal = { phrase ->
                    handler.post {
                        listening = false
                        localSpeechEngine?.stopListening()
                        if (phrase.isNotBlank()) handleWakePhrase(phrase)
                        if (!stopped && !awaitingFollowUpCommand) handler.postDelayed({ startListening() }, 500)
                    }
                },
                onError = { message ->
                    handler.post {
                        listening = false
                        updateNotification("Ошибка распознавания: " + message.take(100))
                        if (!stopped) handler.postDelayed({ startListening() }, 1800)
                    }
                }
        )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_ACK_WAKE) {
            pendingWakeIntent = null
            updateNotification("Ожидаю имя «" + AssistantPreferencesStore(this).assistantName + "»")
            return START_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            WakeListenerSettings(this).enabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        val settings = WakeListenerSettings(this)
        if (!settings.backgroundAllowed || !settings.enabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        startListening()
        return START_STICKY
    }

    private fun startListening() {
        if (listening || stopped || !WakeListenerSettings(this).enabled || !WakeListenerSettings(this).backgroundAllowed) return
        listening = true
        if (useSystemRussian) startSystemListening() else localSpeechEngine?.startListening()
    }

    private fun initializeSystemRecognizer() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            updateNotification("Локальное распознавание недоступно. Нужен Android 12+ и русский офлайн-пакет Speech Services.")
            return
        }
        runCatching {
            systemRecognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            systemRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { updateNotification("Ожидаю имя «" + AssistantPreferencesStore(this@WakeWordService).assistantName + "»") }
                override fun onBeginningOfSpeech() { updateNotification("Слушаю русскую речь…") }
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { updateNotification("Обрабатываю фразу…") }
                override fun onError(error: Int) {
                    val message = when (error) {
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Русский офлайн-пакет не установлен. Скачай его в Speech Services."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Системное распознавание не запустилось офлайн. Проверь русский пакет."
                        SpeechRecognizer.ERROR_NO_MATCH -> "Фраза не распознана."
                        else -> "Ошибка распознавания ($error)."
                    }
                    handler.post { handleRecognitionError(message) }
                }
                override fun onResults(results: Bundle?) {
                    val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    handler.post { handleFinalPhrase(phrase) }
                }
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
        }.onFailure { error ->
            updateNotification("Не удалось запустить русский распознаватель: " + (error.message ?: "ошибка"))
        }
    }

    private fun startSystemListening() {
        val recognizer = systemRecognizer
        if (recognizer == null) {
            listening = false
            updateNotification("Русский распознаватель недоступен. Проверь Speech Services.")
            if (!stopped) handler.postDelayed({ startListening() }, 5000)
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { recognizer.startListening(intent) }.onFailure { error ->
            listening = false
            updateNotification("Не удалось начать русское распознавание: " + (error.message ?: "ошибка"))
            if (!stopped) handler.postDelayed({ startListening() }, 1800)
        }
    }

    private fun stopCurrentListening() {
        if (useSystemRussian) runCatching { systemRecognizer?.cancel() }
        else localSpeechEngine?.stopListening()
    }

    private fun handleFinalPhrase(phrase: String) {
        listening = false
        if (phrase.isNotBlank()) handleWakePhrase(phrase)
        if (!stopped && !awaitingFollowUpCommand) handler.postDelayed({ startListening() }, 500)
    }

    private fun handleRecognitionError(message: String) {
        listening = false
        updateNotification("Ошибка распознавания: " + message.take(100))
        if (!stopped) handler.postDelayed({ startListening() }, 1800)
    }

    private fun handleWakePhrase(phrase: String): Boolean {
        val awaitingCommand = awaitingFollowUpCommand &&
            SystemClock.elapsedRealtime() <= followUpExpiresAt
        if (awaitingCommand) {
            awaitingFollowUpCommand = false
            val directResult = runBackgroundAppCommand(phrase)
            if (directResult != null) showWakeNotification(phrase, directResult, true)
            else showWakeNotification(phrase)
            return true
        }

        val configuredName = AssistantPreferencesStore(this).assistantName
        if (!WakePhraseParser.isAddressedToVex(phrase, configuredName)) {
            awaitingFollowUpCommand = false
            return false
        }
        val command = WakePhraseParser.extractCommand(phrase, configuredName)
        if (command.isNullOrBlank()) {
            awaitingFollowUpCommand = true
            followUpExpiresAt = SystemClock.elapsedRealtime() + FOLLOW_UP_WINDOW_MS
            speakAndResume("Да, слушаю.")
            return true
        }
        awaitingFollowUpCommand = false
        val directResult = runBackgroundAppCommand(command)
        if (directResult != null) showWakeNotification(phrase, directResult, true)
        else showWakeNotification(phrase)
        return true
    }

    private fun speakAndResume(message: String) {
        stopCurrentListening()
        if (!ttsReady || textToSpeech == null || stopped) {
            awaitingFollowUpCommand = true
            handler.postDelayed({ startListening() }, 700)
            return
        }
        textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                awaitingFollowUpCommand = true
                handler.postDelayed({ startListening() }, 450)
            }
            @Deprecated("Deprecated in Android")
            override fun onError(utteranceId: String?) {
                awaitingFollowUpCommand = true
                handler.postDelayed({ startListening() }, 700)
            }
        })
        textToSpeech?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "vix-background-response")
    }

    private fun runBackgroundAppCommand(command: String): String? {
        val value = command.trim()
        val lower = value.lowercase(Locale.ROOT)
        val operation: String
        val app: String?
        when {
            lower.startsWith("открой ") || lower.startsWith("запусти ") || lower.startsWith("открывай ") -> {
                operation = "launch"
                app = value.substringAfter(' ').trim()
            }
            lower.startsWith("закрой ") || lower.startsWith("сверни ") || lower in listOf("закрой приложение", "сверни приложение", "домой", "на главный экран") -> {
                operation = "close"
                app = null
            }
            else -> return null
        }
        val payload = JSONObject().put("operation", operation)
        if (app != null) payload.put("app", app)
        val result = AndroidAppsTool(this).execute(payload.toString())
        return if (result.success) result.message else "Не удалось выполнить фоновую команду: ${result.message}"
    }

    private fun showWakeNotification(utterance: String, result: String? = null, alreadyExecuted: Boolean = false) {
        val open = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_WAKE_UTTERANCE, utterance)
            putExtra(MainActivity.EXTRA_WAKE_ALREADY_EXECUTED, alreadyExecuted)
            putExtra(MainActivity.EXTRA_WAKE_RESULT, result)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val openPending = PendingIntent.getActivity(
            this, 20, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        pendingWakeIntent = openPending
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(result?.take(120) ?: "Услышал: «$utterance»", openPending))
    }

    private fun buildNotification(message: String, contentIntent: PendingIntent? = null): Notification {
        val stopIntent = Intent(this, WakeWordService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(this, 21, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.vegspro.vixassistant.R.drawable.ic_vix_notification)
            .setContentTitle("VIX Assistant • " + AssistantPreferencesStore(this).assistantName)
            .setContentText(message)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Выключить", stopPending)
            .build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(message, pendingWakeIntent))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Фоновое пробуждение VIX", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Постоянное уведомление при включённом фоновом ожидании имени ассистента" }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        stopped = true
        handler.removeCallbacksAndMessages(null)
        localSpeechEngine?.close()
        localSpeechEngine = null
        systemRecognizer?.destroy()
        systemRecognizer = null
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.vegspro.vixassistant.action.STOP_WAKE_LISTENER"
        const val ACTION_ACK_WAKE = "com.vegspro.vixassistant.action.ACK_WAKE"
        private const val CHANNEL_ID = "vix_wake_listener"
        private const val NOTIFICATION_ID = 4102
        private const val FOLLOW_UP_WINDOW_MS = 8_000L
    }
}
