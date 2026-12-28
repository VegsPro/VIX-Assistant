package com.vegspro.vixassistant.core.policy

import android.content.Context

class AutonomySettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("vix_autonomy_settings", Context.MODE_PRIVATE)

    var mode: AutonomyMode
        get() = runCatching { AutonomyMode.valueOf(preferences.getString("mode", AutonomyMode.HIGH.name)!!) }.getOrDefault(AutonomyMode.HIGH)
        set(value) { preferences.edit().putString("mode", value.name).apply() }

    fun isToolEnabled(toolId: String): Boolean = preferences.getBoolean("tool:$toolId", true)
    fun setToolEnabled(toolId: String, enabled: Boolean) { preferences.edit().putBoolean("tool:$toolId", enabled).apply() }
}