/*
 * OneCraft — Android Quick Settings Tile for Play / Pause
 */
package com.tanmaydatta.onecraft.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.tanmaydatta.onecraft.MainActivity
import com.tanmaydatta.onecraft.widget.OneCraftWidgetActions

class OneCraftQuickSettingsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val handled = OneCraftMediaSessionService.dispatchWidgetCommand(
            OneCraftWidgetActions.ACTION_WIDGET_PLAY_PAUSE,
        )
        if (!handled) {
            val launch = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(OneCraftWidgetActions.EXTRA_DEEP_LINK_TOOL, OneCraftWidgetActions.TOOL_NOW_PLAYING)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this,
                    4001,
                    launch,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(launch)
            }
            return
        }
        refreshTile(overridePlaying = !readIsPlaying())
    }

    private fun readIsPlaying(): Boolean {
        if (OneCraftMediaSessionService.isActivelyPlaying()) return true
        val prefs = getSharedPreferences("onecraft_widget_state", Context.MODE_PRIVATE)
        return prefs.getBoolean("is_playing", false)
    }

    private fun refreshTile(overridePlaying: Boolean? = null) {
        val tile = qsTile ?: return
        val prefs = getSharedPreferences("onecraft_widget_state", Context.MODE_PRIVATE)
        val isPlaying = overridePlaying ?: readIsPlaying()
        val trackTitle = prefs.getString("title", "OneCraft").orEmpty().ifBlank { "OneCraft" }

        tile.state = if (isPlaying) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = if (isPlaying) "Pause" else "Play"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = trackTitle
        }
        tile.updateTile()
    }
}
