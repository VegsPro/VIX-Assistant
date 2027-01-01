package com.vegspro.vixassistant

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.vegspro.vixassistant.core.voice.TimerStore
import java.util.Locale

/**
 * Compact VIX live island.
 *
 * Uses a normal application overlay only after the user grants Android's
 * "display over other apps" permission. It never steals focus or resizes the
 * underlying app. The Vivo Origin Island package trick from SimpMusic is not
 * portable to other OEMs, so this is a package-independent implementation.
 */
object VixIslandOverlay {
    private const val BLUE = 0xFF398BFF.toInt()
    private const val PANEL = 0xF20C1423.toInt()
    private const val TEXT = 0xFFEAF1FF.toInt()
    private const val MUTED = 0xFF91A4C2.toInt()
    private val handler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var root: LinearLayout? = null
    private var titleView: TextView? = null
    private var detailView: TextView? = null
    private var timerView: TextView? = null
    private var actionButton: Button? = null
    private var stopButton: Button? = null
    private var currentState = "HIDDEN"
    private var currentLabel = ""
    private var currentDetail = ""
    private var timerId: Long? = null
    private var timerPaused = false
    private var transientHideAt = 0L
    private var attached = false
    private var appContext: Context? = null
    private var tickRunning = false

    fun canShow(context: Context): Boolean =
        Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(context)

