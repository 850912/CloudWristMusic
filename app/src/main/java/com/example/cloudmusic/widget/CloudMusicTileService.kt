package com.cloudwrist.music.widget

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material.Button
import androidx.wear.protolayout.material.ButtonColors
import androidx.wear.protolayout.material.ButtonDefaults
import androidx.wear.protolayout.material.ChipColors
import androidx.wear.protolayout.material.CompactChip
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.protolayout.material.layouts.PrimaryLayout
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.cloudwrist.music.MainActivity
import com.cloudwrist.music.R
import com.cloudwrist.music.playback.MusicService
import com.cloudwrist.music.playback.WidgetStateStore
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

class CloudMusicTileService : TileService() {

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val lastClickId = requestParams.currentState.lastClickableId
        when (lastClickId) {
            ID_TOGGLE -> MusicService.dispatchControlAction(this, MusicService.ACTION_WIDGET_TOGGLE)
            ID_PREV -> MusicService.dispatchControlAction(this, MusicService.ACTION_WIDGET_PREV)
            ID_NEXT -> MusicService.dispatchControlAction(this, MusicService.ACTION_WIDGET_NEXT)
        }

        val snapshot = WidgetStateStore.load(this)
        val deviceParams = requestParams.deviceConfiguration

        val openAppClickable = ModifiersBuilders.Clickable.Builder()
            .setId(ID_OPEN_APP)
            .setOnClick(
                ActionBuilders.LaunchAction.Builder()
                    .setAndroidActivity(
                        ActionBuilders.AndroidActivity.Builder()
                            .setPackageName(packageName)
                            .setClassName(MainActivity::class.java.name)
                            .build(),
                    )
                    .build(),
            )
            .build()

        val openDailyClickable = ModifiersBuilders.Clickable.Builder()
            .setId("open_daily")
            .setOnClick(
                ActionBuilders.LaunchAction.Builder()
                    .setAndroidActivity(
                        ActionBuilders.AndroidActivity.Builder()
                            .setPackageName(packageName)
                            .setClassName(MainActivity::class.java.name)
                            .addKeyToExtraMapping(
                                MainActivity.EXTRA_OPEN_ROUTE,
                                ActionBuilders.AndroidStringExtra.Builder()
                                    .setValue("netease/daily")
                                    .build(),
                            )
                            .build(),
                    )
                    .build(),
            )
            .build()

                val openHeartbeatClickable = ModifiersBuilders.Clickable.Builder()
            .setId(ID_HEARTBEAT)
            .setOnClick(
                ActionBuilders.LaunchAction.Builder()
                    .setAndroidActivity(
                        ActionBuilders.AndroidActivity.Builder()
                            .setPackageName(packageName)
                            .setClassName(MainActivity::class.java.name)
                            .addKeyToExtraMapping(
                                MainActivity.EXTRA_OPEN_ROUTE,
                                ActionBuilders.AndroidStringExtra.Builder()
                                    .setValue("netease/heartbeat")
                                    .build(),
                            )
                            .build(),
                    )
                    .build(),
            )
            .build()

        val prevClickable = ModifiersBuilders.Clickable.Builder()
            .setId(ID_PREV)
            .setOnClick(ActionBuilders.LoadAction.Builder().build())
            .build()

        val toggleClickable = ModifiersBuilders.Clickable.Builder()
            .setId(ID_TOGGLE)
            .setOnClick(ActionBuilders.LoadAction.Builder().build())
            .build()

        val nextClickable = ModifiersBuilders.Clickable.Builder()
            .setId(ID_NEXT)
            .setOnClick(ActionBuilders.LoadAction.Builder().build())
            .build()

        val secondaryBtnColors = ButtonColors(
            argb(0xFF282832.toInt()),
            argb(0xFFFFFFFF.toInt()),
        )
        val accentArgb = if (snapshot.bgTopColor != android.graphics.Color.rgb(26, 26, 34)) {
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(snapshot.bgTopColor, hsv)
            hsv[1] = hsv[1].coerceAtLeast(0.45f)
            hsv[2] = hsv[2].coerceAtLeast(0.62f)
            android.graphics.Color.HSVToColor(hsv)
        } else {
            0xFFEC4141.toInt()
        }
        val primaryBtnColors = ButtonColors(
            argb(accentArgb),
            argb(0xFFFFFFFF.toInt()),
        )
        val surfaceChipColors = ChipColors(
            argb(0xFF24242D.toInt()),
            argb(0xFFFFFFFF.toInt()),
        )

        val controlsRow = LayoutElementBuilders.Row.Builder()
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(
                Button.Builder(this, prevClickable)
                    .setSize(ButtonDefaults.DEFAULT_SIZE)
                    .setIconContent(RES_PREV)
                    .setButtonColors(secondaryBtnColors)
                    .setContentDescription("上一首")
                    .build(),
            )
            .addContent(
                LayoutElementBuilders.Spacer.Builder()
                    .setWidth(DimensionBuilders.dp(8f))
                    .build(),
            )
            .addContent(
                Button.Builder(this, toggleClickable)
                    .setSize(ButtonDefaults.LARGE_SIZE)
                    .setIconContent(if (snapshot.isPlaying) RES_PAUSE else RES_PLAY)
                    .setButtonColors(primaryBtnColors)
                    .setContentDescription(if (snapshot.isPlaying) "暂停" else "播放")
                    .build(),
            )
            .addContent(
                LayoutElementBuilders.Spacer.Builder()
                    .setWidth(DimensionBuilders.dp(8f))
                    .build(),
            )
            .addContent(
                Button.Builder(this, nextClickable)
                    .setSize(ButtonDefaults.DEFAULT_SIZE)
                    .setIconContent(RES_NEXT)
                    .setButtonColors(secondaryBtnColors)
                    .setContentDescription("下一首")
                    .build(),
            )
            .build()

