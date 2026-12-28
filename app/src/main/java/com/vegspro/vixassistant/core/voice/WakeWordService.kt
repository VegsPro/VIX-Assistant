package com.vegspro.vixassistant.core.voice

import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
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
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import com.vegspro.vixassistant.MainActivity
import com.vegspro.vixassistant.core.tools.LocalCommandExecutor

/**
 * User-started foreground wake listener.
 *
 * This uses Android's on-device speech recognizer in short listening sessions.
 * It is not a dedicated low-power keyword-spotting engine and can use noticeable
 * battery. Android may still stop microphone work under system restrictions.
 */
class WakeWordService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var restarting = false
    private var stopped = false
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var awaitingFollowUpCommand = false
    private var followUpExpiresAt = 0L
    private val localExecutor by lazy { LocalCommandExecutor(applicationContext) }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        textToSpeech = TextToSpeech(this) { status ->
            handler.post {
                val languageStatus = textToSpeech?.setLanguage(Locale("ru", "RU"))
                ttsReady = status == TextToSpeech.SUCCESS &&
                    languageStatus != TextToSpeech.LANG_MISSING_DATA &&
                    languageStatus != TextToSpeech.LANG_NOT_SUPPORTED
            }
        }
        startForeground(NOTIFICATION_ID, buildNotification("Ожидаю обращение «Векс»"))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            WakeListenerSettings(this).enabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        if (!WakeListenerSettings(this).enabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            WakeListenerSettings(this).enabled = false
            updateNotification("Нет локального распознавания речи на устройстве")
            stopSelf()
            return START_NOT_STICKY
        }
        startListening()
        return START_STICKY
    }

    private fun startListening() {
        if (listening || restarting || stopped) return
        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this).also { speech ->
                speech.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: android.os.Bundle?) {
                        listening = true
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { listening = false }

                    override fun onError(error: Int) {
                        listening = false
                        val delay = when (error) {
                            SpeechRecognizer.ERROR_CLIENT -> 900L
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1600L
                            SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> 2200L
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> 0L
                            else -> 1100L
                        }
                        if (delay > 0) scheduleRestart(delay)
                        else {
                            WakeListenerSettings(this@WakeWordService).enabled = false
                            updateNotification("Нет разрешения на микрофон")
                            stopSelf()
                        }
                    }

                    override fun onResults(results: android.os.Bundle?) {
                        listening = false
                        val phrase = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull().orEmpty()
                        val addressedCommand = WakePhraseParser.extractCommand(phrase)
                        val wasFollowUp = addressedCommand == null && awaitingFollowUpCommand && SystemClock.elapsedRealtime() <= followUpExpiresAt
                        if (awaitingFollowUpCommand && !wasFollowUp) awaitingFollowUpCommand = false
                        val command = addressedCommand ?: if (wasFollowUp) phrase.trim().takeIf { it.isNotBlank() } else null
                        val notificationUtterance = if (wasFollowUp) "Векс, $phrase" else phrase
                        if (command != null) {
                            awaitingFollowUpCommand = false
                            val needsForegroundUi = command.startsWith("открой ") ||
                                command.startsWith("запусти ") || command.contains("таймер") ||
                                command.contains("музык") || command.contains("настройки") ||
                                command.contains("wi-fi") || command.contains("вайфай") ||
                                command.contains("bluetooth") || command.contains("блютуз") ||
                                command.contains("камер")
                            val needsCameraPermission = (command.contains("фонар") || command.contains("вспышк")) &&
                                ContextCompat.checkSelfPermission(this@WakeWordService, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
                            if (!needsForegroundUi && !needsCameraPermission) {
                                val result = runCatching { localExecutor.execute(command) }.getOrNull()
                                if (result != null && !result.startsWith("Пока не умею")) {
                                    showWakeNotification(notificationUtterance, result, alreadyExecuted = true)
                                    speakAndResume(result)
                                } else {
                                    showWakeNotification(notificationUtterance)
                                    speakAndResume("Для этой задачи открой уведомление VIX Assistant.")
                                }
                            } else {
                                showWakeNotification(notificationUtterance)
                                speakAndResume("Открой уведомление VIX Assistant, чтобы продолжить.")
                            }
                        } else if (WakePhraseParser.isAddressedToVex(phrase)) {
                            awaitingFollowUpCommand = true
                            followUpExpiresAt = SystemClock.elapsedRealtime() + FOLLOW_UP_WINDOW_MS
                            showWakeNotification(phrase)
                            speakAndResume("Я слушаю. Что сделать?")
                        } else {
                            scheduleRestart(500)
                        }
                    }

                    override fun onPartialResults(partialResults: android.os.Bundle?) {}
                    override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
                })
                val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ru-RU")
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                speech.startListening(request)
            }
        } catch (_: Exception) {
            listening = false
            scheduleRestart(1800)
        }
    }

    private fun speakAndResume(message: String) {
        if (!ttsReady || textToSpeech == null || stopped) {
            scheduleRestart(700)
            return
        }
        textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { scheduleRestart(450) }
            @Deprecated("Deprecated in Android")
            override fun onError(utteranceId: String?) { scheduleRestart(700) }
        })
        textToSpeech?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "vix-background-response")
    }

    private fun scheduleRestart(delay: Long) {
        if (restarting) return
        restarting = true
        handler.postDelayed({
            restarting = false
            if (!stopped) startListening()
        }, delay)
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

    private fun buildNotification(
        message: String,
        contentIntent: PendingIntent? = null
    ): Notification {
        val stopIntent = Intent(this, WakeWordService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(
            this, 21, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.vegspro.vixassistant.R.drawable.ic_vix_notification)
            .setContentTitle("VIX Assistant • Векс")
            .setContentText(message)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Выключить", stopPending)
            .build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(
            NOTIFICATION_ID, buildNotification(message)
        )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Фоновое пробуждение Векс", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Постоянное уведомление при включённом ожидании фразы Векс"
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        stopped = true
        handler.removeCallbacksAndMessages(null)
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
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
