package com.cloudwrist.music.widget

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.cloudwrist.music.MainActivity
import com.cloudwrist.music.playback.MusicService

class CloudMusicQsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        val prefs = getSharedPreferences("cloudwrist_widget_state", Context.MODE_PRIVATE); val snapTitle = prefs.getString("title", "云腕音乐").orEmpty(); val snapPlaying = prefs.getBoolean("playing", false)
        val hasTrack = snapTitle.isNotBlank() && snapTitle != "云腕音乐"
        if (hasTrack) {
            val toggleIntent = Intent(this, MusicService::class.java).apply {
                action = MusicService.ACTION_WIDGET_TOGGLE
            }
            runCatching {
                ContextCompat.startForegroundService(this, toggleIntent)
            }.onFailure {
                runCatching { startService(toggleIntent) }
            }
            syncTileState(overridePlaying = !snapPlaying)
        } else {
            val launch = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(
                    this,
                    1088,
                    launch,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                runCatching { startActivityAndCollapse(pi) }
            } else {
                @Suppress("DEPRECATION")
                runCatching { startActivityAndCollapse(launch) }
            }
        }
    }

    private fun syncTileState(overridePlaying: Boolean? = null) {
        val tile = qsTile ?: return
        val prefs = getSharedPreferences("cloudwrist_widget_state", Context.MODE_PRIVATE); val snapTitle = prefs.getString("title", "云腕音乐").orEmpty(); val snapPlaying = prefs.getBoolean("playing", false)
        val playing = overridePlaying ?: snapPlaying
        tile.label = "云腕音乐"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                snapTitle.isNotBlank() && snapTitle != "云腕音乐" -> snapTitle
                playing -> "正在播放"
                else -> "点击续播"
            }
        }
        tile.state = if (playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    companion object {
        fun requestListeningState(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, CloudMusicQsTileService::class.java),
                )
            }
        }
    }
}