        val quickEntriesRow = LayoutElementBuilders.Row.Builder()
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(
                CompactChip.Builder(this, "心动", openHeartbeatClickable, deviceParams)
                    .setChipColors(ChipColors(argb(0x38EC4141), argb(0xFFFF9CA6.toInt())))
                    .build(),
            )
            .addContent(
                LayoutElementBuilders.Spacer.Builder()
                    .setWidth(DimensionBuilders.dp(6f))
                    .build(),
            )
            .addContent(
                CompactChip.Builder(this, "日推", openDailyClickable, deviceParams)
                    .setChipColors(surfaceChipColors)
                    .build(),
            )
            .addContent(
                LayoutElementBuilders.Spacer.Builder()
                    .setWidth(DimensionBuilders.dp(6f))
                    .build(),
            )
            .addContent(
                CompactChip.Builder(this, "播放", openAppClickable, deviceParams)
                    .setChipColors(surfaceChipColors)
                    .build(),
            )
            .build()

        val contentColumn = LayoutElementBuilders.Column.Builder()
            .setWidth(DimensionBuilders.expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(
                Text.Builder(this, snapshot.title)
                    .setTypography(Typography.TYPOGRAPHY_CAPTION1)
                    .setColor(argb(0xFFFFFFFF.toInt()))
                    .setMaxLines(1)
                    .build(),
            )
            .addContent(
                Text.Builder(
                    this,
                    if (snapshot.currentLyric.isNotBlank() && snapshot.isPlaying) {
                        "♪ ${snapshot.currentLyric}"
                    } else {
                        snapshot.artist
                    },
                )
                    .setTypography(Typography.TYPOGRAPHY_CAPTION2)
                    .setColor(argb(if (snapshot.currentLyric.isNotBlank() && snapshot.isPlaying) 0xFFE6E6F2.toInt() else 0xFFB8B8C4.toInt()))
                    .setMaxLines(1)
                    .build(),
            )
            .addContent(
                LayoutElementBuilders.Spacer.Builder()
                    .setHeight(DimensionBuilders.dp(8f))
                    .build(),
            )
            .addContent(controlsRow)
            .addContent(
                LayoutElementBuilders.Spacer.Builder()
                    .setHeight(DimensionBuilders.dp(6f))
                    .build(),
            )
            .addContent(quickEntriesRow)
            .build()

        val rootLayout = PrimaryLayout.Builder(deviceParams)
            .setResponsiveContentInsetEnabled(true)
            .setContent(contentColumn)
            .build()

        val tile = TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setFreshnessIntervalMillis(0L)
            .setTileTimeline(
                TimelineBuilders.Timeline.fromLayoutElement(rootLayout),
            )
            .build()
        return Futures.immediateFuture(tile)
    }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> {
        val resources = ResourceBuilders.Resources.Builder()
            .setVersion(RESOURCES_VERSION)
            .addIdToImageMapping(
                RES_PREV,
                ResourceBuilders.ImageResource.Builder()
                    .setAndroidResourceByResId(
                        ResourceBuilders.AndroidImageResourceByResId.Builder()
                            .setResourceId(R.drawable.ic_widget_prev)
                            .build(),
                    )
                    .build(),
            )
            .addIdToImageMapping(
                RES_PLAY,
                ResourceBuilders.ImageResource.Builder()
                    .setAndroidResourceByResId(
                        ResourceBuilders.AndroidImageResourceByResId.Builder()
                            .setResourceId(R.drawable.ic_widget_play)
                            .build(),
                    )
                    .build(),
            )
            .addIdToImageMapping(
                RES_PAUSE,
                ResourceBuilders.ImageResource.Builder()
                    .setAndroidResourceByResId(
                        ResourceBuilders.AndroidImageResourceByResId.Builder()
                            .setResourceId(R.drawable.ic_widget_pause)
                            .build(),
                    )
                    .build(),
            )
            .addIdToImageMapping(
                RES_NEXT,
                ResourceBuilders.ImageResource.Builder()
                    .setAndroidResourceByResId(
                        ResourceBuilders.AndroidImageResourceByResId.Builder()
                            .setResourceId(R.drawable.ic_widget_next)
                            .build(),
                    )
                    .build(),
            )
            .build()
        return Futures.immediateFuture(resources)
    }

    companion object {
        private const val RESOURCES_VERSION = "2"
        private const val ID_OPEN_APP = "open_app"
        private const val ID_HEARTBEAT = "open_heartbeat"
        private const val ID_PREV = "prev_track"
        private const val ID_TOGGLE = "toggle_play"
        private const val ID_NEXT = "next_track"

        private const val RES_PREV = "tile_prev"
        private const val RES_PLAY = "tile_play"
        private const val RES_PAUSE = "tile_pause"
        private const val RES_NEXT = "tile_next"

        fun requestTileUpdate(context: Context) {
            runCatching {
                getUpdater(context).requestUpdate(CloudMusicTileService::class.java)
            }
        }
    }
}
