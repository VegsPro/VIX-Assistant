package com.vegspro.vixassistant.core.voice

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.Manifest
import android.content.pm.PackageManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.service.voice.VoiceInteractionSession
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.vegspro.vixassistant.R

class VixVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {
    private var root: View? = null
    private var statusView: TextView? = null
    private var detailView: TextView? = null
    private var sphereView: View? = null
    private var pulse: AnimatorSet? = null
    private var receiverRegistered = false
    private var speechRecognizer: SpeechRecognizer? = null

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                VixVoiceInteractionService.ACTION_UPDATE -> {
                    statusView?.text = intent.getStringExtra(VixVoiceInteractionService.EXTRA_STATUS) ?: "Слушаю…"
                    val detail = intent.getStringExtra(VixVoiceInteractionService.EXTRA_DETAIL).orEmpty()
                    detailView?.text = detail
                    detailView?.visibility = if (detail.isBlank()) View.GONE else View.VISIBLE
                    val level = intent.getFloatExtra(VixVoiceInteractionService.EXTRA_LEVEL, -1f)
                    if (level >= 0f) {
                        val scale = 1f + level * 0.22f
                        sphereView?.scaleX = scale
                        sphereView?.scaleY = 1f + level * 0.15f
                        sphereView?.alpha = 0.62f + level * 0.38f
                    }
                }
                VixVoiceInteractionService.ACTION_SESSION_HIDE -> finish()
            }
        }
    }

    override fun onCreateContentView(): View {
        val view = LayoutInflater.from(context).inflate(R.layout.vix_voice_interaction_session, null, false)
        root = view
        statusView = view.findViewById(R.id.vixSessionStatus)
        detailView = view.findViewById(R.id.vixSessionDetail)
        val orb = view.findViewById<ImageView>(R.id.vixSessionOrb)
        val halo = view.findViewById<View>(R.id.vixSessionHalo)
        val ring = view.findViewById<View>(R.id.vixSessionRing)
        val sphere = view.findViewById<View>(R.id.vixSessionSphere)
        view.findViewById<android.widget.ImageButton>(R.id.vixSessionStop).setOnClickListener {
            context.startService(Intent(context, WakeWordService::class.java).setAction(WakeWordService.ACTION_QUIET))
        }
        sphereView = sphere

        val scaleX = ObjectAnimator.ofFloat(orb, View.SCALE_X, 1f, 1.055f, 1f).apply { duration = 1500; repeatCount = ObjectAnimator.INFINITE; interpolator = AccelerateDecelerateInterpolator() }
        val scaleY = ObjectAnimator.ofFloat(orb, View.SCALE_Y, 1f, 1.055f, 1f).apply { duration = 1500; repeatCount = ObjectAnimator.INFINITE; interpolator = AccelerateDecelerateInterpolator() }
        val haloAlpha = ObjectAnimator.ofFloat(halo, View.ALPHA, .34f, .72f, .34f).apply { duration = 1900; repeatCount = ObjectAnimator.INFINITE; interpolator = AccelerateDecelerateInterpolator() }
        val ringScale = ObjectAnimator.ofFloat(ring, View.SCALE_X, .94f, 1.13f, .94f).apply { duration = 1900; repeatCount = ObjectAnimator.INFINITE; interpolator = AccelerateDecelerateInterpolator() }
        val ringScaleY = ObjectAnimator.ofFloat(ring, View.SCALE_Y, .94f, 1.13f, .94f).apply { duration = 1900; repeatCount = ObjectAnimator.INFINITE; interpolator = AccelerateDecelerateInterpolator() }
        val spherePulseX = ObjectAnimator.ofFloat(sphere, View.SCALE_X, 0.94f, 1.07f, 0.94f).apply { duration = 1250; repeatCount = ObjectAnimator.INFINITE; interpolator = AccelerateDecelerateInterpolator() }
        val spherePulseY = ObjectAnimator.ofFloat(sphere, View.SCALE_Y, 0.96f, 1.04f, 0.96f).apply { duration = 1450; repeatCount = ObjectAnimator.INFINITE; interpolator = AccelerateDecelerateInterpolator() }
        pulse = AnimatorSet().apply { playTogether(scaleX, scaleY, haloAlpha, ringScale, ringScaleY, spherePulseX, spherePulseY) }
        return view
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        statusView?.text = args?.getString(VixVoiceInteractionService.EXTRA_STATUS) ?: "Слушаю…"
        val filter = IntentFilter().apply {
            addAction(VixVoiceInteractionService.ACTION_UPDATE)
            addAction(VixVoiceInteractionService.ACTION_SESSION_HIDE)
        }
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") context.registerReceiver(stateReceiver, filter)
        receiverRegistered = true
        pulse?.start()
        // WakeWordService owns the microphone for this session; do not create a second recognizer.
    }

    override fun onHide() {
        stopListening()
        pulse?.cancel()
        sphereView?.apply { scaleX = 1f; scaleY = 1f; alpha = 1f }
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(stateReceiver) }
            receiverRegistered = false
        }
        super.onHide()
    }

    private fun startListening() {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            statusView?.text = "Нужен доступ к микрофону"
            detailView?.text = "Разреши VIX доступ к микрофону в настройках приложения."
            detailView?.visibility = View.VISIBLE
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            statusView?.text = "Распознавание недоступно"
            detailView?.text = "На устройстве не найден системный сервис распознавания речи."
            detailView?.visibility = View.VISIBLE
            return
        }
        runCatching {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).also { recognizer ->
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        statusView?.text = "Слушаю…"
                        detailView?.visibility = View.GONE
                    }
                    override fun onBeginningOfSpeech() { statusView?.text = "Слушаю…" }
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { statusView?.text = "Думаю…" }
                    override fun onError(error: Int) {
                        statusView?.text = "Не удалось услышать"
                        detailView?.text = when (error) {
                            SpeechRecognizer.ERROR_AUDIO -> "Ошибка микрофона."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Нет разрешения на микрофон."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Проблема с сетью распознавания."
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Речь не распознана. Нажми плитку и попробуй ещё раз."
                            else -> "Ошибка распознавания речи ($error)."
                        }
                        detailView?.visibility = View.VISIBLE
                    }
                    override fun onResults(results: Bundle?) {
                        val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                        statusView?.text = if (phrase.isBlank()) "Не расслышал" else "Распознано"
                        detailView?.text = phrase
                        detailView?.visibility = if (phrase.isBlank()) View.GONE else View.VISIBLE
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        val phrase = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                        if (phrase.isNotBlank()) {
                            statusView?.text = "Слушаю…"
                            detailView?.text = phrase
                            detailView?.visibility = View.VISIBLE
                        }
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ru-RU")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                }
                recognizer.startListening(request)
            }
        }.onFailure {
            statusView?.text = "Не удалось включить микрофон"
            detailView?.text = it.message ?: "Неизвестная ошибка."
            detailView?.visibility = View.VISIBLE
        }
    }

    private fun stopListening() {
        runCatching { speechRecognizer?.stopListening() }
        runCatching { speechRecognizer?.cancel() }
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
    }

    override fun onDestroy() {
        stopListening()
        pulse?.cancel()
        if (receiverRegistered) runCatching { context.unregisterReceiver(stateReceiver) }
        receiverRegistered = false
        root = null
        sphereView = null
        super.onDestroy()
    }
}
