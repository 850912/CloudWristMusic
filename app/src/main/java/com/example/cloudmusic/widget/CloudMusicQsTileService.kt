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
        val snap = com.cloudwrist.music.playback.WidgetStateStore.load(this)
        val hasTrack = snap.title.isNotBlank() && snap.title != "云腕音乐"
        if (hasTrack) {
            MusicService.dispatchControlAction(this, MusicService.ACTION_WIDGET_TOGGLE)
            syncTileState()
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

    private fun syncTileState() {
        val tile = qsTile ?: return
        val snap = com.cloudwrist.music.playback.WidgetStateStore.load(this)
        tile.label = "云腕音乐"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                snap.title.isNotBlank() && snap.title != "云腕音乐" -> snap.title
                snap.isPlaying -> "正在播放"
                else -> "点击续播"
            }
        }
        tile.state = if (snap.isPlaying) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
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
