package com.cloudwrist.music.ui
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable

import androidx.compose.foundation.gestures.scrollBy

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.pager.HorizontalPager as FoundationHorizontalPager
import androidx.compose.foundation.pager.rememberPagerState as rememberFoundationPagerState
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import com.kyant.backdrop.backdrops.layerBackdrop
import android.os.SystemClock
import androidx.compose.animation.Crossfade
import androidx.compose.ui.graphics.painter.Painter
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScrollProgress
import androidx.wear.compose.material3.lazy.TransformedContainerPainterScope
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlin.math.roundToInt
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import android.content.res.Configuration
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import com.cloudwrist.music.R
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.media3.common.Player
import androidx.navigation.NavType
import androidx.wear.compose.foundation.LocalSwipeToDismissBackgroundScrimColor
import androidx.wear.compose.foundation.LocalSwipeToDismissContentScrimColor
import androidx.wear.compose.foundation.SwipeToDismissValue
import androidx.wear.compose.foundation.rememberSwipeToDismissBoxState
import androidx.wear.compose.navigation.currentBackStackEntryAsState
import androidx.navigation.navArgument
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.PagerDefaults
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.*
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import androidx.wear.compose.navigation.rememberSwipeDismissableNavHostState
import com.cloudwrist.music.data.*
import com.cloudwrist.music.playback.AudioQualityBadge
import com.cloudwrist.music.playback.CacheUsageSnapshot
import com.cloudwrist.music.playback.MediaCacheManager
import com.cloudwrist.music.playback.NetEasePlaybackHost
import com.cloudwrist.music.playback.PlaybackExtrasHost
import com.cloudwrist.music.playback.PlayerConnection
import com.cloudwrist.music.remote.CloudSessionBridge
import com.cloudwrist.music.remote.HandoffPayload
import com.cloudwrist.music.remote.HandoffPeer
import com.cloudwrist.music.remote.PlaybackHandoffManager
import com.cloudwrist.music.remote.RemotePlayerState
import com.cloudwrist.music.remote.RemoteSource
import com.cloudwrist.music.remote.ShizukuNotificationAccess
import com.cloudwrist.music.util.XiaomiWatchCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin


