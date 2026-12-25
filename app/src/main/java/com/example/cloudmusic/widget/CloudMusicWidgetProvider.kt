package com.cloudwrist.music.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.widget.RemoteViews
import com.cloudwrist.music.MainActivity
import com.cloudwrist.music.R
import com.cloudwrist.music.playback.MusicService
import com.cloudwrist.music.playback.WidgetPlaybackSnapshot
import com.cloudwrist.music.playback.WidgetStateStore

class CloudMusicWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val snapshot = WidgetStateStore.load(context)
        val views = buildRemoteViews(context, snapshot)
        appWidgetManager.updateAppWidget(appWidgetIds, views)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TOGGLE -> MusicService.dispatchControlAction(context, MusicService.ACTION_WIDGET_TOGGLE)
            ACTION_PREV -> MusicService.dispatchControlAction(context, MusicService.ACTION_WIDGET_PREV)
            ACTION_NEXT -> MusicService.dispatchControlAction(context, MusicService.ACTION_WIDGET_NEXT)
        }
    }

    companion object {
        const val ACTION_TOGGLE = "com.cloudwrist.music.widget.ACTION_TOGGLE"
        const val ACTION_PREV = "com.cloudwrist.music.widget.ACTION_PREV"
        const val ACTION_NEXT = "com.cloudwrist.music.widget.ACTION_NEXT"

        @Volatile private var cachedBgKey: Long = Long.MIN_VALUE
        @Volatile private var cachedBgBitmap: Bitmap? = null
        private val bgLock = Any()

        fun requestUpdate(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(app, CloudMusicWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val snapshot = WidgetStateStore.load(app)
            val views = buildRemoteViews(app, snapshot)
            manager.updateAppWidget(ids, views)
        }

        private fun buildGradientBackground(topColor: Int, bottomColor: Int): Bitmap {
            val key = (topColor.toLong() shl 32) or (bottomColor.toLong() and 0xFFFFFFFFL)
            synchronized(bgLock) {
                val existing = cachedBgBitmap
                if (existing != null && !existing.isRecycled && cachedBgKey == key) {
                    return existing
                }
            }
            val w = 480
            val h = 220
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())
            val radius = 44f

            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, w.toFloat(), h.toFloat(),
                    topColor, bottomColor,
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRoundRect(rect, radius, radius, fillPaint)

            // Soft top-left ambient glow
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w * 0.18f, h * 0.15f, w * 0.55f,
                    Color.argb(42, 255, 255, 255),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRoundRect(rect, radius, radius, glowPaint)

            // Subtle frosted glass border
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    Color.argb(68, 255, 255, 255),
                    Color.argb(20, 255, 255, 255),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRoundRect(RectF(1f, 1f, w - 1f, h - 1f), radius, radius, borderPaint)
            synchronized(bgLock) {
                cachedBgKey = key
                cachedBgBitmap = bmp
            }
            return bmp
        }

        private fun buildRemoteViews(
            context: Context,
            snapshot: WidgetPlaybackSnapshot,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_cloud_music)
            views.setTextViewText(R.id.widget_title, snapshot.title)
            views.setTextViewText(R.id.widget_artist, snapshot.artist)
            if (snapshot.currentLyric.isNotBlank()) {
                views.setViewVisibility(R.id.widget_lyric, android.view.View.VISIBLE)
                views.setTextViewText(R.id.widget_lyric, "♪ ${snapshot.currentLyric}")
            } else {
                views.setViewVisibility(R.id.widget_lyric, android.view.View.GONE)
            }
            views.setImageViewResource(
                R.id.widget_play_pause,
                if (snapshot.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
            )

            val coverBmp = WidgetStateStore.loadCoverBitmap(context)
            if (coverBmp != null) {
                views.setImageViewBitmap(R.id.widget_cover, coverBmp)
            } else {
                views.setImageViewResource(R.id.widget_cover, R.mipmap.ic_launcher)
            }
            views.setImageViewBitmap(
                R.id.widget_bg_image,
                buildGradientBackground(snapshot.bgTopColor, snapshot.bgBottomColor),
            )

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openAppPi = PendingIntent.getActivity(
                context,
                100,
                openAppIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            views.setOnClickPendingIntent(R.id.widget_header, openAppPi)

            val heartbeatIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_OPEN_ROUTE, "netease/heartbeat")
            }
            val heartbeatPi = PendingIntent.getActivity(
                context,
                101,
                heartbeatIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            views.setOnClickPendingIntent(R.id.widget_heartbeat, heartbeatPi)

            views.setOnClickPendingIntent(R.id.widget_prev, broadcastPi(context, ACTION_PREV, 102))
            views.setOnClickPendingIntent(R.id.widget_play_pause, broadcastPi(context, ACTION_TOGGLE, 103))
            views.setOnClickPendingIntent(R.id.widget_next, broadcastPi(context, ACTION_NEXT, 104))
            return views
        }

        private fun broadcastPi(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, CloudMusicWidgetProvider::class.java).setAction(action)
            return PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}
