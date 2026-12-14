package com.cloudwrist.music.widget

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material.Chip
import androidx.wear.protolayout.material.ChipColors
import androidx.wear.protolayout.material.CompactChip
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.protolayout.material.layouts.PrimaryLayout
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.cloudwrist.music.MainActivity
import com.cloudwrist.music.playback.MusicService
import com.cloudwrist.music.playback.WidgetStateStore
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

class CloudMusicTileService : TileService() {

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val lastClickId = requestParams.currentState.lastClickableId
        if (lastClickId == ID_TOGGLE) {
            MusicService.dispatchControlAction(this, MusicService.ACTION_WIDGET_TOGGLE)
        } else if (lastClickId == ID_NEXT) {
            MusicService.dispatchControlAction(this, MusicService.ACTION_WIDGET_NEXT)
        }

        val snapshot = WidgetStateStore.load(this)
        val deviceParams = requestParams.deviceConfiguration

        val openMainClickable = ModifiersBuilders.Clickable.Builder()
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

        val toggleClickable = ModifiersBuilders.Clickable.Builder()
            .setId(ID_TOGGLE)
            .setOnClick(ActionBuilders.LoadAction.Builder().build())
            .build()

        val accentChipColors = ChipColors(
            argb(0xFFEC4141.toInt()),
            argb(0xFFFFFFFF.toInt()),
        )
        val surfaceChipColors = ChipColors(
            argb(0xFF26262C.toInt()),
            argb(0xFFFFFFFF.toInt()),
        )

        val contentColumn = LayoutElementBuilders.Column.Builder()
            .setWidth(DimensionBuilders.expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(
                Text.Builder(this, snapshot.title)
                    .setTypography(Typography.TYPOGRAPHY_TITLE3)
                    .setColor(argb(0xFFFFFFFF.toInt()))
                    .setMaxLines(1)
                    .build(),
            )
            .addContent(
                Text.Builder(this, snapshot.artist)
                    .setTypography(Typography.TYPOGRAPHY_CAPTION2)
                    .setColor(argb(0xFFB8B8C4.toInt()))
                    .setMaxLines(1)
                    .build(),
            )
            .addContent(
                LayoutElementBuilders.Spacer.Builder()
                    .setHeight(DimensionBuilders.dp(8f))
                    .build(),
            )
            .addContent(
                Chip.Builder(this, openHeartbeatClickable, deviceParams)
                    .setPrimaryLabelContent("心动模式")
                    .setSecondaryLabelContent("按红心喜好推送")
                    .setChipColors(accentChipColors)
                    .build(),
            )
            .addContent(
                LayoutElementBuilders.Spacer.Builder()
                    .setHeight(DimensionBuilders.dp(6f))
                    .build(),
            )
            .addContent(
                Chip.Builder(this, toggleClickable, deviceParams)
                    .setPrimaryLabelContent(if (snapshot.isPlaying) "暂停播放" else "继续播放")
                    .setChipColors(surfaceChipColors)
                    .build(),
            )
            .build()

        val rootLayout = PrimaryLayout.Builder(deviceParams)
            .setResponsiveContentInsetEnabled(true)
            .setContent(contentColumn)
            .setPrimaryChipContent(
                CompactChip.Builder(this, "打开播放器", openMainClickable, deviceParams)
                    .setChipColors(surfaceChipColors)
                    .build(),
            )
            .build()

        val tile = TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setFreshnessIntervalMillis(60_000L)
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
            .build()
        return Futures.immediateFuture(resources)
    }

    companion object {
        private const val RESOURCES_VERSION = "1"
        private const val ID_OPEN_APP = "open_app"
        private const val ID_HEARTBEAT = "open_heartbeat"
        private const val ID_TOGGLE = "toggle_play"
        private const val ID_NEXT = "next_track"

        fun requestTileUpdate(context: Context) {
            runCatching {
                getUpdater(context).requestUpdate(CloudMusicTileService::class.java)
            }
        }
    }
}
