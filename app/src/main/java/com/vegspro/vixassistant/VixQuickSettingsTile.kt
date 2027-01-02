package com.vegspro.vixassistant

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.vegspro.vixassistant.core.voice.VixAssistantOverlayService

class VixQuickSettingsTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val active = getSharedPreferences("vix_overlay", MODE_PRIVATE).getBoolean("visible", false)
        qsTile?.apply {
            state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "VIX Assistant"
            contentDescription = "Показать голосовой интерфейс VIX"
            if (android.os.Build.VERSION.SDK_INT >= 29) subtitle = if (active) "Скрыть" else "Показать"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (!Settings.canDrawOverlays(this)) {
            val permissionIntent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            @Suppress("DEPRECATION")
            startActivityAndCollapse(permissionIntent)
            return
        }

        val prefs = getSharedPreferences("vix_overlay", MODE_PRIVATE)
        val active = prefs.getBoolean("visible", false)
        val action = if (active) VixAssistantOverlayService.ACTION_HIDE else VixAssistantOverlayService.ACTION_SHOW
        val serviceIntent = Intent(this, VixAssistantOverlayService::class.java).setAction(action)
        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(serviceIntent)
        else startService(serviceIntent)

        qsTile?.apply {
            state = if (active) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
            if (android.os.Build.VERSION.SDK_INT >= 29) subtitle = if (active) "Показать" else "Скрыть"
            updateTile()
        }
    }
}