@Composable
internal fun PlaybackOptionsPage(
    title: String,
    shuffle: Boolean,
    repeatMode: Int,
    remote: Boolean,
    setShuffle: (Boolean) -> Unit,
    cycleRepeatMode: () -> Unit,
    progress: () -> Unit,
    wordSyncedEnabled: Boolean = true,
    hasWordSynced: Boolean = false,
    lyricLoading: Boolean = false,
    lyricSourceLabel: String? = null,
    lyricOffsetMs: Int = 0,
    onOpenLyricSource: () -> Unit = {},
    onOpenLyricTuning: (() -> Unit)? = null,
    onForceRefreshCover: (() -> Unit)? = null,
    onToggleWordSynced: () -> Unit = {},
    downloadStatus: DownloadStatus? = null,
    onDownloadCurrent: (() -> Unit)? = null,
    isUnifiedFavorite: Boolean = false,
    onToggleUnifiedFavorite: (() -> Unit)? = null,
    isLiked: Boolean = false,
    onToggleLike: (() -> Unit)? = null,
    qualityLabel: String? = null,
    onOpenQualityPicker: (() -> Unit)? = null,
    sleepTimerLabel: String = "未开启",
    sleepTimerActive: Boolean = false,
    onOpenSleepTimer: (() -> Unit)? = null,
    onOpenQueue: (() -> Unit)? = null,
    audioEffectsSummary: String = "原声关闭 · 1.0x",
    audioEffectsActive: Boolean = false,
    onOpenAudioEffects: (() -> Unit)? = null,
    onOpenComments: (() -> Unit)? = null,
    onOpenLyricPoster: (() -> Unit)? = null,
    onOpenEarbudController: (() -> Unit)? = null,
    onEnterAodMode: (() -> Unit)? = null,
    handoffPeers: List<HandoffPeer> = emptyList(),
    onHandoffToPeer: ((HandoffPeer) -> Unit)? = null,
    onPushOfflineToPeer: ((HandoffPeer) -> Unit)? = null,
    onOpenSimilarSongs: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val isPhone = LocalIsPhone.current
    var showMoreOptions by rememberSaveable { mutableStateOf(false) }
    val (playModeIcon, playModeLabel, playModeActive) = when {
        shuffle -> Triple(Icons.Rounded.Shuffle, "随机播放", true)
        repeatMode == Player.REPEAT_MODE_ONE -> Triple(Icons.Rounded.RepeatOne, "单曲循环", true)
        repeatMode == Player.REPEAT_MODE_ALL -> Triple(Icons.Rounded.Repeat, "列表循环", true)
        else -> Triple(Icons.Rounded.Repeat, "顺序播放", false)
    }
    val quickActions = buildList {
        if (onToggleLike != null) {
            add(
                QuickMenuAction(
                    icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    label = if (isLiked) "已红心" else "红心",
                    active = isLiked,
                    onClick = onToggleLike,
                ),
            )
        }
        if (onToggleUnifiedFavorite != null) {
            add(
                QuickMenuAction(
                    icon = if (isUnifiedFavorite) Icons.Rounded.Bookmarks else Icons.Rounded.BookmarkBorder,
                    label = if (isUnifiedFavorite) "已收藏" else "收藏",
                    active = isUnifiedFavorite,
                    onClick = onToggleUnifiedFavorite,
                ),
            )
        }
        if (onDownloadCurrent != null) {
            val effectiveDownloadStatus = downloadStatus ?: DownloadStatus.NotDownloaded
            val (dlIcon, dlLabel, isDone, canTap) = when (effectiveDownloadStatus) {
                is DownloadStatus.Downloaded -> Quad(Icons.Rounded.DownloadDone, "已下载", true, false)
                is DownloadStatus.Downloading -> Quad(Icons.Rounded.Downloading, "${(effectiveDownloadStatus.progress * 100).toInt()}%", false, false)
                is DownloadStatus.Failed -> Quad(Icons.Rounded.Refresh, "重试", false, true)
                DownloadStatus.NotDownloaded -> Quad(Icons.Rounded.Download, "下载", false, true)
            }
            add(
                QuickMenuAction(
                    icon = dlIcon,
                    label = dlLabel,
                    active = isDone,
                    enabled = canTap || isDone,
                    onClick = { if (canTap) onDownloadCurrent() },
                ),
            )
        }
        if (!remote) {
            add(
                QuickMenuAction(
                    icon = playModeIcon,
                    label = playModeLabel,
                    active = playModeActive,
                    onClick = cycleRepeatMode,
                ),
            )
        }
        if (onOpenSimilarSongs != null) {
            add(
                QuickMenuAction(
                    icon = Icons.Rounded.AutoAwesome,
                    label = "相似推荐",
                    onClick = onOpenSimilarSongs,
                ),
            )
        }
        if (onOpenQueue != null) {
            add(
                QuickMenuAction(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    label = "播放队列",
                    onClick = onOpenQueue,
                ),
            )
        }
    }
    WatchList { spec ->
        item { WatchPageHeader("播放选项", SurfaceTransformation(spec)) }
        item {
            Text(
                title,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = Secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (quickActions.isNotEmpty()) {
            item { QuickActionGrid(actions = quickActions, columns = if (isPhone) 3 else 2) }
        }
        if (onHandoffToPeer != null && handoffPeers.isNotEmpty()) {
            item { SectionTitle("接力流转") }
            items(handoffPeers, key = { "handoff-${it.deviceId}" }) { peer ->
                MenuRow(
                    icon = if (peer.isPhone) Icons.Rounded.Smartphone else Icons.Rounded.Watch,
                    title = "接力到 ${peer.deviceName}",
                    subtitle = "同 Wi-Fi 一键流转当前曲目与进度",
                    click = { onHandoffToPeer(peer) },
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
            if (isPhone && onPushOfflineToPeer != null) {
                val watchPeers = handoffPeers.filter { !it.isPhone }
                items(watchPeers, key = { "offline-push-${it.deviceId}" }) { peer ->
                    MenuRow(
                        icon = Icons.Rounded.DownloadForOffline,
                        title = "推送当前队列离线到 ${peer.deviceName}",
                        subtitle = "批量发送到手表后台缓存，脱离手机也能听",
                        click = { onPushOfflineToPeer(peer) },
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            }
        }
        val hasPrimaryTools = onOpenQualityPicker != null || onOpenSleepTimer != null || onOpenAudioEffects != null ||
            onOpenComments != null || onOpenLyricPoster != null || onEnterAodMode != null
        if (hasPrimaryTools) {
            item { SectionTitle("常用功能") }
        }
        if (onOpenQualityPicker != null) {
            item {
                MenuRow(
                    icon = Icons.Rounded.HighQuality,
                    title = "切换音质",
                    subtitle = qualityLabel ?: "探测当前歌曲可用音质",
                    click = onOpenQualityPicker,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
        if (onOpenSleepTimer != null) {
            item {
                MenuRow(
                    icon = Icons.Rounded.Bedtime,
                    title = "睡眠定时",
                    subtitle = sleepTimerLabel,
                    click = onOpenSleepTimer,
                    selected = sleepTimerActive,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
        if (onOpenAudioEffects != null) {
            item {
                MenuRow(
                    icon = Icons.Rounded.Equalizer,
                    title = "音效与倍速",
                    subtitle = audioEffectsSummary,
                    click = onOpenAudioEffects,
                    selected = audioEffectsActive,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
        if (onOpenComments != null) {
            item {
                MenuRow(
                    icon = Icons.Rounded.Forum,
                    title = "歌曲热评",
                    subtitle = "查看网易云热门评论",
                    click = onOpenComments,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
        if (onOpenLyricTuning != null) {
            item {
                val offsetTag = if (lyricOffsetMs == 0) "原速" else "%+.1fs".format(lyricOffsetMs / 1000f)
                MenuRow(
                    icon = Icons.Rounded.Tune,
                    title = "歌词调校",
                    subtitle = "当前 $offsetTag · 同步快慢 / 翻译 / 音译",
                    click = onOpenLyricTuning,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
        if (onOpenLyricPoster != null) {
            item {
                MenuRow(
                    icon = Icons.Rounded.PhotoLibrary,
                    title = if (isPhone) "歌词海报与实况" else "歌词海报分享",
                    subtitle = if (isPhone) "静态图 / 动态实况图 / MP4" else "生成静态歌词海报图片",
                    click = onOpenLyricPoster,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
        if (onEnterAodMode != null) {
            item {
                MenuRow(
                    icon = Icons.Rounded.Brightness2,
                    title = "息屏极简播放",
                    subtitle = "纯黑省电显示时间与歌词",
                    click = onEnterAodMode,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
        item { SectionTitle("设备与音频") }
        if (onOpenEarbudController != null) {
            item {
                MenuRow(
                    icon = Icons.Rounded.Headphones,
                    title = "耳机控制器",
                    subtitle = "降噪 · 电量 · 空间音频与查找",
                    click = onOpenEarbudController,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
        item {
            MenuRow(
                icon = Icons.Rounded.BluetoothAudio,
                title = "蓝牙音频输出",
                subtitle = "切换耳机或扬声器",
                click = { runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } },
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        if (!isPhone) {
            item {
                MenuRow(
                    icon = Icons.Rounded.Tune,
                    title = "播放进度",
                    subtitle = "精调当前曲目进度",
                    click = progress,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
        item {
            CollapsibleMoreHeader(
                title = if (showMoreOptions) "收起更多选项" else "更多选项",
                subtitle = if (onForceRefreshCover != null) "歌词来源 · 逐字歌词 · 刷新封面" else "歌词来源 · 逐字歌词",
                expanded = showMoreOptions,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
                onToggle = { showMoreOptions = !showMoreOptions },
            )
        }
        if (showMoreOptions) {
            item {
                val modeText = if (wordSyncedEnabled && hasWordSynced) "逐字歌词" else "逐行歌词"
                val sourceSub = when {
                    lyricLoading -> "正在匹配歌词来源…"
                    !lyricSourceLabel.isNullOrBlank() -> "$lyricSourceLabel · $modeText"
                    else -> "暂无歌词 · 点击手动选择"
                }
                MenuRow(
                    icon = Icons.Rounded.Lyrics,
                    title = "歌词来源",
                    subtitle = sourceSub,
                    click = onOpenLyricSource,
                    selected = !lyricSourceLabel.isNullOrBlank(),
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
            item {
                val effectiveWordSynced = wordSyncedEnabled && hasWordSynced
                val wordSyncSubtitle = when {
                    lyricLoading -> "正在匹配逐字歌词…"
                    effectiveWordSynced -> "已替换为逐字歌词"
                    wordSyncedEnabled && !hasWordSynced -> "当前曲目暂无逐字歌词"
                    else -> "开启后自动替换为逐字歌词"
                }
                ToggleRow(
                    title = "逐字歌词",
                    subtitle = wordSyncSubtitle,
                    checked = effectiveWordSynced,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    click = onToggleWordSynced,
                )
            }
            if (onForceRefreshCover != null) {
                item {
                    MenuRow(
                        icon = Icons.Rounded.HighQuality,
                        title = "刷新高清封面",
                        subtitle = "清除低清缓存并拉取 1024px 封面",
                        click = onForceRefreshCover,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            }
        }
    }
}

@Composable
internal fun LyricSourcePickerPage(
    title: String,
    artist: String,
    album: String,
    durationMs: Long,
    cloudSongId: Long?,
    official: LyricsResult?,
    localFilePath: String?,
    localContentUri: String?,
    currentLyric: LyricsResult?,
    preferWordSynced: Boolean,
    repository: LyricsRepository,
    onSelectAuto: () -> Unit,
    onSelectCandidate: (LyricSourceCandidate) -> Unit,
) {
    var candidates by remember(title, artist, album, durationMs, cloudSongId) {
        mutableStateOf<List<LyricSourceCandidate>>(emptyList())
    }
    var probing by remember(title, artist, album, durationMs, cloudSongId) { mutableStateOf(true) }

    LaunchedEffect(title, artist, album, durationMs, cloudSongId, official) {
        probing = true
        candidates = runCatching {
            repository.probeAllSources(
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
                cloudSongId = cloudSongId,
                official = official,
                localFilePath = localFilePath,
                localContentUri = localContentUri,
            )
        }.getOrDefault(emptyList())
        probing = false
    }

    val currentHasWords = remember(currentLyric) { LyricTimeline.hasWordSyncedContent(currentLyric) }

    WatchList(compact = true) { spec ->
        item { WatchPageHeader("歌词来源", SurfaceTransformation(spec)) }
        item {
            val currentSummary = if (currentLyric != null) {
                val typeLabel = if (preferWordSynced && currentHasWords) "逐字歌词" else if (currentLyric.synced) "逐行歌词" else "纯文本"
                "当前：${currentLyric.source.label} · $typeLabel"
            } else {
                "当前：暂无歌词"
            }
            Text(
                currentSummary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
            )
        }
        item {
            MenuRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "自动匹配",
                subtitle = "本地优先，其次 Apple Music / AMLL / 网易云等",
                click = onSelectAuto,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        if (probing) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(26.dp))
                    Spacer(Modifier.height(6.dp))
                    Text("正在探测各平台歌词源…", fontSize = 11.sp, color = Secondary)
                }
            }
        } else {
            items(candidates, key = { it.source.name }) { candidate ->
                val available = candidate.result != null
                val isSelected = available && currentLyric?.source == candidate.source
                val statusLabel = when {
                    !available -> "未找到匹配歌词"
                    candidate.hasWordSynced -> "逐字歌词"
                    candidate.result.synced -> "逐行歌词"
                    else -> "纯文本歌词"
                }
                SurfaceButton(
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    selected = isSelected,
                    enabled = available,
                    click = { if (available) onSelectCandidate(candidate) },
                    transformation = SurfaceTransformation(spec),
                ) {
                    Row(Modifier.heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (candidate.hasWordSynced) Icons.Rounded.AutoAwesome else Icons.Rounded.Lyrics,
                            null,
                            Modifier.size(20.dp),
                            tint = when {
                                !available -> Secondary.copy(alpha = 0.45f)
                                isSelected -> Accent
                                candidate.hasWordSynced -> Accent
                                else -> Mint
                            },
                        )
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(
                                candidate.source.label,
                                fontSize = 13.sp,
                                lineHeight = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (available) Foreground else Secondary.copy(alpha = 0.6f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                statusLabel,
                                fontSize = 10.sp,
                                lineHeight = 13.sp,
                                color = when {
                                    !available -> Secondary.copy(alpha = 0.55f)
                                    candidate.hasWordSynced -> Accent
                                    else -> Secondary
                                },
                                maxLines = 1,
                            )
                        }
                        if (isSelected) {
                            Icon(Icons.Rounded.CheckCircle, "已选择", Modifier.size(18.dp), tint = Accent)
                        } else if (available) {
                            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = Secondary)
                        }
                    }
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

