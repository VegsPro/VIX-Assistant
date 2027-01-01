package com.vegspro.vixassistant

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.vegspro.vixassistant.core.voice.VixVoiceInteractionService

/**
 * Quick Settings entry point for the native Android voice-interaction session.
 * It deliberately does not launch MainActivity: the system-owned VIX assistant
 * surface is shown over the current app instead.
 */
class VixQuickSettingsTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "VIX Assistant"
            contentDescription = "Вызвать голосовой ассистент VIX"
            if (android.os.Build.VERSION.SDK_INT >= 29) subtitle = "Открыть ассистента"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        // VoiceInteractionService receives this package-scoped broadcast and
        // calls showSession(), which displays the native assistant UI in place.
        VixVoiceInteractionService.show(this, "Слушаю…")
        qsTile?.apply {
            state = Tile.STATE_ACTIVE
            updateTile()
        }
    }
}
