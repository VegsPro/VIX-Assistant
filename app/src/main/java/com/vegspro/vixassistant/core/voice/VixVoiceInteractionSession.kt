package com.vegspro.vixassistant.core.voice

import android.Manifest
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
    private var siriOrbView: SiriAnimationView? = null
    private var receiverRegistered = false
    private var ownsAssistantMic = false
    private var dismissedByBack = false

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
        siriOrbView = siriOrb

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
        siriOrbView?.setAudioLevel(level)
    }

    private fun animationStateFor(status: String): SiriAnimationState {
        val value = status.lowercase(java.util.Locale.ROOT)
        return when {
            listOf("слуш", "слыш", "распозн", "listening").any(value::contains) -> SiriAnimationState.LISTENING
            listOf("говор", "озвуч", "отвеч", "speaking").any(value::contains) -> SiriAnimationState.SPEAKING
            listOf("дума", "обрабаты", "планир", "выполня", "провер", "подготов", "подключ", "thinking").any(value::contains) -> SiriAnimationState.THINKING
            else -> SiriAnimationState.IDLE
        }
    }

    override fun onBackPressed() {
        // A system back button or edge-swipe explicitly ends this voice session.
        dismissedByBack = true
        runCatching {
            context.startService(Intent(context, WakeWordService::class.java).setAction(WakeWordService.ACTION_SESSION_DISMISS))
        }
        super.onBackPressed()
    }

    override fun onHide() {
        // Programmatic hide may return to wake-phrase standby. Back is an explicit
        // user stop and is handled separately without restarting any microphone.
        if (ownsAssistantMic && !dismissedByBack) {
            runCatching {
                context.startService(
                    Intent(context, WakeWordService::class.java).setAction(WakeWordService.ACTION_ASSISTANT_CANCEL)
                )
            }
        }
        ownsAssistantMic = false
        siriOrbView?.pause()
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
        siriOrbView = null
        progressView = null
        super.onDestroy()
    }

    private fun isLoadingStatus(value: String): Boolean {
        val text = value.lowercase(java.util.Locale.ROOT)
        return listOf("подготов", "загруж", "запуск", "подключ", "обрабаты", "дума", "планир", "выполня", "проверя").any(text::contains)
    }
}
