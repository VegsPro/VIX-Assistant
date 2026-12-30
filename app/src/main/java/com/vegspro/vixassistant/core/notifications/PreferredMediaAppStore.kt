package com.vegspro.vixassistant.core.notifications

import android.content.Context

/** Remembers the music app explicitly selected by the user. */
class PreferredMediaAppStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("vix_preferred_media_app", Context.MODE_PRIVATE)

    data class PreferredApp(val packageName: String, val label: String)

    fun get(): PreferredApp? {
        val packageName = prefs.getString("package_name", null)?.trim().orEmpty()
        if (packageName.isBlank()) return null
        return PreferredApp(packageName, prefs.getString("label", packageName)?.trim().orEmpty().ifBlank { packageName })
    }

    fun remember(packageName: String, label: String) {
        if (packageName.isBlank()) return
        prefs.edit()
            .putString("package_name", packageName)
            .putString("label", label.trim().ifBlank { packageName })
            .apply()
    }

    fun clear() {
        prefs.edit().remove("package_name").remove("label").apply()
    }
}
