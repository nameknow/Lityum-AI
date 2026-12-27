package com.lityum.ai.overlay

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class LityumTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        if (!Settings.canDrawOverlays(this)) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(
                    this, 0, permIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(permIntent)
            }
            return
        }

        if (FloatingOverlayService.isRunning.value) {
            FloatingOverlayService.stop(this)
        } else {
            FloatingOverlayService.start(this, autoStartVoice = false)
        }
        syncTileState()
    }

    private fun syncTileState() {
        val tile = qsTile ?: return
        tile.state = if (FloatingOverlayService.isRunning.value) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Lityum AI"
        tile.updateTile()
    }
}
