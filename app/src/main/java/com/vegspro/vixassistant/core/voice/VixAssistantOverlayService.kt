package com.vegspro.vixassistant.core.voice

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import com.slaviboy.sirianimation.SiriAnimationConfig
import com.slaviboy.sirianimation.SiriAnimationPreset
import com.slaviboy.sirianimation.SiriAnimationState
import com.slaviboy.sirianimation.SiriAnimationStyle
import com.slaviboy.sirianimation.SiriAnimationView
import com.vegspro.vixassistant.R

/**
 * Floating assistant surface. The VIX mascot and Siri Orbis are two separate
 * views: the mascot keeps its own gentle pulse while Orbis renders below it.
 */
class VixAssistantOverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var overlay: View? = null
    private var mascotPulse: AnimatorSet? = null
    private var mascotView: ImageView? = null
    private var siriOrbView: SiriAnimationView? = null
    private var statusView: TextView? = null
    private var detailView: TextView? = null
    private var progressView: android.widget.ProgressBar? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_UPDATE) {
            val status = intent.getStringExtra(EXTRA_STATUS) ?: "Слушаю…"
            statusView?.text = status
            val detail = intent.getStringExtra(EXTRA_DETAIL).orEmpty()
            detailView?.text = detail
            detailView?.visibility = if (detail.isBlank()) View.GONE else View.VISIBLE
            progressView?.visibility = if (isLoadingStatus(status)) View.VISIBLE else View.GONE
            siriOrbView?.setState(animationStateFor(status))
            val level = intent.getFloatExtra(EXTRA_LEVEL, -1f)
            if (level >= 0f) updateAudioLevel(level)
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_HIDE) {
            getSharedPreferences("vix_overlay", MODE_PRIVATE).edit().putBoolean("visible", false).apply()
            removeOverlay()
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (overlay == null) {
            showOverlay()
            getSharedPreferences("vix_overlay", MODE_PRIVATE).edit().putBoolean("visible", true).apply()
        }
        return START_NOT_STICKY
    }

    private fun showOverlay() {
        val view = LayoutInflater.from(this).inflate(R.layout.vix_voice_interaction_session, null, false)
        val status = view.findViewById<TextView>(R.id.vixSessionStatus)
        val detail = view.findViewById<TextView>(R.id.vixSessionDetail)
        val progress = view.findViewById<android.widget.ProgressBar>(R.id.vixSessionProgress)
        status.text = "Подготавливаю ассистента…"
        detail.text = "Запускаю распознавание и подключаю микрофон."
        detail.visibility = View.VISIBLE
        progress.visibility = View.VISIBLE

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
            play()
        }
        statusView = status
        detailView = detail
        progressView = progress
        mascotView = mascot
        siriOrbView = siriOrb

        val pulse = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(mascot, View.SCALE_X, 1f, 1.055f, 1f).apply {
                    duration = 1500
                    repeatCount = ObjectAnimator.INFINITE
                    interpolator = AccelerateDecelerateInterpolator()
                },
                ObjectAnimator.ofFloat(mascot, View.SCALE_Y, 1f, 1.055f, 1f).apply {
                    duration = 1500
                    repeatCount = ObjectAnimator.INFINITE
                    interpolator = AccelerateDecelerateInterpolator()
                }
            )
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        runCatching { windowManager?.addView(view, params) }.onSuccess {
            overlay = view
            mascotPulse = pulse
            pulse.start()
        }.onFailure {
            siriOrb.pause()
            stopSelf()
        }
    }

    private fun updateAudioLevel(rawLevel: Float) {
        val level = rawLevel.coerceIn(0f, 1f)
        // The mascot reacts independently from Orbis. Translation/alpha do not
        // compete with its continuous scale pulse animation.
        mascotView?.translationY = -level * 5f * resources.displayMetrics.density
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

    private fun removeOverlay() {
        mascotPulse?.cancel()
        mascotPulse = null
        siriOrbView?.pause()
        mascotView?.apply { translationY = 0f; alpha = 1f }
        overlay?.let { view -> runCatching { windowManager?.removeView(view) } }
        overlay = null
        mascotView = null
        siriOrbView = null
        statusView = null
        detailView = null
        progressView = null
        windowManager = null
    }

    override fun onDestroy() {
        removeOverlay()
        super.onDestroy()
    }

    private fun isLoadingStatus(value: String): Boolean {
        val text = value.lowercase(java.util.Locale.ROOT)
        return listOf("подготов", "загруж", "запуск", "подключ", "обрабаты", "дума", "планир", "выполня", "проверя").any(text::contains)
    }

    companion object {
        const val ACTION_SHOW = "com.vegspro.vixassistant.voice.OVERLAY_SHOW"
        const val ACTION_HIDE = "com.vegspro.vixassistant.voice.OVERLAY_HIDE"
        const val ACTION_UPDATE = "com.vegspro.vixassistant.voice.OVERLAY_UPDATE"
        const val EXTRA_STATUS = "status"
        const val EXTRA_DETAIL = "detail"
        const val EXTRA_LEVEL = "audio_level"

        fun update(context: android.content.Context, status: String, detail: String? = null, level: Float? = null) {
            val intent = Intent(context, VixAssistantOverlayService::class.java).setAction(ACTION_UPDATE)
                .putExtra(EXTRA_STATUS, status).putExtra(EXTRA_DETAIL, detail)
            if (level != null) intent.putExtra(EXTRA_LEVEL, level.coerceIn(0f, 1f))
            runCatching { context.startService(intent) }
        }
    }
}
