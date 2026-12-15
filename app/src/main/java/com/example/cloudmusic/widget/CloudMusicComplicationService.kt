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
import androidx.wear.watchface.complications.data.PhotoImageComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.cloudwrist.music.MainActivity
import com.cloudwrist.music.R
import com.cloudwrist.music.playback.WidgetStateStore

/**
 * Wear OS 5/6 Watch Face Complication provider for CloudWristMusic.
 * - PHOTO_IMAGE: supplies the 450x450 Gaussian-blurred album cover or Monet fluid gradient
 *   backdrop to the companion Wear OS WFF Watch Face (`CloudWristWatchFace`).
 * - LONG_TEXT / SHORT_TEXT: supplies active track title, artist, play/pause icon, and tap-to-open.
 */
class CloudMusicComplicationService : SuspendingComplicationDataSourceService() {

    private fun launchPendingIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        701,
        Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val icon = MonochromaticImage.Builder(Icon.createWithResource(this, R.drawable.ic_widget_play)).build()
        return when (type) {
            ComplicationType.PHOTO_IMAGE -> {
                val bmp = WidgetStateStore.loadWatchFaceBackdrop(this)
                PhotoImageComplicationData.Builder(
                    photoImage = Icon.createWithBitmap(bmp),
                    contentDescription = PlainComplicationText.Builder("云腕音乐封面背景").build(),
                ).build()
            }
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                text = PlainComplicationText.Builder("云腕音乐").build(),
                contentDescription = PlainComplicationText.Builder("云腕音乐播放状态").build(),
            ).setMonochromaticImage(icon).build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
                text = PlainComplicationText.Builder("正在播放 · 云腕音乐").build(),
                contentDescription = PlainComplicationText.Builder("云腕音乐当前曲目").build(),
            ).setTitle(PlainComplicationText.Builder("云腕音乐").build())
                .setMonochromaticImage(icon)
                .build()
            else -> null
        }
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val snap = WidgetStateStore.load(this)
        val title = snap.title.ifBlank { "云腕音乐" }
        val artist = snap.artist.ifBlank { if (snap.isPlaying) "播放中" else "点击听歌" }
        val iconRes = if (snap.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
        val icon = MonochromaticImage.Builder(Icon.createWithResource(this, iconRes)).build()
        val tapAction = launchPendingIntent()

        return when (request.complicationType) {
            ComplicationType.PHOTO_IMAGE -> {
                val bmp = WidgetStateStore.loadWatchFaceBackdrop(this)
                PhotoImageComplicationData.Builder(
                    photoImage = Icon.createWithBitmap(bmp),
                    contentDescription = PlainComplicationText.Builder("$title 封面背景").build(),
                ).setTapAction(tapAction).build()
            }
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                text = PlainComplicationText.Builder(title.take(10)).build(),
                contentDescription = PlainComplicationText.Builder("$title - $artist").build(),
            ).setTitle(PlainComplicationText.Builder(if (snap.isPlaying) "播放中" else "已暂停").build())
                .setMonochromaticImage(icon)
                .setTapAction(tapAction)
                .build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
                text = PlainComplicationText.Builder(title).build(),
                contentDescription = PlainComplicationText.Builder("$title - $artist").build(),
            ).setTitle(PlainComplicationText.Builder(artist).build())
                .setMonochromaticImage(icon)
                .setTapAction(tapAction)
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
