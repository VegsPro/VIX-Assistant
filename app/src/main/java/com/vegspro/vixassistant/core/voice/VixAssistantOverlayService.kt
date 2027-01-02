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
import com.vegspro.vixassistant.R

/**
 * Lightweight visual assistant surface shown by the Quick Settings tile.
 * It intentionally uses the Android overlay permission rather than launching
 * ACTION_ASSIST, which can display a chooser when several assistants exist.
 */
class VixAssistantOverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var overlay: View? = null
    private var animator: AnimatorSet? = null
    private var statusView: TextView? = null
    private var detailView: TextView? = null
    private var progressView: android.widget.ProgressBar? = null
    private var sphereView: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_UPDATE) {
            statusView?.text = intent.getStringExtra(EXTRA_STATUS) ?: "Слушаю…"
            val detail = intent.getStringExtra(EXTRA_DETAIL).orEmpty()
            detailView?.text = detail
            detailView?.visibility = if (detail.isBlank()) View.GONE else View.VISIBLE
            progressView?.visibility = if (isLoadingStatus(statusView?.text?.toString().orEmpty())) View.VISIBLE else View.GONE
            val level = intent.getFloatExtra(EXTRA_LEVEL, -1f)
            if (level >= 0f) {
                val scale = 1f + level * 0.22f
                sphereView?.scaleX = scale
                sphereView?.scaleY = 1f + level * 0.15f
                sphereView?.alpha = 0.62f + level * 0.38f
            }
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

        val orb = view.findViewById<ImageView>(R.id.vixSessionOrb)
        val halo = view.findViewById<View>(R.id.vixSessionHalo)
        val ring = view.findViewById<View>(R.id.vixSessionRing)
        val sphere = view.findViewById<View>(R.id.vixSessionSphere)
        statusView = status
        detailView = detail
        progressView = progress
        sphereView = sphere
        val pulse = AnimatorSet()
        pulse.playTogether(
            ObjectAnimator.ofFloat(orb, View.SCALE_X, 1f, 1.055f, 1f).apply { duration = 1500; repeatCount = ObjectAnimator.INFINITE; interpolator = AccelerateDecelerateInterpolator() },
            ObjectAnimator.ofFloat(orb, View.SCALE_Y, 1f, 1.055f, 1f).apply { duration = 1500; repeatCount = ObjectAnimator.INFINITE; interpolator = AccelerateDecelerateInterpolator() },
            ObjectAnimator.ofFloat(halo, View.ALPHA, .34f, .72f, .34f).apply { duration = 1900; repeatCount = ObjectAnimator.INFINITE; interpolator = AccelerateDecelerateInterpolator() },
            ObjectAnimator.ofFloat(ring, View.SCALE_X, .94f, 1.13f, .94f).apply { duration = 1900; repeatCount = ObjectAnimator.INFINITE; interpolator = AccelerateDecelerateInterpolator() },
            ObjectAnimator.ofFloat(ring, View.SCALE_Y, .94f, 1.13f, .94f).apply { duration = 1900; repeatCount = ObjectAnimator.INFINITE; interpolator = AccelerateDecelerateInterpolator() },
            ObjectAnimator.ofFloat(sphere, View.SCALE_X, .94f, 1.07f, .94f).apply { duration = 1250; repeatCount = ObjectAnimator.INFINITE; interpolator = AccelerateDecelerateInterpolator() },
            ObjectAnimator.ofFloat(sphere, View.SCALE_Y, .96f, 1.04f, .96f).apply { duration = 1450; repeatCount = ObjectAnimator.INFINITE; interpolator = AccelerateDecelerateInterpolator() }
        )
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        runCatching { windowManager?.addView(view, params) }.onSuccess {
            overlay = view
            animator = pulse
            pulse.start()
        }.onFailure {
            stopSelf()
        }
    }

    private fun removeOverlay() {
        animator?.cancel()
        animator = null
        overlay?.let { view -> runCatching { windowManager?.removeView(view) } }
        overlay = null
        statusView = null
        detailView = null
        progressView = null
        sphereView = null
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
