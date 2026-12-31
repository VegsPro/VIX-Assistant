package com.vegspro.vixassistant

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.ComposeView

/**
 * Lightweight VIX status island. It is intentionally separate from the assistant
 * activity so it can remain visible while the app is minimized.
 */
object VixIslandOverlay {
    private const val ACTION_UPDATE = "com.vegspro.vixassistant.island.UPDATE"
    private const val ACTION_HIDE = "com.vegspro.vixassistant.island.HIDE"

    fun update(context: Context, state: String, label: String, detail: String = "") {
        if (!Settings.canDrawOverlays(context)) return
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
    private var islandState by mutableStateOf("LISTENING")
    private var islandLabel by mutableStateOf("Слушаю")
    private var islandDetail by mutableStateOf("")
    private var expanded by mutableStateOf(false)
    private var windowManager: WindowManager? = null
    private var islandView: ComposeView? = null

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
                islandState = intent.getStringExtra("state") ?: "LISTENING"
                islandLabel = intent.getStringExtra("label") ?: "Слушаю"
                islandDetail = intent.getStringExtra("detail").orEmpty()
                if (Settings.canDrawOverlays(this)) showIsland() else stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun showIsland() {
        if (islandView != null) return
        val density = resources.displayMetrics.density
        val view = ComposeView(this).apply {
            setContent {
                VixIslandCapsule(
                    state = islandState,
                    label = islandLabel,
                    detail = islandDetail,
                    expanded = expanded,
                    onToggle = { expanded = !expanded },
                    onOpen = {
                        val launch = packageManager.getLaunchIntentForPackage(packageName)
                        launch?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        if (launch != null) runCatching { startActivity(launch) }
                    }
                )
            }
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
            y = (6 * density).toInt()
        }
        runCatching {
            windowManager?.addView(view, params)
            islandView = view
        }.onFailure { stopSelf() }
    }

    private fun removeIsland() {
        islandView?.let { view -> runCatching { windowManager?.removeView(view) } }
        islandView = null
        expanded = false
    }

    override fun onDestroy() {
        removeIsland()
        windowManager = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

@Composable
private fun VixIslandCapsule(
    state: String,
    label: String,
    detail: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "vix-island-pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.82f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(tween(720), RepeatMode.Reverse),
        label = "vix-island-pulse-scale"
    )
    val accent = when (state) {
        "THINKING" -> Color(0xFF70AFFF)
        "SPEAKING" -> Color(0xFF54C8FF)
        "WORKING" -> Color(0xFF8A9DFF)
        "ERROR" -> Color(0xFFFF687A)
        else -> Color(0xFF398BFF)
    }
    Surface(
        modifier = Modifier
            .padding(top = 2.dp)
            .width(if (expanded) 292.dp else 184.dp)
            .animateContentSize(tween(360))
            .clickable { onToggle() },
        shape = RoundedCornerShape(if (expanded) 25.dp else 28.dp),
        color = Color(0xF20A101D),
        border = BorderStroke(1.dp, Color(0xAA244B7D)),
        shadowElevation = 12.dp
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = if (expanded) 12.dp else 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Box(
                    Modifier
                        .size(11.dp)
                        .scale(if (state == "IDLE") 1f else pulse)
                        .background(accent, CircleShape)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    label,
                    color = Color(0xFFF0F5FF),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!expanded) {
                    Spacer(Modifier.width(8.dp))
                    Text("VIX", color = Color(0xFF7FAFEF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            AnimatedVisibility(visible = expanded) {
                Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    Text(
                        detail.ifBlank { "VIX Assistant активен" },
                        color = Color(0xFF9FB2D0),
                        fontSize = 12.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Нажми, чтобы открыть VIX",
                        Modifier.fillMaxWidth().padding(top = 8.dp).clickable { onOpen() },
                        color = Color(0xFF6FAAFF),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
