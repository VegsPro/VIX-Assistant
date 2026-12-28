package com.vegspro.vixassistant.core.voice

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
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.vegspro.vixassistant.MainActivity
import com.vegspro.vixassistant.R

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

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("Ожидаю обращение «Векс»"))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            updateNotification("Нет локального распознавания речи на устройстве")
            stopSelf()
            return START_NOT_STICKY
        }
        startListening()
        return START_STICKY
    }

    private fun startListening() {
        if (listening || restarting || isDestroyed) return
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
                        scheduleRestart(900)
                    }

                    override fun onResults(results: android.os.Bundle?) {
                        listening = false
                        val phrase = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull().orEmpty()
                        val command = WakePhraseParser.extractCommand(phrase)
                        if (command != null || WakePhraseParser.isAddressedToVex(phrase)) {
                            showWakeNotification(phrase)
                        }
                        scheduleRestart(if (command != null) 1400 else 500)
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

    private fun scheduleRestart(delay: Long) {
        if (restarting) return
        restarting = true
        handler.postDelayed({
            restarting = false
            if (!isDestroyed) startListening()
        }, delay)
    }

    private fun showWakeNotification(utterance: String) {
        val open = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_WAKE_UTTERANCE, utterance)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val openPending = PendingIntent.getActivity(
            this, 20, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification("Услышал: «$utterance»", openPending))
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
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("VIX Assistant • Векс")
                .setContentText(message)
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .addAction(Notification.Action.Builder(null, "Выключить", stopPending).build())
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("VIX Assistant • Векс")
                .setContentText(message)
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .addAction(0, "Выключить", stopPending)
                .build()
        }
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
        handler.removeCallbacksAndMessages(null)
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private val isDestroyed: Boolean
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) isFinishingCompat() else false

    private fun isFinishingCompat(): Boolean = false

    companion object {
        const val ACTION_STOP = "com.vegspro.vixassistant.action.STOP_WAKE_LISTENER"
        private const val CHANNEL_ID = "vix_wake_listener"
        private const val NOTIFICATION_ID = 4102
    }
}
