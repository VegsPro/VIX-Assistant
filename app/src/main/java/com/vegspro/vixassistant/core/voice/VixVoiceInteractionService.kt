package com.vegspro.vixassistant.core.voice

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.service.voice.VoiceInteractionService

/**
 * Native Android assistant entry point. The system owns and displays the session window;
 * VIX never requests SYSTEM_ALERT_WINDOW and never draws over apps with WindowManager.
 */
class VixVoiceInteractionService : VoiceInteractionService() {
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_SHOW -> {
                    val args = Bundle().apply {
                        putString(EXTRA_STATUS, intent.getStringExtra(EXTRA_STATUS) ?: "Слушаю…")
                        putBoolean(EXTRA_START_LISTENING, intent.getBooleanExtra(EXTRA_START_LISTENING, false))
                    }
                    showSession(args, 0)
                }
                ACTION_HIDE -> sendBroadcast(Intent(ACTION_SESSION_HIDE).setPackage(packageName))
            }
        }
    }
    private var registered = false

    override fun onReady() {
        super.onReady()
        if (!registered) {
            val filter = IntentFilter().apply {
                addAction(ACTION_SHOW)
                addAction(ACTION_HIDE)
            }
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else @Suppress("DEPRECATION") registerReceiver(receiver, filter)
            registered = true
        }
    }

    override fun onShutdown() {
        if (registered) {
            runCatching { unregisterReceiver(receiver) }
            registered = false
        }
        super.onShutdown()
    }

    companion object {
        const val ACTION_SHOW = "com.vegspro.vixassistant.voice.SHOW_SYSTEM_SESSION"
        const val ACTION_UPDATE = "com.vegspro.vixassistant.voice.UPDATE_SYSTEM_SESSION"
        const val ACTION_HIDE = "com.vegspro.vixassistant.voice.HIDE_SYSTEM_SESSION"
        const val ACTION_SESSION_HIDE = "com.vegspro.vixassistant.voice.SESSION_HIDE"
        const val EXTRA_STATUS = "status"
        const val EXTRA_START_LISTENING = "start_listening"
        const val EXTRA_DETAIL = "detail"
        const val EXTRA_LEVEL = "audio_level"

        fun show(context: Context, status: String = "Слушаю…", startListening: Boolean = false) {
            context.sendBroadcast(
                Intent(ACTION_SHOW).setPackage(context.packageName)
                    .putExtra(EXTRA_STATUS, status)
                    .putExtra(EXTRA_START_LISTENING, startListening)
            )
        }

        fun update(context: Context, status: String, detail: String? = null, level: Float? = null) {
            val update = Intent(ACTION_UPDATE).setPackage(context.packageName)
                .putExtra(EXTRA_STATUS, status).putExtra(EXTRA_DETAIL, detail)
            if (level != null) update.putExtra(EXTRA_LEVEL, level.coerceIn(0f, 1f))
            context.sendBroadcast(update)
        }

        fun hide(context: Context) {
            context.sendBroadcast(Intent(ACTION_HIDE).setPackage(context.packageName))
        }
    }
}
