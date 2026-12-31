package com.vegspro.vixassistant

import android.content.Context

/**
 * No custom overlay is used for the island.
 *
 * Infinix XOS owns Dynamic Bar rendering. VIX exposes its current background
 * state through its ongoing foreground-service notification instead of drawing
 * a TYPE_APPLICATION_OVERLAY window that flashes or fights the system UI.
 */
object VixIslandOverlay {
    fun update(context: Context, state: String, label: String, detail: String = "") {
        // Deliberately no-op: system Dynamic Bar is driven by the notification.
    }

    fun hide(context: Context) {
        // The system notification remains available while background wake is enabled.
    }
}
