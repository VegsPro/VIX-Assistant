package com.vegspro.vixassistant

import android.annotation.SuppressLint
import android.graphics.drawable.Icon
import android.content.Intent
import androidx.core.content.ContextCompat
import com.vegspro.vixassistant.R
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.vegspro.vixassistant.core.voice.WakeWordService
import com.vegspro.vixassistant.core.voice.VixVoiceInteractionService

class VixQuickSettingsTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val active = getSharedPreferences("vix_tile", MODE_PRIVATE).getBoolean("active", false)
        qsTile?.apply {
            state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "VIX Assistant"
            icon = Icon.createWithResource(this@VixQuickSettingsTile, R.drawable.ic_vix_tile)
            contentDescription = "Запустить голосовой разговор с VIX"
            if (Build.VERSION.SDK_INT >= 29) subtitle = if (active) "Остановить разговор" else "Начать разговор"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val prefs = getSharedPreferences("vix_tile", MODE_PRIVATE)
        val active = prefs.getBoolean("active", false)
        val action = if (active) WakeWordService.ACTION_TILE_STOP else WakeWordService.ACTION_TILE_START
        val serviceIntent = Intent(this, WakeWordService::class.java).setAction(action)
        runCatching { ContextCompat.startForegroundService(this, serviceIntent) }
        prefs.edit().putBoolean("active", !active).apply()
        qsTile?.apply {
            state = if (active) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
            icon = Icon.createWithResource(this@VixQuickSettingsTile, R.drawable.ic_vix_tile)
            if (Build.VERSION.SDK_INT >= 29) subtitle = if (active) "Начать разговор" else "Остановить разговор"
            updateTile()
        }
    }
}