    fun permissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))

    @Synchronized
    fun update(context: Context, state: String, label: String, detail: String = "") {
        onMain {
            appContext = context.applicationContext
            currentState = state.uppercase(Locale.ROOT)
            currentLabel = label
            currentDetail = detail
            timerId = null
            transientHideAt = if (currentState in setOf("IDLE", "HIDDEN", "DONE", "ERROR")) System.currentTimeMillis() + 2600L else 0L
            render(context)
            scheduleTick()
        }
    }

    @Synchronized
    fun showTimer(context: Context) {
        onMain {
            appContext = context.applicationContext
            val timers = TimerStore(context).all()
            val timer = timers.firstOrNull() ?: run {
                if (currentState == "TIMER") hide(context)
                return@onMain
            }
            timerId = timer.id
            timerPaused = timer.paused
            currentState = "TIMER"
            currentLabel = timer.label
            currentDetail = if (timers.size > 1) "Таймер ${1} из ${timers.size}" else "Таймер"
            transientHideAt = 0L
            render(context)
            scheduleTick()
        }
    }

    @Synchronized
    fun hide(context: Context) {
        onMain {
            currentState = "HIDDEN"
            timerId = null
            transientHideAt = 0L
            removeView()
            stopTick()
        }
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else handler.post(block)
    }

    private fun render(context: Context) {
        if (!canShow(context)) return
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val view = root ?: buildView(context).also { root = it }
        val timer = currentState == "TIMER"
        titleView?.text = when (currentState) {
            "LISTENING" -> "Слушаю"
            "THINKING" -> "Думаю"
            "WORKING" -> "Выполняю"
            "SPEAKING" -> "Говорю"
            "WAITING" -> "Жду подтверждения"
            "TIMER" -> currentLabel.ifBlank { "Таймер" }
            "ERROR" -> "Нужна помощь"
            "IDLE" -> currentLabel.ifBlank { "VIX готов" }
            else -> currentLabel.ifBlank { "VIX" }
        }
        detailView?.text = currentDetail.take(110)
        detailView?.visibility = if (currentDetail.isBlank()) View.GONE else View.VISIBLE
        timerView?.visibility = if (timer) View.VISIBLE else View.GONE
        actionButton?.visibility = if (timer) View.VISIBLE else View.GONE
        stopButton?.visibility = if (timer) View.VISIBLE else View.GONE
        actionButton?.text = if (timerPaused) "▶" else "Ⅱ"
        if (!attached) {
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT.coerceAtMost(dp(context, 330)),
                WindowManager.LayoutParams.WRAP_CONTENT,
                if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = dp(context, 5)
                horizontalMargin = 0.02f
            }
            runCatching { wm.addView(view, params); attached = true }
        } else {
            runCatching { wm.updateViewLayout(view, view.layoutParams) }
        }
    }

    private fun buildView(context: Context): LinearLayout {
        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(context, 14), dp(context, 9), dp(context, 14), dp(context, 9))
            background = GradientDrawable().apply {
                setColor(PANEL)
                cornerRadius = dp(context, 22).toFloat()
                setStroke(dp(context, 1), 0x66398BFF)
            }
        }
        val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; orientation = LinearLayout.HORIZONTAL }
        val dot = TextView(context).apply {
            text = "●"
            textSize = 13f
            setTextColor(BLUE)
            setPadding(0, 0, dp(context, 9), 0)
        }
        val labels = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        titleView = TextView(context).apply { textSize = 13f; setTextColor(TEXT); typeface = Typeface.DEFAULT_BOLD; maxLines = 1 }
        detailView = TextView(context).apply { textSize = 10f; setTextColor(MUTED); maxLines = 1 }
        timerView = TextView(context).apply { textSize = 16f; setTextColor(TEXT); typeface = Typeface.MONOSPACE; setPadding(dp(context, 10), 0, dp(context, 5), 0) }
        actionButton = Button(context).apply {
            textSize = 13f; minWidth = dp(context, 38); minimumWidth = dp(context, 38); minHeight = dp(context, 34); minimumHeight = dp(context, 34)
            setPadding(0, 0, 0, 0); setTextColor(TEXT); backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF1B2B43.toInt())
            setOnClickListener { toggleTimer(context) }
        }
        stopButton = Button(context).apply {
            text = "×"; textSize = 16f; minWidth = dp(context, 38); minimumWidth = dp(context, 38); minHeight = dp(context, 34); minimumHeight = dp(context, 34)
            setPadding(0, 0, 0, 0); setTextColor(TEXT); backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF27354A.toInt())
            setOnClickListener { stopTimer(context) }
        }
        labels.addView(titleView)
        labels.addView(detailView)
        row.addView(dot)
        row.addView(labels)
        row.addView(timerView)
        row.addView(actionButton)
        row.addView(stopButton)
        outer.addView(row)
        outer.setOnClickListener {
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (launch != null) runCatching { context.startActivity(launch) }
        }
        return outer
    }

    private fun toggleTimer(context: Context) {
        val id = timerId ?: return
        val store = TimerStore(context)
        val timer = store.all().firstOrNull { it.id == id } ?: return
        if (timer.paused) store.resume(id.toString()) else store.pause(id.toString())
        showTimer(context)
    }

    private fun stopTimer(context: Context) {
        val id = timerId ?: return
        val timer = TimerStore(context).all().firstOrNull { it.id == id } ?: return
        TimerStore(context).cancel(id.toString())
        showTimer(context)
    }

    private fun scheduleTick() {
        if (tickRunning) return
        tickRunning = true
        handler.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            val context = appContext ?: run { stopTick(); return }
            if (currentState == "TIMER") {
                val timer = TimerStore(context).all().firstOrNull { it.id == timerId }
                if (timer == null) {
                    showTimer(context)
                    return
                }
                timerPaused = timer.paused
                val left = if (timer.paused) timer.remainingMs else (timer.deadline - System.currentTimeMillis()).coerceAtLeast(0L)
                timerView?.text = formatDuration(left)
                actionButton?.text = if (timerPaused) "▶" else "Ⅱ"
                if (!timer.paused && left <= 0L) {
                    showTimer(context)
                } else handler.postDelayed(this, 1000L)
            } else if (transientHideAt > 0L && System.currentTimeMillis() >= transientHideAt) {
                hide(context)
            } else if (currentState != "HIDDEN") {
                handler.postDelayed(this, 1000L)
            } else stopTick()
        }
    }

    private fun formatDuration(ms: Long): String {
        val total = (ms.coerceAtLeast(0L) + 999L) / 1000L
        val h = total / 3600L; val m = (total % 3600L) / 60L; val s = total % 60L
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.ROOT, "%d:%02d", m, s)
    }

    private fun stopTick() {
        tickRunning = false
        handler.removeCallbacks(tick)
    }

    private fun removeView() {
        val view = root
        if (attached && view != null) runCatching { windowManager?.removeView(view) }
        attached = false
    }

    private fun dp(context: Context, value: Int): Int = (value * context.resources.displayMetrics.density).toInt()
}
