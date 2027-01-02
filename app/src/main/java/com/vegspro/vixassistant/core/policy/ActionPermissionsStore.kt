package com.vegspro.vixassistant.core.policy

import android.content.Context

/**
 * Independent allow-list for Dialogue and Agent modes.
 * The check is performed by AssistantEngine, not merely by the settings UI.
 */
class ActionPermissionsStore(context: Context) {
    private val preferences = context.getSharedPreferences("vix_action_permissions", Context.MODE_PRIVATE)

    enum class Mode(val key: String) { DIALOG("dialog"), AGENT("agent") }

    fun isAllowed(mode: Mode, toolId: String): Boolean =
        preferences.getBoolean("${mode.key}:$toolId", true)

    fun setAllowed(mode: Mode, toolId: String, allowed: Boolean) {
        preferences.edit().putBoolean("${mode.key}:$toolId", allowed).apply()
    }

    fun setAll(mode: Mode, toolIds: Collection<String>, allowed: Boolean) {
        val editor = preferences.edit()
        toolIds.forEach { editor.putBoolean("${mode.key}:$it", allowed) }
        editor.apply()
    }

    fun copy(from: Mode, to: Mode, toolIds: Collection<String>) {
        val editor = preferences.edit()
        toolIds.forEach { id -> editor.putBoolean("${to.key}:$id", isAllowed(from, id)) }
        editor.apply()
    }

    fun snapshot(mode: Mode, toolIds: Collection<String>): Map<String, Boolean> =
        toolIds.associateWith { isAllowed(mode, it) }
}
