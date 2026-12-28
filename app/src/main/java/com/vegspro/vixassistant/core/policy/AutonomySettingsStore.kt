package com.vegspro.vixassistant.core.policy

import android.content.Context

class AutonomySettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("vix_autonomy_settings", Context.MODE_PRIVATE)

    var mode: AutonomyMode
        get() = runCatching { AutonomyMode.valueOf(preferences.getString("mode", AutonomyMode.HIGH.name)!!) }.getOrDefault(AutonomyMode.HIGH)
        set(value) { preferences.edit().putString("mode", value.name).apply() }

    var maxRetriesPerStep: Int
        get() = preferences.getInt("max_retries", 2).coerceIn(0, 10)
        set(value) { preferences.edit().putInt("max_retries", value.coerceIn(0, 10)).apply() }

    fun isToolEnabled(toolId: String): Boolean = preferences.getBoolean("tool:$toolId", true)
    fun setToolEnabled(toolId: String, enabled: Boolean) { preferences.edit().putBoolean("tool:$toolId", enabled).apply() }

    fun categoryOverrides(): Map<ActionCategory, ActionPolicy> =
        ActionCategory.entries.mapNotNull { category ->
            val policy = preferences.getString("category:${category.name}", null)
                ?.let { runCatching { ActionPolicy.valueOf(it) }.getOrNull() }
            policy?.let { safePolicy ->
                val enforced = if (category == ActionCategory.HIGHLY_DESTRUCTIVE && safePolicy == ActionPolicy.ALLOW_AUTOMATICALLY) ActionPolicy.ASK_EVERY_TIME else safePolicy
                category to enforced
            }
        }.toMap()

    fun setCategoryOverrides(overrides: Map<ActionCategory, ActionPolicy>) {
        val editor = preferences.edit()
        preferences.all.keys.filter { it.startsWith("category:") }.forEach(editor::remove)
        overrides.forEach { (category, policy) -> editor.putString("category:${category.name}", policy.name) }
        editor.apply()
    }
}
