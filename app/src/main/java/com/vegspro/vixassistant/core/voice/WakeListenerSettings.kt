package com.vegspro.vixassistant.core.voice

import android.content.Context

class WakeListenerSettings(context: Context) {
    private val preferences = context.getSharedPreferences("vix_wake_settings", Context.MODE_PRIVATE)
    var enabled: Boolean
        get() = preferences.getBoolean("enabled", false)
        set(value) { preferences.edit().putBoolean("enabled", value).apply() }
}
