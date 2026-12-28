package com.vegspro.vixassistant.core.policy

import android.content.Context

class AutonomySettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("vix_autonomy_settings", Context.MODE_PRIVATE)

    var mode: AutonomyMode
        get() = runCatching { AutonomyMode.valueOf(preferences.getString("mode", AutonomyMode.HIGH.name)!!) }.getOrDefault(AutonomyMode.HIGH)
        set(value) { preferences.edit().putString("mode", value.name).apply() }

    fun isToolEnabled(toolId: String): Boolean = preferences.getBoolean("tool:$toolId", true)
    fun setToolEnabled(toolId: String, enabled: Boolean) { preferences.edit().putBoolean("tool:$toolId", enabled).apply() }

    fun categoryOverrides(): Map<ActionCategory, ActionPolicy> =
        ActionCategory.entries.mapNotNull { category ->
            val policy = preferences.getString("category:${category.name}", null)
                ?.let { runCatching { ActionPolicy.valueOf(it) }.getOrNull() }
            policy?.let { category to it }
        }.toMap()

    fun setCategoryOverrides(overrides: Map<ActionCategory, ActionPolicy>) {
        val editor = preferences.edit()
        preferences.all.keys.filter { it.startsWith("category:") }.forEach(editor::remove)
        overrides.forEach { (category, policy) -> editor.putString("category:${category.name}", policy.name) }
        editor.apply()
    }
}
