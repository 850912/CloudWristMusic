package com.cloudwrist.music.widget

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.cloudwrist.music.MainActivity
import com.cloudwrist.music.R
import com.cloudwrist.music.playback.WidgetStateStore

/**
 * Wear OS Watch Face Complication (SHORT_TEXT & LONG_TEXT) showing the currently playing track
 * right on the watch face with one-tap launch into CloudWristMusic (push-updated, 0 background polling).
 */
class CloudMusicComplicationService : SuspendingComplicationDataSourceService() {

    private fun openAppPendingIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        43011,
        Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val icon = MonochromaticImage.Builder(Icon.createWithResource(this, R.drawable.ic_widget_play)).build()
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                text = PlainComplicationText.Builder("云腕音乐").build(),
                contentDescription = PlainComplicationText.Builder("云腕音乐播放控制").build(),
            )
                .setMonochromaticImage(icon)
                .build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
                text = PlainComplicationText.Builder("云腕音乐 · 正在播放").build(),
                contentDescription = PlainComplicationText.Builder("云腕音乐当前播放曲目").build(),
            )
                .setTitle(PlainComplicationText.Builder("轻触打开播放器").build())
                .setMonochromaticImage(icon)
                .build()
            else -> null
        }
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val snap = WidgetStateStore.load(this)
        val iconRes = if (snap.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
        val icon = MonochromaticImage.Builder(Icon.createWithResource(this, iconRes)).build()
        val tapIntent = openAppPendingIntent()
        val displayTitle = snap.title.takeIf { it.isNotBlank() && it != "选择一首歌" } ?: "云腕音乐"
        val displayArtist = snap.artist.ifBlank { if (snap.isPlaying) "播放中" else "点击续播" }

        return when (request.complicationType) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                text = PlainComplicationText.Builder(displayTitle.take(12)).build(),
                contentDescription = PlainComplicationText.Builder("$displayTitle - $displayArtist").build(),
            )
                .setTitle(PlainComplicationText.Builder(if (snap.isPlaying) "播放中" else "云腕").build())
                .setMonochromaticImage(icon)
                .setTapAction(tapIntent)
                .build()

            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
                text = PlainComplicationText.Builder(displayTitle).build(),
                contentDescription = PlainComplicationText.Builder("$displayTitle - $displayArtist").build(),
            )
                .setTitle(PlainComplicationText.Builder(displayArtist).build())
                .setMonochromaticImage(icon)
                .setTapAction(tapIntent)
                .build()

            else -> null
        }
    }

    companion object {
        fun requestUpdate(context: Context) {
            runCatching {
                val app = context.applicationContext
                ComplicationDataSourceUpdateRequester.create(
                    app,
                    ComponentName(app, CloudMusicComplicationService::class.java),
                ).requestUpdateAll()
            }
        }
    }
}
