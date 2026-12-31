package com.vegspro.vixassistant

import android.animation.LayoutTransition
import android.animation.ObjectAnimator
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Lightweight VIX status island. It is separate from the assistant activity,
 * so it can remain visible while the app is minimized.
 */
object VixIslandOverlay {
    private const val ACTION_UPDATE = "com.vegspro.vixassistant.island.UPDATE"
    private const val ACTION_HIDE = "com.vegspro.vixassistant.island.HIDE"

    fun update(context: Context, state: String, label: String, detail: String = "") {
        val prefs = context.getSharedPreferences("vix_island_settings", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("enabled", true) || !Settings.canDrawOverlays(context)) return
        val intent = Intent(context, VixIslandOverlayService::class.java).apply {
            action = ACTION_UPDATE
            putExtra("state", state)
            putExtra("label", label)
            putExtra("detail", detail.take(180))
        }
        runCatching { context.startService(intent) }
    }

    fun hide(context: Context) {
        val intent = Intent(context, VixIslandOverlayService::class.java).apply { action = ACTION_HIDE }
        runCatching { context.startService(intent) }
    }

    internal const val UPDATE = ACTION_UPDATE
    internal const val HIDE = ACTION_HIDE
}

class VixIslandOverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var root: LinearLayout? = null
    private var capsule: LinearLayout? = null
    private var dot: TextView? = null
    private var title: TextView? = null
    private var detail: TextView? = null
    private var expanded = false
    private var currentState = "LISTENING"
    private var pulseX: ObjectAnimator? = null
    private var pulseY: ObjectAnimator? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            VixIslandOverlay.HIDE -> {
                removeIsland()
                stopSelf()
            }
            VixIslandOverlay.UPDATE -> {
                currentState = intent.getStringExtra("state") ?: "LISTENING"
                val label = intent.getStringExtra("label") ?: "Слушаю"
                val description = intent.getStringExtra("detail").orEmpty()
                if (Settings.canDrawOverlays(this)) {
                    if (root == null) createIsland()
                    updateIsland(label, description)
                } else stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun createIsland() {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(9), dp(14), dp(9))
            background = GradientDrawable().apply {
                setColor(Color.rgb(10, 16, 29))
                setCornerRadius(dp(28).toFloat())
                setStroke(dp(1), Color.argb(190, 36, 75, 125))
            }
            elevation = dp(12).toFloat()
            layoutTransition = LayoutTransition().apply {
                enableTransitionType(LayoutTransition.CHANGING)
                setDuration(260)
            }
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val indicator = TextView(this).apply {
            text = "●"
            textSize = 12f
            setTextColor(Color.rgb(57, 139, 255))
        }
        val label = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.rgb(240, 245, 255))
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            maxLines = 1
        }
        val brand = TextView(this).apply {
            text = "VIX"
            textSize = 10f
            setTextColor(Color.rgb(127, 175, 239))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        header.addView(indicator, LinearLayout.LayoutParams(dp(14), dp(18)))
        header.addView(label, LinearLayout.LayoutParams(0, dp(20), 1f).apply { leftMargin = dp(7) })
        header.addView(brand)
        val description = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.rgb(159, 178, 208))
            maxLines = 3
            visibility = View.GONE
            setPadding(0, dp(9), 0, dp(2))
        }
        val open = TextView(this).apply {
            text = "Нажми, чтобы открыть VIX"
            textSize = 11f
            setTextColor(Color.rgb(111, 170, 255))
            visibility = View.GONE
            setPadding(0, dp(7), 0, 0)
            setOnClickListener { openAssistant() }
        }
        container.addView(header)
        container.addView(description)
        container.addView(open)
        container.setOnClickListener { toggleExpanded() }
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(2), 0, 0)
            addView(container, LinearLayout.LayoutParams(dp(184), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(6 + getSharedPreferences("vix_island_settings", MODE_PRIVATE).getInt("top_offset_dp", 0).coerceIn(-24, 80))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        runCatching {
            windowManager?.addView(outer, params)
            root = outer
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val cutoutRect = outer.rootWindowInsets?.displayCutout?.boundingRects?.maxByOrNull { it.width() * it.height() }
                if (cutoutRect != null) {
                    params.x = cutoutRect.centerX() - resources.displayMetrics.widthPixels / 2
                    windowManager?.updateViewLayout(outer, params)
                }
            }
            capsule = container
            dot = indicator
            title = label
            detail = description
            outer.tag = open
            outer.setTag(1, description)
            outer.setTag(2, open)
            startPulse()
        }.onFailure { stopSelf() }
    }

    private fun startPulse() {
        val indicator = dot ?: return
        pulseX = ObjectAnimator.ofFloat(indicator, View.SCALE_X, 0.86f, 1.16f).apply {
            duration = 760
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
            start()
        }
        pulseY = ObjectAnimator.ofFloat(indicator, View.SCALE_Y, 0.86f, 1.16f).apply {
            duration = 760
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
            start()
        }
    }

    private fun updateIsland(label: String, description: String) {
        title?.text = label
        detail?.text = description.ifBlank { "VIX Assistant активен" }
        val color = when (currentState) {
            "THINKING" -> Color.rgb(112, 175, 255)
            "SPEAKING" -> Color.rgb(84, 200, 255)
            "WORKING" -> Color.rgb(138, 157, 255)
            "ERROR" -> Color.rgb(255, 104, 122)
            else -> Color.rgb(57, 139, 255)
        }
        dot?.setTextColor(color)
        capsule?.invalidate()
    }

    private fun toggleExpanded() {
        expanded = !expanded
        val density = resources.displayMetrics.density
        val params = capsule?.layoutParams ?: return
        params.width = ((if (expanded) 292 else 184) * density).toInt()
        capsule?.layoutParams = params
        val description = root?.getTag(1) as? TextView
        val open = root?.getTag(2) as? TextView
        description?.visibility = if (expanded) View.VISIBLE else View.GONE
        open?.visibility = if (expanded) View.VISIBLE else View.GONE
    }

    private fun openAssistant() {
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        launch?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (launch != null) runCatching { startActivity(launch) }
    }

    private fun removeIsland() {
        pulseX?.cancel(); pulseX = null
        pulseY?.cancel(); pulseY = null
        root?.let { view -> runCatching { windowManager?.removeView(view) } }
        root = null
        capsule = null
        dot = null
        title = null
        detail = null
        expanded = false
    }

    override fun onDestroy() {
        removeIsland()
        windowManager = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
