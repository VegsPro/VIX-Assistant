package com.vegspro.vixassistant

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.content.Intent
import android.app.PendingIntent
import androidx.core.content.ContextCompat
import com.vegspro.vixassistant.R
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.vegspro.vixassistant.core.voice.WakeWordService

class VixQuickSettingsTile : TileService() {
    private fun enlargedTileIcon(): Icon {
        val source = BitmapFactory.decodeResource(resources, R.drawable.ic_vix_tile)
            ?: return Icon.createWithResource(this, R.drawable.ic_vix_tile)
        var left = source.width
        var top = source.height
        var right = -1
        var bottom = -1
        for (y in 0 until source.height) for (x in 0 until source.width) {
            if (android.graphics.Color.alpha(source.getPixel(x, y)) > 8) {
                left = minOf(left, x); top = minOf(top, y)
                right = maxOf(right, x); bottom = maxOf(bottom, y)
            }
        }
        if (right < left || bottom < top) return Icon.createWithResource(this, R.drawable.ic_vix_tile)
        val padX = ((right - left + 1) * 0.035f).toInt()
        val padY = ((bottom - top + 1) * 0.035f).toInt()
        val cropLeft = (left - padX).coerceAtLeast(0)
        val cropTop = (top - padY).coerceAtLeast(0)
        val cropRight = (right + padX + 1).coerceAtMost(source.width)
        val cropBottom = (bottom + padY + 1).coerceAtMost(source.height)
        val cropped = Bitmap.createBitmap(source, cropLeft, cropTop, cropRight - cropLeft, cropBottom - cropTop)
        if (cropped !== source) source.recycle()
        return Icon.createWithBitmap(cropped)
    }

    override fun onStartListening() {
        super.onStartListening()
        val active = getSharedPreferences("vix_tile", MODE_PRIVATE).getBoolean("active", false)
        qsTile?.apply {
            state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "VIX Assistant"
            icon = enlargedTileIcon()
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
            icon = enlargedTileIcon()
            if (Build.VERSION.SDK_INT >= 29) subtitle = if (active) "Начать разговор" else "Остановить разговор"
            updateTile()
        }
        // Collapse the shade only on start. Stopping leaves Quick Settings open.
        if (!active) {
            // Use an isolated task affinity so finishing this invisible trampoline
            // returns to Quick Settings instead of revealing MainActivity underneath.
            val collapseIntent = Intent(this, VixTileCollapseActivity::class.java)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
            collapseQuickSettings(collapseIntent)
        }
    }

    /**
     * API 34+ requires the PendingIntent overload. Older Android versions only
     * expose the Intent overload, so suppress the matching Android Lint issue
     * locally rather than suppressing Kotlin's unrelated deprecation warning.
     */
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun collapseQuickSettings(intent: Intent) {
        if (Build.VERSION.SDK_INT >= 34) {
            val pending = PendingIntent.getActivity(
                this, 731, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pending)
        } else {
            startActivityAndCollapse(intent)
        }
    }

}