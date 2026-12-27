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
internal fun CloudConnectionPage(
    remote: RemotePlayerState,
) {
    val context = LocalContext.current
    val granted = remote.accessGranted
    val source = remote.source
    var help by remember { mutableStateOf(false) }
    var launchMissing by remember(source) { mutableStateOf(false) }
    val shizukuState by ShizukuNotificationAccess.state.collectAsStateWithLifecycle()
    val primaryAction = {
        if (granted) {
            launchMissing = !openRemoteApp(context, source)
        } else {
            help = !openNotificationAccess(context)
        }
    }
    WatchList(edgeButton = {
        EdgeButton(onClick = primaryAction) {
            Text(
                if (granted) "打开${source.shortName}" else "去授权",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }) { spec ->
        item { WatchPageHeader(source.displayName, SurfaceTransformation(spec)) }
        item {
            Status(
                Icons.Rounded.Cloud,
                if (granted) "等待${source.shortName}播放" else "开启播放联动",
                if (granted) "在${source.displayName}播放一首歌，歌曲封面、进度与歌词会同步到这里。"
                else "允许通知访问后，可联动网易云音乐的播放、进度与封面。",
            )
        }
        if (launchMissing) {
            item {
                Text(
                    "未在手表检测到 ${source.displayName}，请先安装对应应用后重试。",
                    fontSize = 11.sp, lineHeight = 16.sp, color = Secondary,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
        if (help) item { Text("系统没有提供通知访问页面，可使用下方 Shizuku 授权。", fontSize = 11.sp, lineHeight = 16.sp, color = Secondary, textAlign = TextAlign.Center, modifier = Modifier.padding(10.dp)) }
        if (!granted) item {
            MenuRow(Icons.Rounded.AdminPanelSettings, shizukuState.label,
                "Shizuku 已在手表运行时，可直接开启音乐联动权限",
                { ShizukuNotificationAccess.request(context) }, shizukuState == com.cloudwrist.music.remote.ShizukuAccessState.GRANTED,
                modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec))
        }
        item {
            MenuRow(Icons.Rounded.Refresh, "重新连接", "", { CloudSessionBridge.refresh(context) },
                modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec))
        }
    }
}

@Composable
internal fun SettingsRootPage(
    lyricsRepository: LyricsRepository,
    customization: UiCustomization,
    activeStreamingPlatform: StreamingPlatform = StreamingPlatform.NETEASE,
    onSelectStreamingPlatform: (StreamingPlatform) -> Unit = {},
    openSection: (SettingsSection) -> Unit,
    openSongInfo: () -> Unit,
    openStats: () -> Unit,
    openFavorites: () -> Unit,
    openFeedbackQr: () -> Unit,
    openCredits: () -> Unit,
    openDisclaimer: () -> Unit,
    openAbout: () -> Unit,
    openOnboarding: () -> Unit = {},
    openUpdateGuide: () -> Unit = {},
    resetDefaults: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var cacheCleared by remember { mutableStateOf(false) }
    var showMoreSettings by rememberSaveable { mutableStateOf(false) }
    var showPlatformPicker by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        cacheBytes = withContext(Dispatchers.IO) {
            ArtworkRepository.diskCacheBytes(context) + lyricsRepository.diskCacheBytes()
        }
    }
    val isPhone = LocalIsPhone.current
    val quickEntries = remember(openFavorites, openStats) {
        listOf(
            QuickMenuAction(Icons.Rounded.Bookmarks, "聚合收藏", onClick = openFavorites),
            QuickMenuAction(Icons.Rounded.BarChart, "听歌统计", onClick = openStats),
        )
    }
    val motionLabel = when (customization.animationMode) {
        AnimationMode.EXPRESSIVE -> "灵动"
        AnimationMode.SOFT -> "柔和"
        AnimationMode.OFF -> "关闭"
    }
    WatchList { spec ->
        item { WatchPageHeader("设置", SurfaceTransformation(spec)) }
        item { QuickActionGrid(actions = quickEntries, columns = 2) }
        item { SectionTitle("偏好设置") }
        items(SettingsSection.entries, key = { it.name }) { entry ->
            val sub = when (entry) {
                SettingsSection.LYRICS -> "${customization.lyricAnimationStyle.title} · 排版 · 翻译与模糊"
                SettingsSection.APPEARANCE -> "背景流光 · 字体 · 界面动效($motionLabel)"
                SettingsSection.DOWNLOAD -> "${customization.downloadQuality.label} · 边听边存与清理"
                SettingsSection.DEVICE -> if (isPhone) "手表数据同步 · 蓝牙自动续播" else "手机同步 · OLED息屏 · 旋钮"
                SettingsSection.POWER -> "${customization.powerSavingMode.title}${if (customization.keepLyricsScreenOn) " · 歌词常亮" else ""}"
            }
            MenuRow(
                icon = entry.icon,
                title = entry.title,
                subtitle = sub,
                click = { openSection(entry) },
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        item {
            MenuRow(
                icon = Icons.Rounded.CloudQueue,
                title = "在线音乐平台",
                subtitle = "当前：${activeStreamingPlatform.label}（在资料库点击切换）",
                click = { showPlatformPicker = !showPlatformPicker },
                selected = showPlatformPicker,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        if (showPlatformPicker) {
            items(StreamingPlatform.entries, key = { "platform_${it.id}" }) { platform ->
                val selected = platform == activeStreamingPlatform
                MenuRow(
                    icon = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    title = platform.label,
                    subtitle = when (platform) {
                        StreamingPlatform.NETEASE -> "扫码/手机号登录 · 云盘 · 心动模式 · 杜比全景声"
                        StreamingPlatform.KUGOU_CONCEPT -> "扫码/手机号登录 · 手动每日领 VIP · KRC 逐字歌词"
                        StreamingPlatform.KUGOU_STANDARD -> "扫码/手机号登录 · 正式版曲库与歌单 · KRC 逐字歌词"
                        StreamingPlatform.QQ -> "微信/手机 QQ 扫码登录 · 我喜欢 · 雷达推荐"
                    },
                    selected = selected,
                    click = {
                        onSelectStreamingPlatform(platform)
                        showPlatformPicker = false
                    },
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
        item { SectionTitle("关于与反馈") }
        item {
            MenuRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "再次查看新手引导",
                subtitle = "搭配真实页面重温完整教程",
                click = openOnboarding,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        item {
            MenuRow(
                icon = Icons.Rounded.NewReleases,
                title = "查看本版更新指南",
                subtitle = "了解当前版本新变化与实用导览",
                click = openUpdateGuide,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        item {
            val updateScope = rememberCoroutineScope()
            var checkingUpdate by remember { mutableStateOf(false) }
            var updateResult by remember { mutableStateOf<com.cloudwrist.music.data.GitHubReleaseUpdate?>(null) }
            val pkgInfo = remember(context) { runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull() }
            val curVerName = pkgInfo?.versionName.orEmpty().ifBlank { "1.2.0.0" }
            val curVerCode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                pkgInfo?.longVersionCode ?: 210L
            } else {
                @Suppress("DEPRECATION")
                (pkgInfo?.versionCode ?: 210).toLong()
            }
            val res = updateResult
            val updateTitle = when {
                checkingUpdate -> "正在检查 GitHub 新版本…"
                res?.hasUpdate == true -> "发现新版本 ${res.latestTag}"
                else -> "检查新版本"
            }
            val updateSubtitle = when {
                checkingUpdate -> "连接 GitHub Releases 核对版本"
                res?.error != null -> res.error
                res?.hasUpdate == true -> "点击打开下载页（${res.releaseName}）"
                res != null -> "已是最新版本 v$curVerName (b$curVerCode)"
                else -> "从 GitHub Releases 检测最新正式版"
            }
            MenuRow(
                icon = Icons.Rounded.SystemUpdate,
                title = updateTitle,
                subtitle = updateSubtitle,
                click = {
                    if (checkingUpdate) return@MenuRow
                    val existing = updateResult
                    if (existing?.hasUpdate == true) {
                        val url = existing.apkDownloadUrl ?: existing.releaseUrl
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.onFailure {
                            android.widget.Toast.makeText(context, "无法打开浏览器", android.widget.Toast.LENGTH_SHORT).show()
                        }
                        return@MenuRow
                    }
                    checkingUpdate = true
                    updateScope.launch {
                        val latest = com.cloudwrist.music.data.GitHubUpdateChecker.checkLatestRelease(curVerName, curVerCode)
                        updateResult = latest
                        checkingUpdate = false
                        val toastMsg = when {
                            latest.error != null -> latest.error
                            latest.hasUpdate -> "发现新版本 ${latest.latestTag}，再次点击即可下载"
                            else -> "当前已是最新版本 v$curVerName"
                        }
                        android.widget.Toast.makeText(context, toastMsg, android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        item {
            val appVersion = remember(context) {
                runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty().ifBlank { "1.0.0.0" }
            }
            MenuRow(
                icon = Icons.Rounded.Info,
                title = "关于云腕音乐",
                subtitle = "v$appVersion",
                click = openAbout,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        item {
            MenuRow(
                icon = if (isPhone) Icons.Rounded.Feedback else Icons.Rounded.QrCode,
                title = "问题反馈",
                subtitle = if (isPhone) "打开在线反馈网页" else "扫码进入反馈页",
                click = {
                    if (isPhone) {
                        val opened = runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(FEEDBACK_WEB_URL))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                            true
                        }.getOrDefault(false)
                        if (!opened) openFeedbackQr()
                    } else {
                        openFeedbackQr()
                    }
                },
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        item {
            CollapsibleMoreHeader(
                title = if (showMoreSettings) "收起更多与维护" else "更多与维护",
                subtitle = "歌曲资料 · 鸣谢 · 免责 · 恢复默认",
                expanded = showMoreSettings,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
                onToggle = { showMoreSettings = !showMoreSettings },
            )
        }
        item(key = "settings-more-animated") {
            val reducedAnim = LocalReducedMotion.current
            AnimatedVisibility(
                visible = showMoreSettings,
                enter = fadeIn(tween(if (reducedAnim) 0 else 220, easing = FastOutSlowInEasing)) +
                    expandVertically(if (reducedAnim) snap() else spring(dampingRatio = 0.84f, stiffness = 340f)),
                exit = fadeOut(tween(if (reducedAnim) 0 else 170, easing = FastOutSlowInEasing)) +
                    shrinkVertically(if (reducedAnim) snap() else spring(dampingRatio = 0.90f, stiffness = 380f)),
            ) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MenuRow(
                        icon = Icons.Rounded.CloudDownload,
                        title = "歌曲信息与歌词获取",
                        subtitle = "多源刮削 · 多线程批量 · 局域网同步到手表",
                        click = openSongInfo,
                    )
                    MenuRow(
                        icon = Icons.Rounded.VolunteerActivism,
                        title = "特别鸣谢",
                        subtitle = "感谢参与测试与反馈的伙伴",
                        click = openCredits,
                    )
                    MenuRow(
                        icon = Icons.Rounded.Gavel,
                        title = "免责说明",
                        subtitle = "版权与使用须知",
                        click = openDisclaimer,
                    )
                    MenuRow(
                        icon = Icons.Rounded.RestartAlt,
                        title = "恢复显示默认",
                        subtitle = "重置背景、歌词与动效参数",
                        click = resetDefaults,
                    )
                }
            }
        }
    }
}

@Composable
internal fun SettingsSectionPage(
    section: SettingsSection,
    reduced: Boolean,
    systemPowerSaving: Boolean,
    lyricSize: Int,
    setLyricSize: (Int) -> Unit,
    lyricBlur: Boolean,
    setLyricBlur: (Boolean) -> Unit,
    radius: Int,
    setRadius: (Int) -> Unit,
    strength: Int,
    setStrength: (Int) -> Unit,
    onForceRefreshCovers: (() -> Unit)? = null,
    localSongs: List<Song> = emptyList(),
    lyricsRepository: LyricsRepository? = null,
    backdropMode: BackdropMode,
    setBackdropMode: (BackdropMode) -> Unit,
    backdropBlur: Int,
    setBackdropBlur: (Int) -> Unit,
    lyricCentered: Boolean,
    setLyricCentered: (Boolean) -> Unit,
    lyricSimplify: Boolean,
    setLyricSimplify: (Boolean) -> Unit,
    lyricOffset: Int,
    setLyricOffset: (Int) -> Unit,
    customization: UiCustomization,
    customize: (UiCustomization) -> Unit,
) {
    val isPhone = LocalIsPhone.current
    val ctx = LocalContext.current
    val cacheScope = rememberCoroutineScope()
    val netEasePrefsRepo = remember(ctx) { NetEaseDirectRepository.getInstance(ctx) }
    val autoDowngrade by netEasePrefsRepo.autoDowngradeOnCellular.collectAsStateWithLifecycle()
    val audioCacheCapMb by MediaCacheManager.maxCacheMb.collectAsStateWithLifecycle()
    val wifiAutoCache by MediaCacheManager.wifiAutoCache.collectAsStateWithLifecycle()
    val syncState by DeviceSyncScheduler.state.collectAsStateWithLifecycle()
    var cacheUsage by remember { mutableStateOf(CacheUsageSnapshot()) }
    var cacheBusy by remember { mutableStateOf(false) }
    var lyricPrefetchJob by remember { mutableStateOf<Job?>(null) }
    var lyricPrefetchRunning by remember { mutableStateOf(false) }
    var lyricDoneCount by remember { mutableIntStateOf(0) }
    var lyricSavedCount by remember { mutableIntStateOf(0) }
    var lyricSkippedCount by remember { mutableIntStateOf(0) }
    var lyricTotalCount by remember { mutableIntStateOf(0) }
    var lyricCurrentTitle by remember { mutableStateOf("") }
    var lyricCachedTotal by remember { mutableIntStateOf(0) }
    LaunchedEffect(section, lyricsRepository, lyricPrefetchRunning) {
        if (section == SettingsSection.DOWNLOAD) {
            MediaCacheManager.loadMaxCacheMb(ctx)
            MediaCacheManager.loadWifiAutoCache(ctx)
            cacheUsage = MediaCacheManager.computeUsage(ctx)
        }
        if (section == SettingsSection.LYRICS && lyricsRepository != null) {
            lyricCachedTotal = withContext(Dispatchers.IO) { lyricsRepository.cachedCount() }
        }
    }
    WatchList { spec ->
        item { WatchPageHeader(section.title, SurfaceTransformation(spec)) }
        when (section) {
            SettingsSection.DOWNLOAD -> {
                val visibleQualities = if (isPhone) NetEaseQuality.entries else NetEaseQuality.entries.filter { it != NetEaseQuality.DOLBY }
                item { SectionTitle("默认下载与在线音质") }
                item {
                    Text(
                        "手机端支持杜比全景声与无损，下载自动同步至 Music/CloudWristMusic",
                        fontSize = 11.sp,
                        color = Secondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                items(visibleQualities, key = { it.name }) { quality ->
                    val sub = when (quality) {
                        NetEaseQuality.STANDARD -> "128 kbps · 体积小，省空间"
                        NetEaseQuality.EXHIGH -> "320 kbps · 推荐高清音质"
                        NetEaseQuality.LOSSLESS -> "FLAC 无损 · 优先拉取母带/无损音源"
                        NetEaseQuality.DOLBY -> "Dolby Atmos · 空间音频（无杜比时自动回退无损）"
                    }
                    MenuRow(
                        icon = if (quality == NetEaseQuality.DOLBY) Icons.Rounded.SpatialAudioOff else Icons.Rounded.Download,
                        title = quality.label,
                        subtitle = sub,
                        click = {
                            customize(customization.copy(downloadQuality = quality))
                            netEasePrefsRepo.setQuality(quality)
                        },
                        selected = customization.downloadQuality == quality,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
                item { SectionTitle("弱网与缓存管理") }
                item {
                    ToggleRow(
                        title = "移动网络自动降级音质",
                        subtitle = if (autoDowngrade) "非 Wi-Fi 自动降为极高音质，省流量防卡顿" else "移动网络仍按所选最高音质播放",
                        checked = autoDowngrade,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        netEasePrefsRepo.setAutoDowngradeOnCellular(!autoDowngrade)
                    }
                }
                item {
                    val capLabel = if (audioCacheCapMb <= 0) "已关闭" else "${audioCacheCapMb} MB"
                    MenuRow(
                        icon = Icons.Rounded.Storage,
                        title = "边听边存上限：$capLabel",
                        subtitle = "已用 ${MediaCacheManager.formatSize(cacheUsage.audioBytes)} · 点击切换上限（关闭/128/256/512MB）",
                        click = {
                            val nextCap = when (audioCacheCapMb) {
                                0 -> 128
                                128 -> 256
                                256 -> 512
                                else -> 0
                            }
                            MediaCacheManager.setMaxCacheMb(ctx, nextCap)
                        },
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
                item {
                    ToggleRow(
                        title = "Wi-Fi 自动预缓存下一首",
                        subtitle = if (wifiAutoCache) "已开启：Wi-Fi 下自动预缓存音频、歌词与封面" else "已关闭：仅播放时按需加载",
                        checked = wifiAutoCache,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        MediaCacheManager.setWifiAutoCache(ctx, !wifiAutoCache)
                    }
                }
                val clearOne: (String, suspend () -> Unit) -> Unit = { label, block ->
                    if (!cacheBusy) {
                        cacheBusy = true
                        cacheScope.launch {
                            block()
                            cacheUsage = MediaCacheManager.computeUsage(ctx)
                            cacheBusy = false
                            android.widget.Toast.makeText(ctx, "已清理${label}", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                item {
                    Text(
                        if (isPhone) "以下仅清理在线听歌产生的临时缓存，不会删除已下载的歌曲和内嵌标签"
                        else "仅清临时缓存，不删已下载歌曲",
                        fontSize = 11.sp,
                        color = Secondary,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                item {
                    MenuRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = if (isPhone) "清理在线试听缓冲" else "清理试听缓冲",
                        subtitle = if (isPhone) {
                            "在线播放时的临时音频缓冲，不删已下载歌曲 · ${MediaCacheManager.formatSize(cacheUsage.audioBytes)}"
                        } else {
                            "临时播歌缓冲 · ${MediaCacheManager.formatSize(cacheUsage.audioBytes)}"
                        },
                        click = { clearOne("在线试听缓冲") { MediaCacheManager.clearAudioCache(ctx) } },
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
                item {
                    MenuRow(
                        icon = Icons.Rounded.Image,
                        title = if (isPhone) "清理临时封面缓存" else "清理封面缓存",
                        subtitle = if (isPhone) {
                            "在线浏览与听歌加载的临时图片，不删本地内嵌封面 · ${MediaCacheManager.formatSize(cacheUsage.artworkBytes)}"
                        } else {
                            "临时封面图片 · ${MediaCacheManager.formatSize(cacheUsage.artworkBytes)}"
                        },
                        click = { clearOne("临时封面缓存") { MediaCacheManager.clearArtworkCache(ctx) } },
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
                item {
                    MenuRow(
                        icon = Icons.Rounded.Lyrics,
                        title = if (isPhone) "清理临时歌词缓存" else "清理歌词缓存",
                        subtitle = if (isPhone) {
                            "在线拉取的临时歌词文件，不影响已内嵌到音频的歌词 · ${MediaCacheManager.formatSize(cacheUsage.lyricsBytes)}"
                        } else {
                            "临时在线歌词 · ${MediaCacheManager.formatSize(cacheUsage.lyricsBytes)}"
                        },
                        click = { clearOne("临时歌词缓存") { MediaCacheManager.clearLyricsCache(ctx) } },
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
                item {
                    MenuRow(
                        icon = Icons.Rounded.CleaningServices,
                        title = if (cacheBusy) "正在清理缓存…" else "一键清理全部临时缓存",
                        subtitle = "试听缓冲 ${MediaCacheManager.formatSize(cacheUsage.audioBytes)} · 封面 ${MediaCacheManager.formatSize(cacheUsage.artworkBytes)} · 歌词 ${MediaCacheManager.formatSize(cacheUsage.lyricsBytes)}",
                        click = {
                            if (cacheBusy) return@MenuRow
                            cacheBusy = true
                            cacheScope.launch {
                                MediaCacheManager.clearAllCaches(ctx)
                                cacheUsage = MediaCacheManager.computeUsage(ctx)
                                cacheBusy = false
                                android.widget.Toast.makeText(ctx, "已清理全部缓存", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            }
            SettingsSection.APPEARANCE -> {
                item { SectionTitle("字体") }
                item {
                    ToggleRow(
                        "使用系统字体",
                        if (customization.useSystemFont) "当前：系统默认字体" else "当前：内置鸿蒙字体 HarmonyOS Sans",
                        customization.useSystemFont,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        customize(customization.copy(useSystemFont = !customization.useSystemFont))
                    }
                }
                item {
                    val weights = UiFontWeight.entries
                    val idx = weights.indexOf(customization.globalFontWeight).coerceAtLeast(0)
                    SliderAdjustmentRow(
                        title = "全局字体粗细",
                        valueLabel = customization.globalFontWeight.title,
                        value = idx,
                        range = 0..weights.lastIndex,
                        step = 1,
                        onValueChange = { nextIdx ->
                            customize(customization.copy(globalFontWeight = weights[nextIdx.coerceIn(0, weights.lastIndex)]))
                        },
                    )
                }
                if (onForceRefreshCovers != null) {
                    item {
                        MenuRow(
                            Icons.Rounded.CloudDownload,
                            "歌曲信息与歌词获取",
                            "已统一至此处：多线程多源刮削封面、信息与逐字歌词并支持同步到手表",
                            onForceRefreshCovers,
                            modifier = Modifier.transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        )
                    }
                }
                item { SectionTitle("外观与取色") }
                item { Text("Material 3 Expressive · 莫奈动态色", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }
                item { Text("控件与色场忠实跟随当前专辑封面主色", fontSize = 11.sp, color = Secondary, textAlign = TextAlign.Center) }
                item { SectionTitle("背景模式") }
                items(BackdropMode.entries, key = { it.name }) { mode ->
                    MenuRow(Icons.Rounded.Wallpaper, mode.title, mode.subtitle, { setBackdropMode(mode) }, backdropMode == mode,
                        modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec))
                }
                if (backdropMode != BackdropMode.PLAIN) item {
                    SliderAdjustmentRow(
                        title = "背景强度",
                        valueLabel = "${customization.backgroundStrength}%",
                        value = customization.backgroundStrength,
                        range = 0..100,
                        step = 5,
                        onValueChange = { customize(customization.copy(backgroundStrength = it)) },
                    )
                }
                if (backdropMode == BackdropMode.BLUR) {
                    item {
                        SliderAdjustmentRow(
                            title = "背景模糊度",
                            valueLabel = "$backdropBlur dp",
                            value = backdropBlur,
                            range = 4..18,
                            step = 2,
                            onValueChange = setBackdropBlur,
                        )
                    }
                }
                if (backdropMode == BackdropMode.FLUID) {
                    item {
                        ToggleRow("流体缓动", "封面色场缓慢流动", customization.fluidDrift,
                            modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                            customize(customization.copy(fluidDrift = !customization.fluidDrift))
                        }
                    }
                    if (customization.fluidDrift) {
                        item {
                            SliderAdjustmentRow(
                                title = "流体半周期",
                                valueLabel = "${customization.fluidPeriod} s",
                                value = customization.fluidPeriod,
                                range = 8..60,
                                step = 2,
                                onValueChange = { customize(customization.copy(fluidPeriod = it)) },
                            )
                        }
                        item {
                            SliderAdjustmentRow(
                                title = "流体摆幅",
                                valueLabel = "${customization.fluidAmplitude}°",
                                value = customization.fluidAmplitude,
                                range = 0..10,
                                step = 1,
                                onValueChange = { customize(customization.copy(fluidAmplitude = it)) },
                            )
                        }
                    }
                }
                if (isPhone) {
                    item { SectionTitle("Dock 栏外观") }
                    items(DockStyle.entries, key = { it.name }) { style ->
                        MenuRow(
                            icon = when (style) {
                                DockStyle.LIQUID_GLASS -> Icons.Rounded.AutoAwesome
                                DockStyle.SOLID_M3E -> Icons.Rounded.RoundedCorner
                            },
                            title = style.title,
                            subtitle = if (reduced && style != DockStyle.SOLID_M3E) "省电模式下已自动切换为纯色胶囊" else style.subtitle,
                            click = { customize(customization.copy(dockStyle = style)) },
                            selected = customization.dockStyle == style,
                            modifier = Modifier.transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        )
                    }
                    item {
                        SliderAdjustmentRow(
                            title = "Dock 透明度",
                            valueLabel = "${customization.dockOpacity}%",
                            value = customization.dockOpacity,
                            range = 0..100,
                            step = 5,
                            onValueChange = { customize(customization.copy(dockOpacity = it)) },
                        )
                    }
                }
                item { SectionTitle("界面全局动效") }
                if (reduced) item { Text("省电模式已暂停动效", fontSize = 11.sp, color = Secondary, textAlign = TextAlign.Center) }
                item {
                    MenuRow(
                        Icons.Rounded.AutoAwesome,
                        "灵动（推荐）",
                        "Material 3 Expressive 弹性动效",
                        { customize(customization.applyPreset(AnimationMode.EXPRESSIVE)) },
                        customization.animationMode == AnimationMode.EXPRESSIVE,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
                item {
                    MenuRow(
                        Icons.Rounded.Animation,
                        "柔和",
                        "平顺克制，减少视觉跳跃",
                        { customize(customization.applyPreset(AnimationMode.SOFT)) },
                        customization.animationMode == AnimationMode.SOFT,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
                item {
                    MenuRow(
                        Icons.Rounded.Bolt,
                        "关闭",
                        "关闭过渡动画，最省电",
                        { customize(customization.applyPreset(AnimationMode.OFF)) },
                        customization.animationMode == AnimationMode.OFF,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            }
            SettingsSection.LYRICS -> {
                item { SectionTitle("歌词滚动动效") }
                items(LyricAnimationStyle.entries, key = { "lyric_anim_${it.name}" }) { style ->
                    MenuRow(
                        Icons.Rounded.Lyrics,
                        style.title,
                        style.subtitle,
                        { customize(customization.copy(lyricAnimationStyle = style)) },
                        customization.lyricAnimationStyle == style,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
                item {
                    val speedText = "%.1fx".format(customization.lyricSpringSpeed / 100f)
                    SliderAdjustmentRow(
                        title = "弹簧滚动速度",
                        valueLabel = speedText,
                        value = customization.lyricSpringSpeed,
                        range = 50..220,
                        step = 10,
                        onValueChange = { customize(customization.copy(lyricSpringSpeed = it)) },
                    )
                }
                if (customization.lyricAnimationStyle != LyricAnimationStyle.MINIMAL_GLIDE) {
                    item {
                        val staggerText = if (customization.lyricStaggerScale == 0) "关闭" else "${customization.lyricStaggerScale}%"
                        SliderAdjustmentRow(
                            title = "瀑布错峰幅度",
                            valueLabel = staggerText,
                            value = customization.lyricStaggerScale,
                            range = 0..200,
                            step = 10,
                            onValueChange = { customize(customization.copy(lyricStaggerScale = it)) },
                        )
                    }
                }
                item { SectionTitle("排版与字重") }
                item {
                    SliderAdjustmentRow(
                        title = "歌词字号",
                        valueLabel = "$lyricSize sp",
                        value = lyricSize,
                        range = 12..24,
                        step = 1,
                        onValueChange = setLyricSize,
                    )
                }
                item {
                    val lsSp = customization.lyricLetterSpacing / 10f
                    val lsLabel = if (lsSp > 0f) "+%.1f sp".format(lsSp) else "%.1f sp".format(lsSp)
                    SliderAdjustmentRow(
                        title = "歌词字间距",
                        valueLabel = lsLabel,
                        value = customization.lyricLetterSpacing,
                        range = -5..20,
                        step = 1,
                        onValueChange = { customize(customization.copy(lyricLetterSpacing = it)) },
                    )
                }
                item {
                    val previewBlur = rememberLyricBlurCache(lyricBlur, radius, strength)
                    MaterialSurface(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(customization.lyricSpacing.dp)) {
                            AppleLyricRow(LyricLine(0, "风轻轻吹过"), false, -1, false, false,
                                lyricSize, lyricCentered, previewBlur, { 0L }) {}
                            AppleLyricRow(LyricLine(2000, "听见每一句", "Hear every word"), true, 0, false, false,
                                lyricSize, lyricCentered, previewBlur, { 3500L }) {}
                            AppleLyricRow(LyricLine(5000, "音乐仍在继续"), false, 1, false, false,
                                lyricSize, lyricCentered, previewBlur, { 3500L }) {}
                        }
                    }
                }
                item { SectionTitle("显示与特效") }
                item {
                    ToggleRow(
                        "优先获取逐字歌词",
                        if (customization.preferWordSyncedLyrics) "网易云播放与本地均优先替换为逐字歌词" else "优先快速获取逐行歌词",
                        customization.preferWordSyncedLyrics,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        val nextVal = !customization.preferWordSyncedLyrics
                        customize(customization.copy(preferWordSyncedLyrics = nextVal, wordHighlight = if (nextVal) true else customization.wordHighlight))
                    }
                }
                item {
                    val weights = UiFontWeight.entries
                    val idx = weights.indexOf(customization.lyricFontWeight).coerceAtLeast(0)
                    SliderAdjustmentRow(
                        title = "歌词字体粗细",
                        valueLabel = "${customization.lyricFontWeight.title}${if (customization.lyricFontWeight == UiFontWeight.EXTRA_BOLD) " · AM" else ""}",
                        value = idx,
                        range = 0..weights.lastIndex,
                        step = 1,
                        onValueChange = { nextIdx ->
                            customize(customization.copy(lyricFontWeight = weights[nextIdx.coerceIn(0, weights.lastIndex)]))
                        },
                    )
                }
                item {
                    ToggleRow("显示翻译", "", customization.showTranslation,
                        modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                        customize(customization.copy(showTranslation = !customization.showTranslation))
                    }
                }
                item {
                    ToggleRow("显示音译歌词", "日韩/粤语歌曲罗马音与拼音", customization.showRomanization,
                        modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                        customize(customization.copy(showRomanization = !customization.showRomanization))
                    }
                }
                item {
                    ToggleRow("繁体转简体", "繁体歌词默认显示为简体中文", lyricSimplify,
                        modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) { setLyricSimplify(!lyricSimplify) }
                }
                item {
                    ToggleRow("歌词模糊", "柔化非当前句，可在下方自主调节深浅", lyricBlur,
                        modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) { setLyricBlur(!lyricBlur) }
                }
                if (lyricBlur) {
                    item {
                        SliderAdjustmentRow(
                            title = "歌词模糊强度",
                            valueLabel = "$strength%",
                            value = strength,
                            range = 10..100,
                            step = 5,
                            onValueChange = setStrength,
                        )
                    }
                    item {
                        SliderAdjustmentRow(
                            title = "歌词模糊半径",
                            valueLabel = "$radius dp",
                            value = radius,
                            range = 2..20,
                            step = 1,
                            onValueChange = setRadius,
                        )
                    }
                }
                item {
                    ToggleRow("歌词居中", if (lyricCentered) "居中对齐" else "左侧对齐", lyricCentered,
                        modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) { setLyricCentered(!lyricCentered) }
                }
                item {
                    ToggleRow("逐字连续高亮", "关闭后保留逐字源但停用扫光特效", customization.wordHighlight,
                        modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                        customize(customization.copy(wordHighlight = !customization.wordHighlight))
                    }
                }
                item {
                    ToggleRow("歌词边缘渐隐", "上下边缘柔和淡出", customization.edgeFade,
                        modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                        customize(customization.copy(edgeFade = !customization.edgeFade))
                    }
                }
                if (isPhone) {
                    item { SectionTitle("桌面悬浮歌词") }
                    item {
                        val overlayOn by DesktopLyricsOverlay.enabled.collectAsStateWithLifecycle()
                        val overlayLocked by DesktopLyricsOverlay.locked.collectAsStateWithLifecycle()
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ToggleRow(
                                title = "开启手机桌面悬浮歌词",
                                subtitle = if (overlayOn) "已在桌面悬浮显示当前歌词，支持上下拖动" else "切到其他应用时在屏幕上方悬浮显示歌词",
                                checked = overlayOn,
                                modifier = Modifier.transformedHeight(this@item, spec),
                                transformation = SurfaceTransformation(spec),
                            ) {
                                if (!overlayOn) {
                                    if (!DesktopLyricsOverlay.hasOverlayPermission(ctx)) {
                                        val intent = android.content.Intent(
                                            android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            android.net.Uri.parse("package:${ctx.packageName}"),
                                        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                        runCatching { ctx.startActivity(intent) }
                                        android.widget.Toast.makeText(ctx, "请先授予「显示在其他应用上层」权限", android.widget.Toast.LENGTH_LONG).show()
                                    } else {
                                        DesktopLyricsOverlay.setEnabled(ctx, true)
                                    }
                                } else {
                                    DesktopLyricsOverlay.setEnabled(ctx, false)
                                }
                            }
                            if (overlayOn) {
                                ToggleRow(
                                    title = "锁定悬浮歌词（防误触穿透）",
                                    subtitle = if (overlayLocked) "已锁定位置，点击穿透到底层应用" else "可上下拖拽调整悬浮歌词位置",
                                    checked = overlayLocked,
                                    modifier = Modifier.transformedHeight(this@item, spec),
                                    transformation = SurfaceTransformation(spec),
                                ) {
                                    DesktopLyricsOverlay.setLocked(!overlayLocked)
                                }
                            }
                        }
                    }
                }
                item { SectionTitle("时间校准") }
                item {
                    SliderAdjustmentRow(
                        title = "歌词时间",
                        valueLabel = if (lyricOffset == 0) "同步" else "%+d ms".format(lyricOffset),
                        value = lyricOffset,
                        range = -1_000..1_000,
                        step = 50,
                        onValueChange = setLyricOffset,
                    )
                }
                if (lyricsRepository != null) {
                    item { SectionTitle("离线歌词缓存") }
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (!lyricPrefetchRunning) {
                                MenuRow(
                                    icon = Icons.Rounded.CloudDownload,
                                    title = "批量预缓存本地歌词",
                                    subtitle = if (localSongs.isEmpty()) "暂无本地歌曲"
                                    else "已缓存 $lyricCachedTotal 份 · 永久保存本地，播放秒开",
                                    click = {
                                        if (localSongs.isEmpty()) return@MenuRow
                                        lyricPrefetchRunning = true
                                        lyricDoneCount = 0
                                        lyricSavedCount = 0
                                        lyricSkippedCount = 0
                                        lyricTotalCount = localSongs.size
                                        lyricCurrentTitle = ""
                                        lyricPrefetchJob = cacheScope.launch {
                                            try {
                                                for (song in localSongs) {
                                                    ensureActive()
                                                    lyricCurrentTitle = song.title
                                                    val already = withContext(Dispatchers.IO) {
                                                        lyricsRepository.hasCachedLyrics(
                                                            song.title, song.artist, song.album, song.durationMs, song.cloudId,
                                                        )
                                                    }
                                                    if (already) {
                                                        lyricSkippedCount++
                                                    } else {
                                                        var fetched: LyricsResult? = null
                                                        for (attempt in 0 until 2) {
                                                            fetched = runCatching {
                                                                lyricsRepository.findLyrics(
                                                                    title = song.title,
                                                                    artist = song.artist,
                                                                    album = song.album,
                                                                    durationMs = song.durationMs,
                                                                    cloudSongId = song.cloudId,
                                                                    forceRefresh = attempt > 0,
                                                                    preferWordSynced = customization.preferWordSyncedLyrics,
                                                                    localFilePath = song.filePath,
                                                                    localContentUri = song.contentUri,
                                                                )
                                                            }.getOrNull()
                                                            if (LyricTimeline.hasSyncedTimeline(fetched)) break
                                                            if (attempt == 0) delay(650)
                                                        }
                                                        if (LyricTimeline.hasSyncedTimeline(fetched)) lyricSavedCount++
                                                        delay(360)
                                                    }
                                                    lyricDoneCount++
                                                }
                                            } finally {
                                                lyricPrefetchRunning = false
                                                lyricCurrentTitle = ""
                                                lyricCachedTotal = withContext(Dispatchers.IO) { lyricsRepository.cachedCount() }
                                            }
                                        }
                                    },
                                    modifier = Modifier.transformedHeight(this@item, spec),
                                    transformation = SurfaceTransformation(spec),
                                )
                            } else {
                                MenuRow(
                                    icon = Icons.Rounded.Stop,
                                    title = "取消歌词预缓存 ($lyricDoneCount/$lyricTotalCount)",
                                    subtitle = if (lyricCurrentTitle.isNotBlank()) "正在获取：$lyricCurrentTitle · 已存 $lyricSavedCount · 跳过 $lyricSkippedCount"
                                    else "已存 $lyricSavedCount · 跳过 $lyricSkippedCount",
                                    click = { lyricPrefetchJob?.cancel() },
                                    modifier = Modifier.transformedHeight(this@item, spec),
                                    transformation = SurfaceTransformation(spec),
                                )
                            }
                            if (!lyricPrefetchRunning && lyricTotalCount > 0) {
                                Text(
                                    "上次批量缓存完成：新增 $lyricSavedCount 首 · 跳过已有 $lyricSkippedCount 首",
                                    fontSize = 11.sp,
                                    color = Secondary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            if (localSongs.isNotEmpty()) {
                                MenuRow(
                                    icon = Icons.Rounded.FileDownload,
                                    title = "导出已缓存歌词为 .lrc",
                                    subtitle = "批量输出至 Music/CloudWristMusic/Lyrics",
                                    click = {
                                        cacheScope.launch {
                                            val exported = withContext(Dispatchers.IO) {
                                                var count = 0
                                                for (song in localSongs) {
                                                    val saved = lyricsRepository.saved(song.title, song.artist, song.durationMs, song.album, song.cloudId)
                                                    if (saved != null && LyricTimeline.hasSyncedTimeline(saved)) {
                                                        if (com.cloudwrist.music.data.PlaylistAndLyricExporter.exportSongLyricToLrc(ctx, song.title, song.artist, saved) != null) {
                                                            count++
                                                        }
                                                    }
                                                }
                                                count
                                            }
                                            android.widget.Toast.makeText(
                                                ctx,
                                                if (exported > 0) "已导出 $exported 份 .lrc 歌词文件" else "暂无可导出的本地缓存歌词",
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    },
                                    modifier = Modifier.transformedHeight(this@item, spec),
                                    transformation = SurfaceTransformation(spec),
                                )
                                MenuRow(
                                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                                    title = "导出本地曲库为 .m3u8 歌单",
                                    subtitle = "标准 UTF-8 M3U8，方便跨设备迁移",
                                    click = {
                                        cacheScope.launch {
                                            val path = withContext(Dispatchers.IO) {
                                                com.cloudwrist.music.data.PlaylistAndLyricExporter.exportSongsToM3u8(ctx, "云腕本地曲库", localSongs)
                                            }
                                            android.widget.Toast.makeText(
                                                ctx,
                                                if (path != null) "已导出至 $path" else "导出失败，请检查存储权限",
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    },
                                    modifier = Modifier.transformedHeight(this@item, spec),
                                    transformation = SurfaceTransformation(spec),
                                )
                            }
                        }
                    }
                }
            }
            SettingsSection.POWER -> {
                items(PowerSavingMode.entries, key = { it.name }) { mode ->
                    MenuRow(Icons.Rounded.BatterySaver, mode.title,
                        when (mode) {
                            PowerSavingMode.SYSTEM -> if (systemPowerSaving) "跟随系统（当前已开启）" else "跟随系统（当前未开启）"
                            PowerSavingMode.ON -> "关闭常亮与复杂动效，纯黑 OLED 极省电"
                            PowerSavingMode.OFF -> "保持完整动效与动态背景"
                        },
                        { customize(customization.copy(powerSavingMode = mode)) }, customization.powerSavingMode == mode,
                        modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec))
                }
                item {
                    ToggleRow(
                        "歌词页保持常亮",
                        if (reduced) "省电模式下已自动关闭" else "关闭后可显著延长亮屏续航",
                        customization.keepLyricsScreenOn && !reduced,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        customize(customization.copy(keepLyricsScreenOn = !customization.keepLyricsScreenOn))
                    }
                }
                item {
                    val isPhone = LocalIsPhone.current
                    Text(
                        when {
                            reduced && isPhone -> "省电模式已生效：Dock 已降级为纯色 M3E · 已关闭液态玻璃折射、流体背景与歌词模糊"
                            isPhone -> "开启省电模式将自动停用 Dock 液态玻璃折射与毛玻璃采样、流体背景动效、歌词模糊与常亮，显著降低功耗"
                            reduced -> "省电模式已生效：纯黑底色 · 停用常亮/模糊/光晕 · 降低刷新率"
                            else -> "开启省电模式将自动切换纯黑省电背景、关闭常亮与离屏特效并降低轮询频率"
                        },
                        fontSize = if (isPhone) 12.sp else 10.sp,
                        lineHeight = if (isPhone) 17.sp else 14.sp,
                        color = Secondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            SettingsSection.DEVICE -> {
                item { SectionTitle("手机 ↔ 手表数据同步") }
                item {
                    val peerDesc = syncState.discoveredPeerName?.let { "已发现：$it" }
                        ?: syncState.savedPeerIp.takeIf { it.isNotBlank() }?.let { "上次同步：$it" }
                        ?: "同 Wi-Fi 下自动发现对端设备"
                    MenuRow(
                        icon = Icons.Rounded.Sync,
                        title = if (syncState.syncing) "正在同步数据…" else "立即手动同步数据",
                        subtitle = "$peerDesc · 上次 ${syncState.formattedLastSync()}",
                        click = {
                            if (!syncState.syncing) DeviceSyncScheduler.manualSync()
                        },
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
                item {
                    val cond = "Wi-Fi:${if (syncState.wifiConnected) "已连" else "未连"} · 蓝牙:${if (syncState.bluetoothConnected) "已连" else "未连"}"
                    ToggleRow(
                        title = "每小时自动同步",
                        subtitle = if (isPhone) "需同时连接 Wi-Fi 与手机蓝牙；失败每10分钟重试(最多3次)；打开手机端自动同步 · $cond" else "Wi-Fi+蓝牙在线自动同步 · $cond",
                        checked = syncState.autoSyncEnabled,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        DeviceSyncScheduler.setAutoSyncEnabled(!syncState.autoSyncEnabled)
                    }
                }
                item { SectionTitle("同步内容选择") }
                item {
                    ToggleRow(
                        title = "同步听歌统计",
                        subtitle = if (isPhone) "听歌时长、播放次数、最常听歌曲与每日热力图" else "听歌时长、次数与常听排行",
                        checked = syncState.syncStats,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        DeviceSyncScheduler.setSyncStats(!syncState.syncStats)
                    }
                }
                item {
                    ToggleRow(
                        title = "同步聚合收藏",
                        subtitle = if (isPhone) "本地与网易云红心收藏列表双向合并" else "本地与网易云收藏双向合并",
                        checked = syncState.syncFavorites,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        DeviceSyncScheduler.setSyncFavorites(!syncState.syncFavorites)
                    }
                }
                item {
                    ToggleRow(
                        title = "同步已下载的歌曲",
                        subtitle = if (isPhone) "局域网增量比对，默认同步全部缺失曲目并随曲打包封面与缓存歌词" else "局域网增量同步全部缺失曲目",
                        checked = syncState.syncDownloads,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        DeviceSyncScheduler.setSyncDownloads(!syncState.syncDownloads)
                    }
                }
                item {
                    ToggleRow(
                        title = if (isPhone) "同步不一致或缺失的歌曲信息" else "同步歌曲信息与歌词",
                        subtitle = if (isPhone) "同步两端缺失或不一致的歌曲标题、歌手、专辑、封面与逐字歌词" else "同步缺失/不一致的封面与歌词",
                        checked = syncState.syncSongInfo,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        DeviceSyncScheduler.setSyncSongInfo(!syncState.syncSongInfo)
                    }
                }
                item {
                    ToggleRow(
                        title = "同步音效预设与歌词偏移",
                        subtitle = if (isPhone) "自定义均衡器预设与单曲歌词时间偏移双向合并" else "均衡器预设与单曲歌词偏移",
                        checked = syncState.syncAudioAndOffsets,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        DeviceSyncScheduler.setSyncAudioAndOffsets(!syncState.syncAudioAndOffsets)
                    }
                }
                item {
                    ToggleRow(
                        title = "同步外观与歌词偏好",
                        subtitle = if (isPhone) "翻译/罗马音、逐字高亮、背景流光与下载音质偏好" else "歌词显示、流光与下载音质",
                        checked = syncState.syncSettings,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        DeviceSyncScheduler.setSyncSettings(!syncState.syncSettings)
                    }
                }
                item {
                    Text(
                        syncState.statusText,
                        fontSize = 11.sp,
                        color = Secondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                item { SectionTitle("蓝牙与音频联动") }
                item {
                    val btAutoResume by com.cloudwrist.music.playback.PlaybackExtrasHost.btAutoResume.collectAsStateWithLifecycle()
                    ToggleRow(
                        title = "连接蓝牙耳机自动续播",
                        subtitle = if (isPhone) "连上 A2DP 蓝牙耳机或车载蓝牙时自动恢复上次播放" else "连上蓝牙耳机自动恢复播放",
                        checked = btAutoResume,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        com.cloudwrist.music.playback.PlaybackExtrasHost.setBtAutoResume(!btAutoResume)
                    }
                }
                if (!isPhone) {
                    item { SectionTitle("手表省电息屏 (AOD)") }
                    item {
                        ToggleRow(
                            title = "省电息屏模式 (AOD)",
                            subtitle = "纯黑极简息屏，支持盲操与防烧屏",
                            checked = customization.watchAodEnabled,
                            modifier = Modifier.transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            customize(customization.copy(watchAodEnabled = !customization.watchAodEnabled))
                        }
                    }
                    if (customization.watchAodEnabled) {
                        item {
                            ToggleRow(
                                title = "省电息屏防烧屏保护",
                                subtitle = "低亮细字轮廓与每分钟像素微移",
                                checked = customization.watchAodBurnInProtection,
                                modifier = Modifier.transformedHeight(this, spec),
                                transformation = SurfaceTransformation(spec),
                            ) {
                                customize(customization.copy(watchAodBurnInProtection = !customization.watchAodBurnInProtection))
                            }
                        }
                        item {
                            ToggleRow(
                                title = "表盘/息屏盲操手势",
                                subtitle = if (customization.watchAodBlindGestures) "单击播停 · 左右滑切歌 · 双击退出"
                                else "已关闭：防误触，仅保留双击退出",
                                checked = customization.watchAodBlindGestures,
                                modifier = Modifier.transformedHeight(this, spec),
                                transformation = SurfaceTransformation(spec),
                            ) {
                                customize(customization.copy(watchAodBlindGestures = !customization.watchAodBlindGestures))
                            }
                        }
                    }
                }
                if (!isPhone) {
                    item { SectionTitle("手表旋钮与输入") }
                    items(WatchInputMode.entries, key = { it.name }) { mode ->
                        MenuRow(Icons.Rounded.Watch, mode.title, if (mode == WatchInputMode.XIAOMI_WATCH5) "Wear OS 版" else "",
                            { customize(customization.copy(watchInputMode = mode)) }, customization.watchInputMode == mode,
                            modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec))
                    }
                    item { SectionTitle("播放页旋转操作") }
                    items(RotaryAction.entries, key = { it.name }) { action ->
                        MenuRow(when (action) {
                        RotaryAction.VOLUME -> Icons.AutoMirrored.Rounded.VolumeUp
                        RotaryAction.PROGRESS -> Icons.Rounded.Tune
                        RotaryAction.FINE_SEEK -> Icons.Rounded.FastForward
                    },
                            action.title, "", { customize(customization.copy(rotaryAction = action)) }, customization.rotaryAction == action,
                            modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec))
                    }
                }
                item { SectionTitle("崩溃与运行诊断日志") }
                item {
                    var logs by remember { mutableStateOf(com.cloudwrist.music.util.CrashLogManager.listReports(ctx)) }
                    var expanded by remember { mutableStateOf(false) }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MenuRow(
                            icon = Icons.Rounded.BugReport,
                            title = if (logs.isEmpty()) "诊断日志（暂无崩溃）" else "崩溃日志（共 ${logs.size} 条）",
                            subtitle = logs.firstOrNull()?.preview ?: "异常自动落盘，免接 ADB 直接排查",
                            click = {
                                logs = com.cloudwrist.music.util.CrashLogManager.listReports(ctx)
                                expanded = !expanded
                            },
                            modifier = Modifier.transformedHeight(this@item, spec),
                            transformation = SurfaceTransformation(spec),
                        )
                        if (expanded) {
                            val latestText = logs.firstOrNull()?.fullText
                                ?: com.cloudwrist.music.util.CrashLogManager.exportDiagnosticBundle(ctx)
                            Text(
                                latestText.take(1200),
                                fontSize = if (isPhone) 11.sp else 9.sp,
                                lineHeight = if (isPhone) 15.sp else 12.sp,
                                color = Color.White.copy(alpha = 0.84f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .padding(10.dp),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                MenuRow(
                                    icon = Icons.Rounded.ContentCopy,
                                    title = "复制诊断报告",
                                    subtitle = "可发给开发者定位",
                                    click = {
                                        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                        cm?.setPrimaryClip(
                                            android.content.ClipData.newPlainText(
                                                "CloudWristMusic 诊断报告",
                                                com.cloudwrist.music.util.CrashLogManager.exportDiagnosticBundle(ctx),
                                            ),
                                        )
                                        android.widget.Toast.makeText(ctx, "诊断报告已复制到剪贴板", android.widget.Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.weight(1f).transformedHeight(this@item, spec),
                                    transformation = SurfaceTransformation(spec),
                                )
                            }
                            if (logs.isNotEmpty()) {
                                MenuRow(
                                    icon = Icons.Rounded.DeleteOutline,
                                    title = "清空崩溃日志",
                                    subtitle = "删除全部本地 .log 记录",
                                    click = {
                                        com.cloudwrist.music.util.CrashLogManager.clearAll(ctx)
                                        logs = emptyList()
                                        expanded = false
                                        android.widget.Toast.makeText(ctx, "已清空崩溃日志", android.widget.Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.transformedHeight(this@item, spec),
                                    transformation = SurfaceTransformation(spec),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SliderAdjustmentRow(
    title: String,
    valueLabel: String,
    value: Int,
    range: IntRange,
    step: Int = 1,
    onValueChange: (Int) -> Unit,
) {
    val isPhone = LocalIsPhone.current
    val haptics = rememberWatchHaptics()
    val reduced = LocalReducedMotion.current
    val safeStep = step.coerceAtLeast(1)
    val span = (range.last - range.first).coerceAtLeast(1).toFloat()
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentValue by rememberUpdatedState(value)

    var draggingFraction by remember { mutableStateOf<Float?>(null) }
    val isDragging = draggingFraction != null
    val liveFraction = ((value - range.first) / span).coerceIn(0f, 1f)
    val displayFraction = draggingFraction ?: liveFraction

    fun commitFraction(frac: Float) {
        val raw = range.first + frac.coerceIn(0f, 1f) * span
        val stepsFromStart = ((raw - range.first) / safeStep).roundToInt()
        val snapped = (range.first + stepsFromStart * safeStep).coerceIn(range.first, range.last)
        if (snapped != currentValue) {
            haptics.step()
            currentOnChange(snapped)
        }
    }

    val trackHeight by animateDpAsState(
        targetValue = if (isDragging) (if (isPhone) 14.dp else 12.dp) else (if (isPhone) 8.dp else 7.dp),
        animationSpec = if (reduced) snap() else spring(dampingRatio = 0.70f, stiffness = 420f),
        label = "slider-track-h",
    )

    MaterialSurface(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (isPhone) 16.dp else 12.dp,
                    vertical = if (isPhone) 12.dp else 9.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(if (isPhone) 8.dp else 6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    fontSize = if (isPhone) 15.sp else 12.sp,
                    lineHeight = if (isPhone) 20.sp else 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    valueLabel,
                    fontSize = if (isPhone) 13.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Accent,
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isPhone) 32.dp else 26.dp)
                    .pointerInput(range, safeStep) {
                        detectTapGestures { offset ->
                            val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            commitFraction(frac)
                        }
                    }
                    .pointerInput(range, safeStep) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                draggingFraction = frac
                                commitFraction(frac)
                            },
                            onDragEnd = { draggingFraction = null },
                            onDragCancel = { draggingFraction = null },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                draggingFraction = frac
                                commitFraction(frac)
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(trackHeight)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = if (isDragging) 0.24f else 0.16f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(displayFraction.coerceIn(0f, 1f))
                            .clip(CircleShape)
                            .background(Accent),
                    )
                }
            }
        }
    }
}

