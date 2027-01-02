package com.vegspro.vixassistant.core.voice

import android.Manifest
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.view.LayoutInflater
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.slaviboy.sirianimation.SiriAnimationConfig
import com.slaviboy.sirianimation.SiriAnimationPreset
import com.slaviboy.sirianimation.SiriAnimationState
import com.slaviboy.sirianimation.SiriAnimationStyle
import com.slaviboy.sirianimation.SiriAnimationView
import com.vegspro.vixassistant.R

class VixVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {
    private var root: View? = null
    private var statusView: TextView? = null
    private var detailView: TextView? = null
    private var progressView: android.widget.ProgressBar? = null
    private var mascotView: ImageView? = null
    private var siriOrbView: SiriAnimationView? = null
    private var pulse: AnimatorSet? = null
    private var receiverRegistered = false
    private var ownsAssistantMic = false

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                VixVoiceInteractionService.ACTION_UPDATE -> {
                    val status = intent.getStringExtra(VixVoiceInteractionService.EXTRA_STATUS) ?: "Слушаю…"
                    statusView?.text = status
                    val detail = intent.getStringExtra(VixVoiceInteractionService.EXTRA_DETAIL).orEmpty()
                    detailView?.text = detail
                    detailView?.visibility = if (detail.isBlank()) View.GONE else View.VISIBLE
                    progressView?.visibility = if (isLoadingStatus(status)) View.VISIBLE else View.GONE
                    siriOrbView?.setState(animationStateFor(status))
                    val level = intent.getFloatExtra(VixVoiceInteractionService.EXTRA_LEVEL, -1f)
                    if (level >= 0f) updateAudioLevel(level)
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
        progressView = view.findViewById(R.id.vixSessionProgress)
        val mascot = view.findViewById<ImageView>(R.id.vixSessionOrb)
        val siriOrb = view.findViewById<SiriAnimationView>(R.id.vixSessionSiriOrb).apply {
            style = SiriAnimationStyle.ORB
            config = SiriAnimationConfig(
                intensity = 0.92f,
                speed = 1.0f,
                glowIntensity = 1.15f,
                preset = SiriAnimationPreset.CLASSIC,
                orbSizeFraction = 0.82f,
                audioReactivity = 1.7f,
                coreIntensity = 1.05f,
                glowRadius = 1.35f
            )
            setState(SiriAnimationState.IDLE, animate = false)
            setAudioLevel(0f)
        }
        mascotView = mascot
        siriOrbView = siriOrb

        val scaleX = ObjectAnimator.ofFloat(mascot, View.SCALE_X, 1f, 1.055f, 1f).apply {
            duration = 1500
            repeatCount = ObjectAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
        }
        val scaleY = ObjectAnimator.ofFloat(mascot, View.SCALE_Y, 1f, 1.055f, 1f).apply {
            duration = 1500
            repeatCount = ObjectAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
        }
        pulse = AnimatorSet().apply { playTogether(scaleX, scaleY) }
        return view
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val initialStatus = args?.getString(VixVoiceInteractionService.EXTRA_STATUS) ?: "Подготавливаю ассистента…"
        statusView?.text = initialStatus
        siriOrbView?.setState(animationStateFor(initialStatus), animate = false)
        siriOrbView?.play()
        progressView?.visibility = View.VISIBLE
        val filter = IntentFilter().apply {
            addAction(VixVoiceInteractionService.ACTION_UPDATE)
            addAction(VixVoiceInteractionService.ACTION_SESSION_HIDE)
        }
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") context.registerReceiver(stateReceiver, filter)
        receiverRegistered = true
        pulse?.start()

        val shouldStartListening = args?.getBoolean(VixVoiceInteractionService.EXTRA_START_LISTENING, true) ?: true
        if (!shouldStartListening) return
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            statusView?.text = "Нужен доступ к микрофону"
            detailView?.text = "Один раз открой VIX вручную и разреши доступ к микрофону. После выдачи разрешения жест будет работать без перехода в приложение."
            detailView?.visibility = View.VISIBLE
            progressView?.visibility = View.GONE
            siriOrbView?.setState(SiriAnimationState.IDLE)
            return
        }
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, WakeWordService::class.java).setAction(WakeWordService.ACTION_SYSTEM_ASSIST)
            )
            ownsAssistantMic = true
            statusView?.text = "Подключаю микрофон…"
            detailView?.text = "Подготавливаю распознавание речи."
            detailView?.visibility = View.VISIBLE
            progressView?.visibility = View.VISIBLE
            siriOrbView?.setState(SiriAnimationState.THINKING)
        }.onFailure {
            statusView?.text = "Не удалось включить микрофон"
            detailView?.text = it.message ?: "Android не разрешил запустить голосовой сеанс."
            detailView?.visibility = View.VISIBLE
            progressView?.visibility = View.GONE
            siriOrbView?.setState(SiriAnimationState.IDLE)
        }
    }

    private fun updateAudioLevel(rawLevel: Float) {
        val level = rawLevel.coerceIn(0f, 1f)
        // Keep the VIX mascot's pulse independent from the separate Orbis below it.
        mascotView?.translationY = -level * 5f * context.resources.displayMetrics.density
        mascotView?.alpha = 0.78f + level * 0.22f
        siriOrbView?.setAudioLevel(level)
    }

    private fun animationStateFor(status: String): SiriAnimationState {
        val value = status.lowercase(java.util.Locale.ROOT)
        return when {
            listOf("слуш", "распозн", "listening").any(value::contains) -> SiriAnimationState.LISTENING
            listOf("говор", "озвуч", "отвеч", "speaking").any(value::contains) -> SiriAnimationState.SPEAKING
            listOf("дума", "обрабаты", "планир", "выполня", "провер", "подготов", "подключ", "thinking").any(value::contains) -> SiriAnimationState.THINKING
            else -> SiriAnimationState.IDLE
        }
    }

    override fun onHide() {
        // Hiding/minimizing the assistant surface ends this interactive session.
        // ACTION_ASSISTANT_CANCEL stops capture, speech and pending work; the
        // service may return to wake-phrase-only listening if that feature is enabled.
        if (ownsAssistantMic) {
            runCatching {
                context.startService(
                    Intent(context, WakeWordService::class.java).setAction(WakeWordService.ACTION_ASSISTANT_CANCEL)
                )
            }
        }
        ownsAssistantMic = false
        pulse?.cancel()
        siriOrbView?.pause()
        mascotView?.apply { translationY = 0f; alpha = 1f }
        siriOrbView?.setAudioLevel(0f)
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(stateReceiver) }
            receiverRegistered = false
        }
        super.onHide()
    }

    override fun onDestroy() {
        pulse?.cancel()
        siriOrbView?.pause()
        if (receiverRegistered) runCatching { context.unregisterReceiver(stateReceiver) }
        receiverRegistered = false
        root = null
        mascotView = null
        siriOrbView = null
        progressView = null
        super.onDestroy()
    }

    private fun isLoadingStatus(value: String): Boolean {
        val text = value.lowercase(java.util.Locale.ROOT)
        return listOf("подготов", "загруж", "запуск", "подключ", "обрабаты", "дума", "планир", "выполня", "проверя").any(text::contains)
    }
}
