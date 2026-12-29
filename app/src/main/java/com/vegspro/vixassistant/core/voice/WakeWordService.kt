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
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import com.vegspro.vixassistant.MainActivity
import com.vegspro.vixassistant.core.agent.AndroidAppsTool
import org.json.JSONObject
import com.vegspro.vixassistant.core.tools.LocalCommandExecutor

/**
 * User-enabled microphone foreground service. It uses the same local Soniqo
 * recognizer as the main assistant, so wake detection does not depend on
 * Google's optional on-device SpeechRecognizer service.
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

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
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
        localSpeechEngine?.startListening()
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
        localSpeechEngine?.stopListening()
        if (!ttsReady || textToSpeech == null || stopped) {
            awaitingFollowUpCommand = false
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
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(message))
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
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.vegspro.vixassistant.action.STOP_WAKE_LISTENER"
        private const val CHANNEL_ID = "vix_wake_listener"
        private const val NOTIFICATION_ID = 4102
        private const val FOLLOW_UP_WINDOW_MS = 8_000L
    }
}
