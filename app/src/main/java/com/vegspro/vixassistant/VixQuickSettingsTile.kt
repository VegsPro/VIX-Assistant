package com.vegspro.vixassistant

import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Ask Android to invoke the currently selected VoiceInteractionService.
 * ACTION_ASSIST is routed by the OS to the default assistant and does not
 * bring VIX's launcher Activity to the foreground.
 */
class VixQuickSettingsTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "VIX Assistant"
            contentDescription = "Вызвать голосового ассистента"
            if (android.os.Build.VERSION.SDK_INT >= 29) subtitle = "Слушать"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val assist = Intent(Intent.ACTION_ASSIST).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(android.app.PendingIntent.getActivity(
                this, 0, assist, android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            ))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(assist)
        }
        qsTile?.apply {
            state = Tile.STATE_ACTIVE
            updateTile()
        }
    }
}
