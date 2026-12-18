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
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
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

private enum class BackdropMode(val title: String, val subtitle: String) {
    PLAIN("纯色", "最低功耗"), BLUR("封面模糊", "柔和沉浸"), FLUID("流体背景", "动态色场")
}
private enum class PlayerOverlay { NONE, VOLUME, PROGRESS, PLAYBACK_OPTIONS, LYRIC_SOURCE, LYRIC_TUNING, DOWNLOAD_QUALITY, SLEEP_TIMER, QUEUE, AUDIO_EFFECTS, COMMENTS, LYRIC_POSTER, EARBUD_CONTROLLER, QUALITY_PICKER }
private enum class SettingsSection(val title: String, val icon: ImageVector) {
    APPEARANCE("外观与动效", Icons.Rounded.Palette),
    LYRICS("歌词显示", Icons.Rounded.Lyrics),
    DOWNLOAD("下载音质", Icons.Rounded.Download),
    DEVICE("设备与同步", Icons.Rounded.Devices),
    POWER("省电模式", Icons.Rounded.BatterySaver),
}
private val LocalAccent = staticCompositionLocalOf { Color(0xFFFA425A) }
internal val LocalReducedMotion = staticCompositionLocalOf { false }
private val LocalCoverRefreshNonce = compositionLocalOf { 0 }
internal val LocalIsPhone = staticCompositionLocalOf { false }
internal val LocalIsXiaomiWatch = staticCompositionLocalOf { false }
internal val LocalPhoneBack = staticCompositionLocalOf<(() -> Unit)?> { null }
internal val LocalPhoneBottomBarInset = staticCompositionLocalOf { 0.dp }

@Composable
internal fun rememberIsPhoneDevice(): Boolean {
    val config = LocalConfiguration.current
    val isWatchUi = (config.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_WATCH
    return !isWatchUi && !config.isScreenRound && config.smallestScreenWidthDp >= 300
}
private val LocalSurfaceTone = staticCompositionLocalOf { Color(0xFF24212B) }
private val LocalBackdropMode = staticCompositionLocalOf { BackdropMode.PLAIN }
private val Accent: Color @Composable get() = LocalAccent.current
private val Mint: Color @Composable get() = MaterialTheme.colorScheme.secondary
private val Background = Color(0xFF000000)
private val Surface = Color(0xFF202124)
private val Foreground = Color(0xFFFFFFFF)
private val Secondary: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
private val LocalCoverTone = staticCompositionLocalOf { Color(0xFF403842) }
private val LocalCoverLuminance = staticCompositionLocalOf { 0.25f }
private val LocalSecondaryCoverTone = staticCompositionLocalOf { Color(0xFF323A52) }
private val OptionCorner = 28.dp
private val SongCorner = 32.dp
private val SongPressedCorner = 15.dp
private val OptionPressedCorner = 14.dp
private val OptionPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)

@Composable
private fun optionFill(selected: Boolean = false): Color {
    val colors = MaterialTheme.colorScheme
    return if (selected) {
        lerp(colors.primaryContainer, colors.surfaceContainerHigh, 0.22f).copy(alpha = 0.90f)
    } else {
        colors.surfaceContainer.copy(alpha = 0.84f)
    }
}

internal class WatchHaptics(private val view: View, private val disableHaptics: Boolean = false) {
    fun tap() {
        if (disableHaptics) return
        runCatching { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
    }

    fun step() {
        if (disableHaptics) return
        runCatching { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    }

    fun toggle(checked: Boolean) {
        if (disableHaptics) return
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (checked) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        runCatching { view.performHapticFeedback(code) }
    }

    fun confirm() {
        if (disableHaptics) return
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        runCatching { view.performHapticFeedback(code) }
    }
}

@Composable
internal fun rememberWatchHaptics(): WatchHaptics {
    val view = LocalView.current
    val isXiaomiWatch = LocalIsXiaomiWatch.current
    return remember(view, isXiaomiWatch) { WatchHaptics(view, disableHaptics = isXiaomiWatch) }
}

@Composable
internal fun KeepScreenOn(enabled: Boolean) {
    val context = LocalContext.current
    DisposableEffect(context, enabled) {
        if (!enabled) return@DisposableEffect onDispose {}
        var current = context
        while (current is ContextWrapper && current !is Activity) current = current.baseContext
        val window = (current as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}

@Composable
private fun rememberSystemPowerSaveMode(): Boolean {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val power = remember(context) { context.getSystemService(Context.POWER_SERVICE) as PowerManager }
    var enabled by remember(power) { mutableStateOf(power.isPowerSaveMode) }
    DisposableEffect(context, lifecycle, power) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) { enabled = power.isPowerSaveMode }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) enabled = power.isPowerSaveMode
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED)
        lifecycle.addObserver(observer)
        enabled = power.isPowerSaveMode
        onDispose { context.unregisterReceiver(receiver); lifecycle.removeObserver(observer) }
    }
    return enabled
}

@Composable
private fun motionDuration(duration: Int): Int = if (LocalReducedMotion.current) 0
    else LocalUiCustomization.current.duration(duration)

@android.annotation.SuppressLint("RestrictedApi")
@Composable
fun CloudMusicApp(
    repository: LocalMusicRepository,
    playerConnection: PlayerConnection,
    permissionGranted: Boolean,
    requestPermission: () -> Unit,
    externalRoute: String? = null,
    onExternalRouteConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberSwipeDismissableNavController()
    val swipeDismissState = rememberSwipeToDismissBoxState()
    val navHostState = rememberSwipeDismissableNavHostState(swipeDismissState)
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "home"

    var homePage by rememberSaveable { mutableIntStateOf(1) }
    var cloudActive by rememberSaveable { mutableStateOf(false) }
    var libraryNetEaseMode by rememberSaveable { mutableStateOf(false) }
    var coverRefreshNonce by remember { mutableIntStateOf(0) }
    var refreshingCovers by remember { mutableStateOf(false) }
    var playerOverlay by rememberSaveable { mutableStateOf(PlayerOverlay.NONE) }
    var aodMinimalMode by rememberSaveable { mutableStateOf(false) }
    val handoffPeers by PlaybackHandoffManager.peers.collectAsStateWithLifecycle()
    var progressFromOptions by rememberSaveable { mutableStateOf(false) }
    val musicVolume = rememberMusicVolume()
    var sourceSongs by remember { mutableStateOf(emptyList<Song>()) }
    val handoffIsPhone = LocalIsPhone.current
    val deleteRequestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            Toast.makeText(context, "已清理选中歌曲", Toast.LENGTH_SHORT).show()
        }
        scope.launch {
            sourceSongs = repository.loadSongs()
        }
    }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val local by remember(playerConnection) {
        playerConnection.state.map { it.copy(positionMs = 0) }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = com.cloudwrist.music.playback.PlayerUiState())
    val remote by remember {
        CloudSessionBridge.state.map { it.copy(positionMs = 0) }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = com.cloudwrist.music.remote.RemotePlayerState())
    val localPosition = remember(playerConnection) {
        playerConnection.state.map { it.positionMs }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = 0L)
    val remotePosition = remember {
        CloudSessionBridge.state.map { it.positionMs }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = 0L)
    val currentNetEaseTrack by playerConnection.currentNetEaseTrack.collectAsStateWithLifecycle()

    val lyricsRepository = remember { LyricsRepository(context) }
    val netEaseDirect = remember { NetEaseDirectRepository.getInstance(context) }
    val externalMusic = remember { ExternalMusicRepository() }
    var recentExternalTracks by remember { mutableStateOf<Map<String, ExternalTrack>>(emptyMap()) }
    val listeningStats = remember(context) { ListeningStatsRepository(context) }
    val unifiedFavorites = remember(context) { UnifiedFavoritesRepository(context) }
    val netEaseDownloads = remember { NetEaseDownloadRepository(context) }
    DisposableEffect(handoffIsPhone, listeningStats, unifiedFavorites, netEaseDownloads) {
        DeviceSyncScheduler.start(
            context = context,
            isPhone = handoffIsPhone,
            statsRepository = listeningStats,
            favoritesRepository = unifiedFavorites,
            downloadRepository = netEaseDownloads,
            onTrackReceived = { trackTitle ->
                scope.launch {
                    Toast.makeText(context, "已收到传来的《$trackTitle》", Toast.LENGTH_SHORT).show()
                }
            },
        )
        onDispose { }
    }
    val favoriteItems by unifiedFavorites.items.collectAsStateWithLifecycle()
    val isXiaomiWatch = remember(context) { XiaomiWatchCompat.isXiaomiWatch(context) }
    val currentExternalTrack by playerConnection.currentExternalTrack.collectAsStateWithLifecycle()
    val netEaseAccount by netEaseDirect.account.collectAsStateWithLifecycle()
    val likedSongIds by netEaseDirect.likedSongIds.collectAsStateWithLifecycle()
    val sleepTimerState by playerConnection.sleepTimerState.collectAsStateWithLifecycle()
    val eqPreset by playerConnection.eqPreset.collectAsStateWithLifecycle()
    val btAutoResume by PlaybackExtrasHost.btAutoResume.collectAsStateWithLifecycle()
    val loudnessNorm by PlaybackExtrasHost.loudnessNorm.collectAsStateWithLifecycle()
    val smoothFade by PlaybackExtrasHost.smoothFade.collectAsStateWithLifecycle()
    val crossfadeSeconds by PlaybackExtrasHost.crossfadeSeconds.collectAsStateWithLifecycle()
    val isPhoneInit = LocalIsPhone.current
    LaunchedEffect(isPhoneInit) {
    }
    val carLyricBroadcast by PlaybackExtrasHost.carLyricBroadcast.collectAsStateWithLifecycle()
    val customEqBands by playerConnection.customEqBands.collectAsStateWithLifecycle()
    val playbackSpeed by playerConnection.playbackSpeed.collectAsStateWithLifecycle()
    val isHeartbeatActive by playerConnection.isHeartbeatActive.collectAsStateWithLifecycle()
    val downloadStatuses by netEaseDownloads.statuses.collectAsStateWithLifecycle()

    LaunchedEffect(netEaseAccount?.uid) {
        if (netEaseAccount != null) {
            netEaseDirect.refreshLikedSongIds()
        }
    }
    LaunchedEffect(externalRoute) {
        if (!externalRoute.isNullOrBlank()) {
            onExternalRouteConsumed()
            if (externalRoute == "netease/heartbeat") {
                libraryNetEaseMode = true
            }
            runCatching { navController.navigate(externalRoute) }
        }
    }

    val preferences = remember { context.getSharedPreferences("appearance", Context.MODE_PRIVATE) }
    val songInfo = remember { SongInfoRepository(context) }
    val catalog by songInfo.catalog.collectAsStateWithLifecycle()
    LaunchedEffect(songInfo) { songInfo.load() }
    val songs by produceState(sourceSongs, sourceSongs, songInfo) {
        val keyed = withContext(Dispatchers.Default) { sourceSongs.map { it to SongInfoMatch.key(it) } }
        var previous = emptyMap<String, Pair<com.cloudwrist.music.data.SongInfo?, Song>>()
        songInfo.catalog.collect { latest ->
            value = withContext(Dispatchers.Default) {
                val next = HashMap<String, Pair<com.cloudwrist.music.data.SongInfo?, Song>>(keyed.size)
                val decorated = keyed.map { (song, key) ->
                    val info = latest.entries[key]
                    val row = previous[key]?.takeIf { it.first == info }?.second ?: songInfo.decorate(song, info)
                    next[key] = info to row
                    row
                }
                previous = next
                decorated
            }
        }
    }
    val scanner = remember(songInfo, scope, lyricsRepository) { SongInfoScanner(songInfo, scope, lyricsRepository) }
    var automaticInfo by remember { mutableStateOf(preferences.getBoolean("automatic_song_info", false)) }
    var skipExistingInfo by remember { mutableStateOf(preferences.getBoolean("skip_song_info", true)) }
    val activeSong = remember(songs, local.mediaId) { songs.firstOrNull { it.id.toString() == local.mediaId } }
    val isPhoneDevice = rememberIsPhoneDevice()
    LaunchedEffect(automaticInfo, isPhoneDevice, activeSong?.contentUri, catalog.ready) {
        if (catalog.ready && activeSong != null && (automaticInfo || isPhoneDevice)) {
            songInfo.fetch(activeSong, skipExisting = true, automatic = !isPhoneDevice)
        }
    }
    var customization by remember { mutableStateOf(UiCustomization.load(preferences)) }
    DisposableEffect(handoffIsPhone) {
        PlaybackHandoffManager.start(context, handoffIsPhone) { payload ->
            scope.launch(Dispatchers.Main) {
                if (payload.batchOfflineTracks.isNotEmpty()) {
                    val count = payload.batchOfflineTracks.size
                    Toast.makeText(context, "收到手机离线推送（$count 首），正在后台缓存…", Toast.LENGTH_SHORT).show()
                    scope.launch(Dispatchers.IO) {
                        var done = 0
                        for (item in payload.batchOfflineTracks) {
                            val tr = com.cloudwrist.music.data.NetEaseTrack(
                                id = item.netEaseId,
                                title = item.title,
                                artist = item.artist.ifBlank { "未知音乐人" },
                                album = item.album,
                                durationMs = item.durationMs,
                                coverUrl = item.coverUrl,
                            )
                            val ok = runCatching {
                                netEaseDownloads.downloadTrack(
                                    track = tr,
                                    directRepo = netEaseDirect,
                                    quality = customization.downloadQuality,
                                )
                            }.isSuccess
                            if (ok) done++
                        }
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "离线推送完成：已缓存 $done/$count 首", Toast.LENGTH_SHORT).show()
                        }
                    }
                    return@launch
                }
                if (payload.netEaseId > 0L) {
                    val tr = com.cloudwrist.music.data.NetEaseTrack(
                        id = payload.netEaseId,
                        title = payload.title,
                        artist = payload.artist.ifBlank { "未知音乐人" },
                        album = payload.album,
                        durationMs = payload.durationMs,
                        coverUrl = payload.coverUrl,
                    )
                    playerConnection.playNetEase(tr, listOf(tr))
                    if (payload.positionMs > 1_000L) {
                        delay(1_200)
                        playerConnection.seekTo(payload.positionMs)
                    }
                    Toast.makeText(context, "已接力播放：${payload.title}", Toast.LENGTH_SHORT).show()
                } else {
                    val match = sourceSongs.firstOrNull {
                        it.title.equals(payload.title, ignoreCase = true)
                    }
                    if (match != null) {
                        playerConnection.play(match, sourceSongs)
                        if (payload.positionMs > 1_000L) {
                            delay(600)
                            playerConnection.seekTo(payload.positionMs)
                        }
                        Toast.makeText(context, "已接力播放：${match.title}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        onDispose { }
    }
    var lyricSize by remember { mutableIntStateOf(preferences.getInt("lyric_size", 16).coerceIn(12, 24)) }
    var radius by remember { mutableIntStateOf(preferences.getInt("lyric_blur_radius", 6).coerceIn(2, 20)) }
    var strength by remember { mutableIntStateOf(preferences.getInt("lyric_blur_strength", 100).coerceIn(0, 100)) }
    val defaultBackdropMode = if (isXiaomiWatch) BackdropMode.PLAIN else BackdropMode.FLUID
    var backdropMode by remember { mutableStateOf(runCatching { BackdropMode.valueOf(preferences.getString("backdrop_mode", defaultBackdropMode.name)!!) }.getOrDefault(defaultBackdropMode)) }
    var backdropBlur by remember { mutableIntStateOf(preferences.getInt("backdrop_blur", 18).coerceIn(4, 18)) }
    var lyricBlur by remember { mutableStateOf(preferences.getBoolean("lyric_blur_v3", true)) }
    var lyricCentered by remember { mutableStateOf(preferences.getBoolean("lyric_centered_v2", true)) }
    var lyricSimplify by remember { mutableStateOf(preferences.getBoolean("lyric_simplify", true)) }
    var lyricOffset by remember { mutableIntStateOf(preferences.getInt("lyric_offset_v2", 120).coerceIn(-1_000, 1_000)) }
    val songLyricOffsetPrefs = remember { context.getSharedPreferences("song_lyric_offsets", Context.MODE_PRIVATE) }
    var songLyricOffsetNonce by remember { mutableIntStateOf(0) }
    var hideStartupDisclaimer by remember { mutableStateOf(preferences.getBoolean("hide_startup_disclaimer", false)) }
    var showStartupDisclaimer by remember { mutableStateOf(!hideStartupDisclaimer) }
    val localTrackUri = remember(local.mediaId, activeSong?.contentUri) {
        activeSong?.contentUri ?: local.mediaId?.toLongOrNull()?.takeIf { it > 0L }?.let {
            android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it).toString()
        }
    }
    val effectiveArtworkUri = remember(
        activeSong?.artworkUri,
        local.mediaId,
        local.artworkUri,
        currentNetEaseTrack?.id,
        currentNetEaseTrack?.coverUrl,
        currentExternalTrack?.mediaId,
        currentExternalTrack?.coverUrl,
    ) {
        when {
            local.isNetEaseDirect -> currentNetEaseTrack
                ?.takeIf { "${com.cloudwrist.music.playback.PlayerUiState.NETEASE_MEDIA_PREFIX}${it.id}" == local.mediaId }
                ?.coverUrl?.takeIf { it.isNotBlank() } ?: local.artworkUri
            local.isExternalDirect -> currentExternalTrack
                ?.takeIf { it.mediaId == local.mediaId }
                ?.coverUrl?.takeIf { it.isNotBlank() } ?: local.artworkUri
            else -> activeSong?.artworkUri?.takeIf { it.isNotBlank() } ?: local.artworkUri
        }
    }
    var artworkLoading by remember(effectiveArtworkUri, localTrackUri) { mutableStateOf(localTrackUri != null || !effectiveArtworkUri.isNullOrBlank()) }
    val activeInfoKey = remember(activeSong) { activeSong?.let(SongInfoMatch::key) }
    val artwork = rememberArtwork(
        uri = effectiveArtworkUri,
        trackUri = localTrackUri,
        repository = songInfo,
        informationKey = activeInfoKey,
        highResCover = isPhoneDevice,
        refreshNonce = coverRefreshNonce,
    ) { artworkLoading = false }
    val systemPowerSaving = rememberSystemPowerSaveMode()
    val reduced = customization.powerSavingMode.isEnabled(systemPowerSaving)
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()

    suspend fun reload() {
        if (loading) return
        loading = true; error = null
        try {
            netEaseDownloads.reload()
            sourceSongs = if (permissionGranted) repository.loadSongs() else netEaseDownloads.toLocalSongs()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = "音乐读取失败，请重试"
        } finally {
            loading = false
        }
    }
    LaunchedEffect(permissionGranted) { reload() }

    val isRemote = cloudActive && (currentRoute == "cloud_home" || playerOverlay != PlayerOverlay.NONE)
    LaunchedEffect(local.playing, homePage, currentRoute, playerOverlay, reduced, lifecycleState, isRemote) {
        val needsPosition = !isRemote && ((currentRoute == "home" && homePage > 0) || playerOverlay == PlayerOverlay.PROGRESS)
        if (needsPosition && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) {
            playerConnection.refresh()
            if (homePage == 2 && local.playing) {
                delay(80)
                playerConnection.refresh()
            }
        }
        while (needsPosition && local.playing && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) {
            delay(if (reduced) 1_500 else if (!handoffIsPhone) { if (homePage == 2 || playerOverlay == PlayerOverlay.PROGRESS) 450 else 1_000 } else if (homePage == 2 || playerOverlay == PlayerOverlay.PROGRESS) 250 else if (homePage == 1) 350 else 1_000)
            playerConnection.refresh()
        }
    }
    LaunchedEffect(currentRoute, remote.connected, remote.source, lifecycleState, isRemote) {
        val needsRemote = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && (currentRoute == "cloud_home" || isRemote)
        if (needsRemote) CloudSessionBridge.refresh(context)
        while (needsRemote && !remote.connected) {
            delay(4_000)
            CloudSessionBridge.refresh(context)
        }
    }
    LaunchedEffect(isRemote, remote.playing, lifecycleState, reduced, currentRoute, playerOverlay, homePage) {
        val needsPosition = isRemote && ((currentRoute == "cloud_home" && homePage > 0) || playerOverlay == PlayerOverlay.PROGRESS)
        if (needsPosition && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) {
            CloudSessionBridge.refreshPosition()
        }
        while (needsPosition && remote.playing && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) {
            delay(if (reduced) 1_200 else if (homePage == 2) 500 else 900)
            CloudSessionBridge.refreshPosition()
        }
    }

    val localTitle = activeSong?.title ?: local.title
    val localArtist = activeSong?.artist ?: local.artist
    val title = if (isRemote) remote.title else localTitle
    val artist = if (isRemote) remote.artist else localArtist
    val duration = if (isRemote) remote.durationMs else local.durationMs
    val position = if (isRemote) remotePosition else localPosition
    val album = if (isRemote) remote.album else activeSong?.album ?: local.album
    val activeCloudSongId = if (isRemote) remote.songId else (activeSong?.cloudId ?: local.netEaseSongId)
    val localLyricFilePath = if (isRemote) null else activeSong?.filePath
    val localLyricUri = if (isRemote) null else localTrackUri
    var lyricRetryNonce by remember(title, artist, album, duration) { mutableIntStateOf(0) }
    var wordUpgradeNonce by remember(title, artist, album, duration) { mutableIntStateOf(0) }
    var manualLyricOverride by remember(title, artist, album, duration) { mutableStateOf<LyricsResult?>(null) }
    val lyric = rememberLyrics(
        repository = lyricsRepository,
        title = title,
        artist = artist,
        album = album,
        duration = duration,
        id = activeCloudSongId,
        official = if (isRemote) remote.lyrics else null,
        enabled = if (isRemote) remote.connected else local.mediaId != null,
        retryNonce = lyricRetryNonce,
        preferWordSynced = customization.preferWordSyncedLyrics,
        localFilePath = localLyricFilePath,
        localContentUri = localLyricUri,
        bypassLocalForWordUpgrade = wordUpgradeNonce > 0,
    )
    val effectiveLyric = manualLyricOverride ?: lyric.first
    // Do NOT read position.value at top-level composition scope (which forced full-tree recomposition
    // every 450ms on Galaxy Watch 7). Collect position inside snapshotFlow only when broadcast is active.
    LaunchedEffect(carLyricBroadcast, effectiveLyric, local.playing, isRemote) {
        if (!carLyricBroadcast || isRemote || !local.playing) return@LaunchedEffect
        val parsed = effectiveLyric?.let { LyricTimeline.parse(it, preferWordSynced = false) }.orEmpty()
        if (parsed.isEmpty()) return@LaunchedEffect
        var lastLine = ""
        androidx.compose.runtime.snapshotFlow { position.value }.collect { posMs ->
            val idx = parsed.indexOfLast { it.timeMs <= posMs }.coerceAtLeast(0)
            val line = parsed.getOrNull(idx)?.text.orEmpty()
            if (line.isNotBlank() && line != lastLine) {
                lastLine = line
                PlaybackExtrasHost.updateAvrcpLyric(line)
            }
        }
    }

    val themeArtwork = if (cloudActive && remote.connected) remote.artwork else artwork
    var backdropArtwork by remember { mutableStateOf(themeArtwork) }
    LaunchedEffect(themeArtwork, artworkLoading, isRemote) {
        if (themeArtwork == null && !isRemote && artworkLoading) return@LaunchedEffect
        backdropArtwork = themeArtwork
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.cloudwrist.music.playback.WidgetStateStore.saveCoverAndNotify(context, themeArtwork)
        }
    }
    val systemColors = remember(context) { runCatching { dynamicColorScheme(context) }.getOrNull() }
    val fallbackColors = remember(systemColors) {
        val seed = systemColors?.primary
        if (seed != null) mediaColorScheme(seed) else mediaColorScheme(null)
    }
    val artworkTheme = rememberArtworkTheme(themeArtwork, fallbackColors, !isRemote && artworkLoading)
    val colors = artworkTheme.colors
    val coverTone = artworkTheme.seed
    val secondaryCoverTone = artworkTheme.secondarySeed
    val coverLuminance = artworkTheme.coverLuminance
    val accent = colors.primary

    val isPhone = rememberIsPhoneDevice()
    val rootHazeState = remember { HazeState() }
    val activeHazeState = if (!reduced && customization.dockStyle == DockStyle.FROSTED) rootHazeState else null

    CompositionLocalProvider(
        LocalIsPhone provides isPhone,
        LocalIsXiaomiWatch provides isXiaomiWatch,
        LocalSongInfo provides songInfo,
        LocalCoverTone provides coverTone,
        LocalCoverLuminance provides coverLuminance,
        LocalSecondaryCoverTone provides secondaryCoverTone,
        LocalHazeState provides activeHazeState,
        LocalAccent provides accent,
        LocalSurfaceTone provides colors.surfaceContainer,
        LocalBackdropMode provides backdropMode,
        LocalReducedMotion provides reduced,
        LocalCoverRefreshNonce provides coverRefreshNonce,
        LocalUiCustomization provides customization,
        LocalIndication provides remember(accent) { ripple(color = accent) },
    ) {
        val appTypography = remember(customization.useSystemFont, customization.globalFontWeight) {
            // Register ONLY Normal (400) for HarmonyOS Sans so Android Skia enables real FontSynthesis.Weight
            // for Medium/SemiBold/Bold/ExtraBold instead of rendering every bold text in 400 Regular!
            val fontFamily = if (customization.useSystemFont) {
                FontFamily.Default
            } else {
                FontFamily(Font(R.font.harmonyos_sans_sc_regular, FontWeight.Normal))
            }
            val base = Typography()
            val w = customization.globalFontWeight
            fun androidx.compose.ui.text.TextStyle.applyGlobalFont() =
                copy(fontFamily = fontFamily, fontWeight = w.shiftWeight(fontWeight))
            Typography(
                arcLarge = base.arcLarge.copy(fontFamily = fontFamily, fontWeight = w.shiftWeight(base.arcLarge.fontWeight)),
                arcMedium = base.arcMedium.copy(fontFamily = fontFamily, fontWeight = w.shiftWeight(base.arcMedium.fontWeight)),
                arcSmall = base.arcSmall.copy(fontFamily = fontFamily, fontWeight = w.shiftWeight(base.arcSmall.fontWeight)),
                displayLarge = base.displayLarge.applyGlobalFont(),
                displayMedium = base.displayMedium.applyGlobalFont(),
                displaySmall = base.displaySmall.applyGlobalFont(),
                titleLarge = base.titleLarge.applyGlobalFont(),
                titleMedium = base.titleMedium.applyGlobalFont(),
                titleSmall = base.titleSmall.applyGlobalFont(),
                labelLarge = base.labelLarge.applyGlobalFont(),
                labelMedium = base.labelMedium.applyGlobalFont(),
                labelSmall = base.labelSmall.applyGlobalFont(),
                bodyLarge = base.bodyLarge.applyGlobalFont(),
                bodyMedium = base.bodyMedium.applyGlobalFont(),
                bodySmall = base.bodySmall.applyGlobalFont(),
                bodyExtraSmall = base.bodyExtraSmall.applyGlobalFont(),
                numeralExtraLarge = base.numeralExtraLarge.applyGlobalFont(),
                numeralLarge = base.numeralLarge.applyGlobalFont(),
                numeralMedium = base.numeralMedium.applyGlobalFont(),
                numeralSmall = base.numeralSmall.applyGlobalFont(),
                numeralExtraSmall = base.numeralExtraSmall.applyGlobalFont(),
            )
        }
        MaterialTheme(
            colorScheme = colors,
            typography = appTypography,
            motionScheme = when {
                reduced || !customization.animationsEnabled -> DisabledMotionScheme
                customization.animationMode == AnimationMode.SOFT -> MotionScheme.standard()
                else -> MotionScheme.expressive()
            },
        ) {
            val showTimeText = !isPhone &&
                playerOverlay !in listOf(PlayerOverlay.VOLUME, PlayerOverlay.PROGRESS) &&
                currentRoute !in listOf("netease/qr", "netease/phone", "about/dev_qr") &&
                !((currentRoute == "home" || currentRoute == "cloud_home") && homePage == 2)

            val localBadge = when {
                local.isNetEaseDirect -> {
                    val dl = local.netEaseSongId?.let { downloadStatuses[it] is DownloadStatus.Downloaded } == true
                    if (dl) "网易云 · 离线" else "网易云"
                }
                local.isExternalDirect -> {
                    val srcLabel = currentExternalTrack?.source?.label ?: "聚合"
                    "全网 · $srcLabel"
                }
                activeSong?.origin == SongOrigin.NETEASE_DOWNLOAD -> "已下载"
                activeSong?.origin == SongOrigin.WATCH_NETEASE -> "手表网易云"
                else -> null
            }

            val backdropImage by produceState<ImageBitmap?>(
                initialValue = remember(backdropArtwork) { backdropArtwork?.asImageBitmap() },
                backdropArtwork,
                backdropMode,
                backdropBlur,
            ) {
                val bmp = backdropArtwork
                if (bmp == null) {
                    value = null
                } else if (backdropMode == BackdropMode.BLUR) {
                    value = withContext(Dispatchers.Default) {
                        preBlurBackdropBitmap(bmp, backdropBlur).asImageBitmap()
                    }
                } else {
                    value = bmp.asImageBitmap()
                }
            }
            val isCurrentlyPlaying = if (isRemote) remote.playing else local.playing
            val animateAurora = backdropMode == BackdropMode.FLUID &&
                customization.backgroundStrength > 0 &&
                lifecycleState.isAtLeast(Lifecycle.State.RESUMED) &&
                customization.fluidDrift &&
                customization.fluidAmplitude > 0 &&
                customization.animationMode != AnimationMode.OFF &&
                !reduced &&
                (isPhone || (isCurrentlyPlaying && homePage > 0 && !aodMinimalMode))
            val sharedAuroraPhase = if (animateAurora) {
                rememberInfiniteTransition(label = "apple-aurora").animateFloat(
                    initialValue = 0f,
                    targetValue = (2.0 * PI).toFloat(),
                    animationSpec = infiniteRepeatable(
                        animation = tween((customization.fluidPeriod * 1_200).coerceIn(10_000, 48_000), easing = LinearEasing),
                        repeatMode = RepeatMode.Restart,
                    ),
                    label = "aurora-phase",
                )
            } else remember { mutableFloatStateOf(0f) }

            val rootColorDuration = if (reduced || !customization.animationsEnabled) 0 else 420
            val rootTone = animateColorAsState(coverTone, tween(rootColorDuration), label = "root-monet-tone")


    val forceRefreshPhoneCovers: () -> Unit = {
        if (!refreshingCovers) {
            refreshingCovers = true
            Toast.makeText(context, "正在刷新 1024px 高清封面…", Toast.LENGTH_SHORT).show()
            scope.launch {
                ArtworkRepository.clearDiskCache(context)
                val infoUpgraded = runCatching {
                    songInfo.forceRefreshAllCovers(
                        localSongs = songs,
                        priorityTrackUri = activeSong?.contentUri,
                    )
                }.getOrDefault(0)
                val dlUpgraded = runCatching { netEaseDownloads.refreshDownloadedCovers() }.getOrDefault(0)
                ArtworkRepository.clearDiskCache(context)
                coverRefreshNonce++
                reload()
                refreshingCovers = false
                Toast.makeText(context, "高清封面已刷新（更新 ${infoUpgraded + dlUpgraded} 项）", Toast.LENGTH_SHORT).show()
            }
        }
    }
            val activeBackdropSurface = if (currentRoute == "home" || currentRoute == "cloud_home") {
                if (homePage == 2) BackdropSurface.LYRICS else if (homePage == 1) BackdropSurface.PLAYER else BackdropSurface.LIST
            } else {
                BackdropSurface.LIST
            }
            var activeDestinationCount by remember { mutableIntStateOf(0) }
            @Composable
            fun DestinationScreen(
                surface: BackdropSurface = BackdropSurface.LIST,
                showPhoneBack: Boolean = currentRoute != "home",
                content: @Composable BoxScope.() -> Unit,
            ) {
                DisposableEffect(Unit) {
                    activeDestinationCount++
                    onDispose { activeDestinationCount = (activeDestinationCount - 1).coerceAtLeast(0) }
                }
                val backAction: (() -> Unit)? = if (isPhone && showPhoneBack) {
                    { navController.popBackStack() }
                } else {
                    null
                }
                CompositionLocalProvider(LocalPhoneBack provides backAction) {
                    Box(
                        Modifier.fillMaxSize().drawBehind {
                            val base = if (reduced) Background else lerp(Background, rootTone.value, 0.14f)
                            drawRect(base)
                        },
                    ) {
                        val hazeState = LocalHazeState.current
                        Box(
                            Modifier
                                .fillMaxSize()
                                .then(if (hazeState != null) Modifier.hazeSource(hazeState) else Modifier),
                        ) {
                            Backdrop(backdropImage, surface, sharedAuroraPhase)
                        }
                        content()
                    }
                }
            }

            // Transition-only underlay live Backdrop behind SwipeDismissableNavHost:
            // - At rest: activeDestinationCount == 1 -> 0 double shader (only the active opaque DestinationScreen
            //   draws Backdrop, so previous pages NEVER ghost/linger through incoming pages!).
            // - On frame 0 of predictive back gesture (PredictiveBackNavHost mounts previousEntry at progress=0f),
            //   in-app navigation, Wear swipe-to-dismiss drag, or overlay: activeDestinationCount > 1 / swipeDragging
            //   flips immediately so the container behind SwipeDismissableNavHost renders the live AGSL/Blur Backdrop
            //   with zero unrendered edges on both system back gestures and in-app back buttons!
            val overlayOpen = playerOverlay != PlayerOverlay.NONE
            var lastSettledRoute by remember { mutableStateOf(currentRoute) }
            val routeChanging = currentRoute != lastSettledRoute
            LaunchedEffect(currentRoute) {
                if (currentRoute != lastSettledRoute) {
                    delay(450L)
                    lastSettledRoute = currentRoute
                }
            }
            val swipeDragging by remember(swipeDismissState) {
                derivedStateOf {
                    val off = swipeDismissState.offset
                    !off.isNaN() && off > 0.5f
                }
            }
            val showUnderlayBackdrop = activeDestinationCount > 1 ||
                routeChanging ||
                overlayOpen ||
                swipeDragging ||
                swipeDismissState.isAnimationRunning ||
                swipeDismissState.currentValue != SwipeToDismissValue.Default ||
                swipeDismissState.targetValue != SwipeToDismissValue.Default
            Box(
                Modifier.fillMaxSize().drawBehind {
                    val base = if (reduced) Background else lerp(Background, rootTone.value, 0.16f)
                    drawRect(base)
                },
            ) {
                if (showUnderlayBackdrop) {
                    Backdrop(backdropImage, activeBackdropSurface, sharedAuroraPhase)
                }
                val hostScale = animateFloatAsState(
                    targetValue = if (overlayOpen && !reduced) 0.90f else 1f,
                    animationSpec = if (reduced) snap() else spring(dampingRatio = 0.86f, stiffness = 320f),
                    label = "host-recede-scale",
                )
                val hostAlpha = animateFloatAsState(
                    targetValue = if (overlayOpen) 0.35f else 1f,
                    animationSpec = if (reduced) snap() else tween(200, easing = FastOutSlowInEasing),
                    label = "host-recede-alpha",
                )
                AppScaffold(
                    timeText = { if (showTimeText) TimeText(backgroundColor = Color.Transparent) },
                    containerColor = Color.Transparent,
                ) {
                    Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier.fillMaxSize().graphicsLayer {
                            scaleX = hostScale.value
                            scaleY = hostScale.value
                            alpha = hostAlpha.value
                        },
                    ) {
                    SwipeDismissableNavHost(
                        navController = navController,
                        startDestination = "home",
                        state = navHostState,
                        userSwipeEnabled = currentRoute != "home",
                    ) {
                        composable("home") {
                            DestinationScreen(if (homePage == 2) BackdropSurface.LYRICS else if (homePage == 1) BackdropSurface.PLAYER else BackdropSurface.LIST) {
                            LaunchedEffect(Unit) { cloudActive = false }
                            HomePager(
                                localTitle, localArtist, artwork, local.playing, localPosition, local.durationMs,
                                songs, loading, error ?: local.error, local.mediaId, permissionGranted,
                                effectiveLyric, lyric.second, lyricSize, lyricBlur, radius, strength, lyricCentered, lyricSimplify,
                                remember(title, artist, lyricOffset, songLyricOffsetNonce) {
                                    songLyricOffsetPrefs.getInt("${title}_${artist}", lyricOffset).coerceIn(-10_000, 10_000)
                                },
                                playerConnection::toggle, playerConnection::previous, playerConnection::next, playerConnection::seekTo,
                                local.shuffle, playerConnection::setShuffle, false, remote,
                                requestPermission, { scope.launch { reload() } }, { song ->
                                    playerConnection.play(song, songs)
                                },
                                {
                                    homePage = 1
                                    cloudActive = true
                                    navController.navigate("cloud_home")
                                },
                                { navController.navigate("settings") },
                                homePage, { homePage = it },
                                { playerOverlay = PlayerOverlay.VOLUME },
                                { progressFromOptions = false; playerOverlay = PlayerOverlay.PROGRESS },
                                musicVolume, currentRoute == "home" && playerOverlay == PlayerOverlay.NONE,
                                local.connected && local.mediaId != null && local.durationMs > 0,
                                { playerOverlay = PlayerOverlay.PLAYBACK_OPTIONS },
                                openQualityPicker = if (!isRemote && (currentNetEaseTrack != null || currentExternalTrack != null)) ({ playerOverlay = PlayerOverlay.QUALITY_PICKER }) else null,
                                onToggleSource = { libraryNetEaseMode = !libraryNetEaseMode },
                                onRetryLyrics = { lyricRetryNonce++ },
                                onAdjustSongLyricOffset = { nextOffset ->
                                    val clamped = nextOffset.coerceIn(-10_000, 10_000)
                                    songLyricOffsetPrefs.edit().putInt("${title}_${artist}", clamped).apply()
                                    songLyricOffsetNonce++
                                },
                                onToggleTranslation = {
                                    val next = customization.copy(showTranslation = !customization.showTranslation)
                                    customization = next
                                    next.save(preferences)
                                    Toast.makeText(context, if (next.showTranslation) "已开启翻译" else "已关闭翻译", Toast.LENGTH_SHORT).show()
                                },
                                onToggleRomanization = {
                                    val next = customization.copy(showRomanization = !customization.showRomanization)
                                    customization = next
                                    next.save(preferences)
                                    Toast.makeText(context, if (next.showRomanization) "已开启音译" else "已关闭音译", Toast.LENGTH_SHORT).show()
                                },
                                onResumeLastPlayback = { resume ->
                                    cloudActive = false
                                    if (resume.isNetEase && resume.netEaseSongId > 0L) {
                                        val track = NetEaseTrack(
                                            id = resume.netEaseSongId,
                                            title = resume.title,
                                            artist = resume.artist,
                                            album = "",
                                            durationMs = 0L,
                                            coverUrl = resume.coverUrl,
                                        )
                                        playerConnection.playNetEase(track, listOf(track))
                                        scope.launch {
                                            delay(900)
                                            if (resume.positionMs > 1_000L) playerConnection.seekTo(resume.positionMs)
                                        }
                                        homePage = 1
                                    } else {
                                        val matched = songs.firstOrNull { it.id.toString() == resume.mediaId || it.title == resume.title }
                                        if (matched != null) {
                                            playerConnection.play(matched, songs)
                                            scope.launch {
                                                delay(500)
                                                if (resume.positionMs > 1_000L) playerConnection.seekTo(resume.positionMs)
                                            }
                                            homePage = 1
                                        } else {
                                            Toast.makeText(context, "未找到上次曲目，可能已被移动", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                localSourceBadge = localBadge,
                                netEaseLoggedIn = netEaseAccount != null,
                                playbackError = local.error,
                                onDismissError = playerConnection::clearError,
                                artworkKey = "${local.mediaId.orEmpty()}|${localTrackUri.orEmpty()}|${effectiveArtworkUri.orEmpty()}|$coverRefreshNonce",
                                openExternalSearch = { navController.navigate("external/search") },
                                openStats = { navController.navigate("stats") },
                                openFavorites = { navController.navigate("favorites") },
                                onDeleteSongs = { targets ->
                                    scope.launch {
                                        val res = repository.deleteSongs(targets)
                                        if (res.pendingMediaStoreUris.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                            runCatching {
                                                val pi = MediaStore.createDeleteRequest(context.contentResolver, res.pendingMediaStoreUris)
                                                deleteRequestLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                                            }.onFailure {
                                                Toast.makeText(context, "部分外部文件无法直接删除", Toast.LENGTH_SHORT).show()
                                            }
                                        } else {
                                            val totalDone = res.deletedCount + res.suppressedCount
                                            val msg = if (totalDone > 0) "已清理 $totalDone 首歌曲" else "没有可清理的歌曲"
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                        reload()
                                    }
                                },
                                libraryNetEaseMode = libraryNetEaseMode,
                                netEasePanelContent = { panelVisible ->
                                    val watchNetEaseCount = remember(songs) { songs.count { it.origin == SongOrigin.WATCH_NETEASE } }
                                    NetEaseDirectRootPage(
                                        repository = netEaseDirect,
                                        downloadRepository = netEaseDownloads,
                                        watchNetEaseCount = watchNetEaseCount,
                                        onOpenQrLogin = { navController.navigate("netease/qr") },
                                        onOpenPhoneLogin = { navController.navigate("netease/phone") },
                                        onOpenDaily = { navController.navigate("netease/daily") },
                                        onOpenHeartbeat = { navController.navigate("netease/heartbeat") },
                                        onOpenToplists = { navController.navigate("netease/toplists") },
                                        onOpenProfile = { navController.navigate("netease/profile") },
                                        onOpenDownloads = { navController.navigate("netease/downloads") },
                                        onOpenPlaylist = { pl ->
                                            val encoded = Uri.encode(pl.name)
                                            navController.navigate("netease/playlist/${pl.id}/$encoded")
                                        },
                                        onOpenSearch = { q ->
                                            navController.navigate("netease/search/${Uri.encode(q)}")
                                        },
                                        onSwitchToLocal = { libraryNetEaseMode = false },
                                        onSwitchToRemoteSync = {
                                            CloudSessionBridge.selectSource(context, RemoteSource.NETEASE)
                                            cloudActive = true
                                            navController.navigate("cloud_home")
                                        },
                                        pageVisible = panelVisible,
                                    )
                                },
                            )
                                                    }
                        }

                        composable("cloud_home") {
                            DestinationScreen(if (homePage == 2) BackdropSurface.LYRICS else if (homePage == 1) BackdropSurface.PLAYER else BackdropSurface.LIST) {
                            LaunchedEffect(Unit) { cloudActive = true }
                            if (remote.connected && remote.accessGranted) {
                                HomePager(
                                    remote.title, remote.artist, remote.artwork, remote.playing, remotePosition, remote.durationMs,
                                    songs, loading, error, local.mediaId, permissionGranted,
                                    effectiveLyric, lyric.second, lyricSize, lyricBlur, radius, strength, lyricCentered, lyricSimplify,
                                remember(title, artist, lyricOffset, songLyricOffsetNonce) {
                                    songLyricOffsetPrefs.getInt("${title}_${artist}", lyricOffset).coerceIn(-10_000, 10_000)
                                },
                                    CloudSessionBridge::toggle, CloudSessionBridge::previous, CloudSessionBridge::next, CloudSessionBridge::seekTo,
                                    false, {}, true, remote, requestPermission, { scope.launch { reload() } }, { song ->
                                        playerConnection.play(song, songs)
                                        cloudActive = false
                                        navController.popBackStack("home", false)
                                    }, { homePage = 1 }, { navController.navigate("settings") },
                                    homePage, { homePage = it },
                                    { playerOverlay = PlayerOverlay.VOLUME },
                                    { progressFromOptions = false; playerOverlay = PlayerOverlay.PROGRESS },
                                    musicVolume, currentRoute == "cloud_home" && playerOverlay == PlayerOverlay.NONE,
                                    remote.canSeek && remote.durationMs > 0,
                                    { playerOverlay = PlayerOverlay.PLAYBACK_OPTIONS },
                                    onToggleSource = {
                                        cloudActive = false
                                        homePage = 0
                                        navController.popBackStack("home", false)
                                    },
                                    onRetryLyrics = { lyricRetryNonce++ },
                                onAdjustSongLyricOffset = { nextOffset ->
                                    val clamped = nextOffset.coerceIn(-10_000, 10_000)
                                    songLyricOffsetPrefs.edit().putInt("${title}_${artist}", clamped).apply()
                                    songLyricOffsetNonce++
                                },
                                onToggleTranslation = {
                                    val next = customization.copy(showTranslation = !customization.showTranslation)
                                    customization = next
                                    next.save(preferences)
                                },
                                    netEaseLoggedIn = netEaseAccount != null,
                                    artworkKey = "${remote.title}|${remote.artist}",
                                )
                            } else {
                                CloudConnectionPage(remote)
                            }
                                                    }
                        }

                        composable("netease") {
                            DestinationScreen(BackdropSurface.LIST) {
                            val watchNetEaseCount = remember(songs) { songs.count { it.origin == SongOrigin.WATCH_NETEASE } }
                            NetEaseDirectRootPage(
                                repository = netEaseDirect,
                                downloadRepository = netEaseDownloads,
                                watchNetEaseCount = watchNetEaseCount,
                                onOpenQrLogin = { navController.navigate("netease/qr") },
                                onOpenPhoneLogin = { navController.navigate("netease/phone") },
                                onOpenDaily = { navController.navigate("netease/daily") },
                                onOpenHeartbeat = { navController.navigate("netease/heartbeat") },
                                onOpenToplists = { navController.navigate("netease/toplists") },
                                onOpenProfile = { navController.navigate("netease/profile") },
                                onOpenDownloads = { navController.navigate("netease/downloads") },
                                onOpenPlaylist = { pl ->
                                    val encoded = Uri.encode(pl.name)
                                    navController.navigate("netease/playlist/${pl.id}/$encoded")
                                },
                                onOpenSearch = { q ->
                                    navController.navigate("netease/search/${Uri.encode(q)}")
                                },
                                onSwitchToLocal = {
                                    cloudActive = false
                                    homePage = 0
                                    navController.popBackStack("home", false)
                                },
                                onSwitchToRemoteSync = {
                                    CloudSessionBridge.selectSource(context, RemoteSource.NETEASE)
                                    cloudActive = true
                                    navController.navigate("cloud_home")
                                },
                            )
                            }
                        }

                        composable("netease/toplists") {
                            DestinationScreen(BackdropSurface.LIST) {
                            NetEaseToplistPage(
                                repository = netEaseDirect,
                                onOpenChart = { chart ->
                                    val encoded = Uri.encode(chart.name)
                                    navController.navigate("netease/playlist/${chart.id}/$encoded")
                                },
                            )
                            }
                        }

                        composable("netease/profile") {
                            DestinationScreen(BackdropSurface.LIST) {
                            NetEaseProfilePage(
                                repository = netEaseDirect,
                            )
                            }
                        }

                        composable("netease/qr") {
                            DestinationScreen(BackdropSurface.LIST) {
                                NetEaseQrLoginPage(
                                    repository = netEaseDirect,
                                    onLoggedIn = { navController.popBackStack() },
                                    onSwitchToPhoneLogin = {
                                        navController.navigate("netease/phone") {
                                            popUpTo("netease/qr") { inclusive = true }
                                        }
                                    },
                                )
                            }
                        }

                        composable("netease/phone") {
                            DestinationScreen(BackdropSurface.LIST) {
                                NetEasePhoneLoginPage(
                                    repository = netEaseDirect,
                                    onLoggedIn = { navController.popBackStack() },
                                    onSwitchToQrLogin = {
                                        navController.navigate("netease/qr") {
                                            popUpTo("netease/phone") { inclusive = true }
                                        }
                                    },
                                )
                            }
                        }

                        composable("netease/heartbeat") {
                            DestinationScreen(BackdropSurface.LIST) {
                                NetEaseHeartbeatPage(
                                    repository = netEaseDirect,
                                    downloadRepository = netEaseDownloads,
                                    lyricsRepository = lyricsRepository,
                                    activeNetEaseSongId = local.netEaseSongId,
                                    initialSeedSongId = currentNetEaseTrack?.id,
                                    onPlayTrack = { track, trackQueue ->
                                        cloudActive = false
                                        playerConnection.playNetEase(track, trackQueue, heartbeatMode = true)
                                        homePage = 1
                                        navController.popBackStack("home", false)
                                    },
                                    onDownloadsChanged = { scope.launch { reload() } },
                                )
                            }
                        }

                        composable("netease/daily") {
                            DestinationScreen(BackdropSurface.LIST) {
                            NetEaseTrackListPage(
                                title = "每日推荐",
                                loader = { netEaseDirect.fetchDailyRecommend() },
                                emptyMessage = "暂无每日推荐",
                                repository = netEaseDirect,
                                downloadRepository = netEaseDownloads,
                                lyricsRepository = lyricsRepository,
                                activeNetEaseSongId = local.netEaseSongId,
                                onPlayTrack = { track, trackQueue ->
                                    cloudActive = false
                                    playerConnection.playNetEase(track, trackQueue)
                                    homePage = 1
                                    navController.popBackStack("home", false)
                                },
                                onPlayNext = { track ->
                                    playerConnection.playNextNetEase(track)
                                    Toast.makeText(context, "已添加到下一首播放：${track.title}", Toast.LENGTH_SHORT).show()
                                },
                                onDownloadsChanged = { scope.launch { reload() } },
                            )
                                                    }
                        }

                        composable("netease/downloads") {
                            DestinationScreen(BackdropSurface.LIST) {
                            val watchSongs = remember(songs) { songs.filter { it.origin == SongOrigin.WATCH_NETEASE } }
                            NetEaseDownloadsPage(
                                downloadRepository = netEaseDownloads,
                                directRepository = netEaseDirect,
                                watchNetEaseSongs = watchSongs,
                                activeNetEaseSongId = local.netEaseSongId,
                                activeLocalMediaId = local.mediaId,
                                onPlayTrack = { track, trackQueue ->
                                    cloudActive = false
                                    playerConnection.playNetEase(track, trackQueue)
                                    homePage = 1
                                    navController.popBackStack("home", false)
                                },
                                onPlayWatchSong = { song, queue ->
                                    cloudActive = false
                                    playerConnection.play(song, queue)
                                    homePage = 1
                                    navController.popBackStack("home", false)
                                },
                                onRescanWatch = { scope.launch { reload() } },
                                onDownloadsChanged = { scope.launch { reload() } },
                            )
                            }
                        }

                        composable(
                            route = "netease/playlist/{id}/{name}",
                            arguments = listOf(
                                navArgument("id") { type = NavType.LongType },
                                navArgument("name") { type = NavType.StringType },
                            ),
                        ) { entry ->
                            DestinationScreen(BackdropSurface.LIST) {
                            val playlistId = entry.arguments?.getLong("id") ?: 0L
                            val playlistName = Uri.decode(entry.arguments?.getString("name").orEmpty()).ifBlank { "歌单" }
                            NetEaseTrackListPage(
                                title = playlistName,
                                loader = { netEaseDirect.fetchPlaylistTracks(playlistId) },
                                progressiveLoader = { onProgress ->
                                    netEaseDirect.fetchPlaylistTracks(playlistId, onProgress = onProgress)
                                },
                                emptyMessage = "歌单暂无歌曲",
                                repository = netEaseDirect,
                                downloadRepository = netEaseDownloads,
                                lyricsRepository = lyricsRepository,
                                activeNetEaseSongId = local.netEaseSongId,
                                onPlayTrack = { track, trackQueue ->
                                    cloudActive = false
                                    playerConnection.playNetEase(track, trackQueue)
                                    homePage = 1
                                    navController.popBackStack("home", false)
                                },
                                onPlayNext = { track ->
                                    playerConnection.playNextNetEase(track)
                                    Toast.makeText(context, "已添加到下一首播放：${track.title}", Toast.LENGTH_SHORT).show()
                                },
                                onDownloadsChanged = { scope.launch { reload() } },
                                playlistId = playlistId,
                                onOpenSimilar = { t ->
                                    navController.navigate("netease/similar/${t.id}/${Uri.encode(t.title)}")
                                },
                            )
                                                    }
                        }

                        composable(
                            route = "netease/search/{query}",
                            arguments = listOf(navArgument("query") { type = NavType.StringType }),
                        ) { entry ->
                            DestinationScreen(BackdropSurface.LIST) {
                            val queryStr = Uri.decode(entry.arguments?.getString("query").orEmpty())
                            NetEaseSearchResultsPage(
                                query = queryStr,
                                repository = netEaseDirect,
                                downloadRepository = netEaseDownloads,
                                lyricsRepository = lyricsRepository,
                                activeNetEaseSongId = local.netEaseSongId,
                                onPlayTrack = { track, trackQueue ->
                                    cloudActive = false
                                    playerConnection.playNetEase(track, trackQueue)
                                    homePage = 1
                                    navController.popBackStack("home", false)
                                },
                                onOpenPlaylist = { pl ->
                                    navController.navigate("netease/playlist/${pl.id}/${Uri.encode(pl.name)}")
                                },
                                onPlayNext = { track ->
                                    playerConnection.playNextNetEase(track)
                                    Toast.makeText(context, "已添加到下一首播放：${track.title}", Toast.LENGTH_SHORT).show()
                                },
                                onDownloadsChanged = { scope.launch { reload() } },
                                onOpenSimilar = { t ->
                                    navController.navigate("netease/similar/${t.id}/${Uri.encode(t.title)}")
                                },
                            )
                                                    }
                        }

                        composable(
                            route = "netease/similar/{id}/{name}",
                            arguments = listOf(
                                navArgument("id") { type = NavType.LongType },
                                navArgument("name") { type = NavType.StringType },
                            ),
                        ) { entry ->
                            DestinationScreen(BackdropSurface.LIST) {
                                val songId = entry.arguments?.getLong("id") ?: 0L
                                val songName = Uri.decode(entry.arguments?.getString("name").orEmpty()).ifBlank { "当前曲目" }
                                NetEaseTrackListPage(
                                    title = "相似推荐 · $songName",
                                    loader = { netEaseDirect.fetchSimilarTracks(songId) },
                                    emptyMessage = "暂无相似歌曲推荐",
                                    repository = netEaseDirect,
                                    downloadRepository = netEaseDownloads,
                                    lyricsRepository = lyricsRepository,
                                    activeNetEaseSongId = local.netEaseSongId,
                                    onPlayTrack = { track, trackQueue ->
                                        cloudActive = false
                                        playerConnection.playNetEase(track, trackQueue)
                                        homePage = 1
                                        navController.popBackStack("home", false)
                                    },
                                    onPlayNext = { track ->
                                        playerConnection.playNextNetEase(track)
                                        Toast.makeText(context, "已添加到下一首播放：${track.title}", Toast.LENGTH_SHORT).show()
                                    },
                                    onDownloadsChanged = { scope.launch { reload() } },
                                )
                            }
                        }

                        composable("external/search") {
                            DestinationScreen(BackdropSurface.LIST) {
                                ExternalMusicSearchPage(
                                    repository = externalMusic,
                                    downloadRepository = netEaseDownloads,
                                    lyricsRepository = lyricsRepository,
                                    activeMediaId = local.mediaId,
                                    onPlayTrack = { track, queue ->
                                        cloudActive = false
                                        recentExternalTracks = recentExternalTracks + queue.associateBy { it.mediaId } + (track.mediaId to track)
                                        playerConnection.playExternal(track, queue)
                                        homePage = 1
                                        navController.popBackStack("home", false)
                                    },
                                    onDownloaded = { scope.launch { reload() } },
                                )
                            }
                        }

                        composable("stats") {
                            DestinationScreen(BackdropSurface.LIST) {
                                ListeningStatsPage(repository = listeningStats, favoritesRepository = unifiedFavorites, localSongs = songs)
                            }
                        }

                        composable("favorites") {
                            DestinationScreen(BackdropSurface.LIST) {
                                val activeFavKey = when {
                                    currentExternalTrack != null -> currentExternalTrack?.let {
                                        UnifiedFavoriteTrack.keyForExternal(it.source, it.id)
                                    }
                                    currentNetEaseTrack != null -> currentNetEaseTrack?.let {
                                        UnifiedFavoriteTrack.keyForNetEase(it.id)
                                    }
                                    activeSong != null -> UnifiedFavoriteTrack.keyForLocal(activeSong.contentUri)
                                    else -> null
                                }
                                UnifiedFavoritesPage(
                                    repository = unifiedFavorites,
                                    activeFavoriteKey = activeFavKey,
                                    onPlayFavorite = { fav, allFavs ->
                                        cloudActive = false
                                        when (fav.platform) {
                                            FavoritePlatform.LOCAL -> {
                                                val matched = songs.firstOrNull {
                                                    it.contentUri == fav.localContentUri ||
                                                        it.id.toString() == fav.localMediaId
                                                }
                                                if (matched != null) {
                                                    playerConnection.play(matched, songs)
                                                    homePage = 1
                                                    navController.popBackStack("home", false)
                                                } else {
                                                    Toast.makeText(context, "本地文件未找到，可能已被移动或删除", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                            FavoritePlatform.NETEASE -> {
                                                val track = fav.toNetEaseTrack()
                                                if (track != null) {
                                                    val neQueue = allFavs.mapNotNull { it.toNetEaseTrack() }.ifEmpty { listOf(track) }
                                                    playerConnection.playNetEase(track, neQueue)
                                                    homePage = 1
                                                    navController.popBackStack("home", false)
                                                }
                                            }
                                            else -> {
                                                val ext = fav.toExternalTrack()
                                                if (ext != null) {
                                                    val extQueue = allFavs.mapNotNull { it.toExternalTrack() }.ifEmpty { listOf(ext) }
                                                    recentExternalTracks = recentExternalTracks + extQueue.associateBy { it.mediaId } + (ext.mediaId to ext)
                                                    playerConnection.playExternal(ext, extQueue)
                                                    homePage = 1
                                                    navController.popBackStack("home", false)
                                                }
                                            }
                                        }
                                    },
                                )
                            }
                        }

                        composable("settings") {
                            DestinationScreen(BackdropSurface.LIST) {
                            SettingsRootPage(
                                lyricsRepository = lyricsRepository,
                                customization = customization,
                                openSection = { sec -> navController.navigate("settings/${sec.name}") },
                                openSongInfo = { navController.navigate("song_info") },
                                openStats = { navController.navigate("stats") },
                                openFavorites = { navController.navigate("favorites") },
                                openFeedbackQr = { navController.navigate("settings/feedback") },
                                openCredits = { navController.navigate("settings/credits") },
                                openDisclaimer = { navController.navigate("settings/disclaimer") },
                                openAbout = { navController.navigate("about") },
                                resetDefaults = {
                                    lyricSize = 16; preferences.edit().putInt("lyric_size", 16).apply()
                                    lyricBlur = true; preferences.edit().putBoolean("lyric_blur_v3", true).apply()
                                    radius = 3; preferences.edit().putInt("lyric_blur_radius", 3).apply()
                                    strength = 100; preferences.edit().putInt("lyric_blur_strength", 100).apply()
                                    backdropMode = defaultBackdropMode; preferences.edit().putString("backdrop_mode", defaultBackdropMode.name).apply()
                                    backdropBlur = 18; preferences.edit().putInt("backdrop_blur", 18).apply()
                                    lyricCentered = true; preferences.edit().putBoolean("lyric_centered_v2", true).apply()
                                    lyricSimplify = true; preferences.edit().putBoolean("lyric_simplify", true).apply()
                                    lyricOffset = 120; preferences.edit().putInt("lyric_offset_v2", 120).apply()
                                    val next = UiCustomization(
                                        powerSavingMode = customization.powerSavingMode,
                                        watchInputMode = customization.watchInputMode,
                                        rotaryAction = customization.rotaryAction,
                                    )
                                    customization = next
                                    next.save(preferences)
                                },
                            )
                                                    }
                        }

                        composable(
                            route = "settings/{section}",
                            arguments = listOf(navArgument("section") { type = NavType.StringType }),
                        ) { entry ->
                            DestinationScreen(BackdropSurface.LIST) {
                            val sec = runCatching {
                                SettingsSection.valueOf(entry.arguments?.getString("section").orEmpty())
                            }.getOrDefault(SettingsSection.APPEARANCE)
                            SettingsSectionPage(
                                section = sec,
                                reduced = reduced,
                                systemPowerSaving = systemPowerSaving,
                                lyricSize = lyricSize,
                                setLyricSize = {
                                    lyricSize = it.coerceIn(12, 24)
                                    preferences.edit().putInt("lyric_size", lyricSize).apply()
                                },
                                lyricBlur = lyricBlur,
                                setLyricBlur = { lyricBlur = it; preferences.edit().putBoolean("lyric_blur_v3", it).apply() },
                                radius = radius,
                                setRadius = { v -> radius = v.coerceIn(2, 20); preferences.edit().putInt("lyric_blur_radius", radius).apply() },
                                strength = strength,
                                setStrength = { v -> strength = v.coerceIn(10, 100); preferences.edit().putInt("lyric_blur_strength", strength).apply() },
                                onForceRefreshCovers = if (isPhone) forceRefreshPhoneCovers else null,
                                localSongs = songs,
                                lyricsRepository = lyricsRepository,
                                backdropMode = backdropMode,
                                setBackdropMode = { backdropMode = it; preferences.edit().putString("backdrop_mode", it.name).apply() },
                                backdropBlur = backdropBlur,
                                setBackdropBlur = { backdropBlur = it; preferences.edit().putInt("backdrop_blur", it).apply() },
                                lyricCentered = lyricCentered,
                                setLyricCentered = { lyricCentered = it; preferences.edit().putBoolean("lyric_centered_v2", it).apply() },
                                lyricSimplify = lyricSimplify,
                                setLyricSimplify = { lyricSimplify = it; preferences.edit().putBoolean("lyric_simplify", it).apply() },
                                lyricOffset = lyricOffset,
                                setLyricOffset = {
                                    lyricOffset = it.coerceIn(-1_000, 1_000)
                                    preferences.edit().putInt("lyric_offset_v2", lyricOffset).apply()
                                },
                                customization = customization,
                                customize = {
                                    customization = it
                                    it.save(preferences)
                                },
                            )
                                                    }
                        }

                        composable("song_info") {
                            DestinationScreen(BackdropSurface.LIST) {
                            SongInformationPage(
                                songs = songs,
                                repository = songInfo,
                                scanner = scanner,
                                automatic = automaticInfo,
                                setAutomatic = { automaticInfo = it; preferences.edit().putBoolean("automatic_song_info", it).apply() },
                                skipExisting = skipExistingInfo,
                                setSkipExisting = { skipExistingInfo = it; preferences.edit().putBoolean("skip_song_info", it).apply() },
                                permissionGranted = permissionGranted,
                                requestPermission = requestPermission,
                                onOpenSongDetail = { key -> navController.navigate("song_info/${Uri.encode(key)}") },
                            )
                                                    }
                        }

                        composable(
                            route = "song_info/{key}",
                            arguments = listOf(navArgument("key") { type = NavType.StringType }),
                        ) { entry ->
                            DestinationScreen(BackdropSurface.LIST) {
                            val key = Uri.decode(entry.arguments?.getString("key").orEmpty())
                            SingleSongInfoPage(songs, key, songInfo, scanner)
                                                    }
                        }

                        composable("about") {
                            DestinationScreen(BackdropSurface.LIST) {
                            AboutPage(
                                openDeveloperCode = { navController.navigate("about/dev_qr") },
                                openLicenses = { navController.navigate("about/licenses") },
                            )
                                                    }
                        }

                        composable("about/dev_qr") { DestinationScreen { DeveloperCodePage() } }
                        composable("settings/feedback") { DestinationScreen { FeedbackQrPage() } }
                        composable("about/licenses") {
                            DestinationScreen(BackdropSurface.LIST) {
                                OpenSourceLicensesPage()
                            }
                        }
                        composable("settings/credits") {
                            DestinationScreen(BackdropSurface.LIST) {
                                SpecialThanksPage()
                            }
                        }
                        composable("settings/disclaimer") {
                            DestinationScreen(BackdropSurface.LIST) {
                                DisclaimerSettingsPage(
                                    showOnStartup = !hideStartupDisclaimer,
                                    onToggleShowOnStartup = { show ->
                                        hideStartupDisclaimer = !show
                                        preferences.edit().putBoolean("hide_startup_disclaimer", !show).apply()
                                    },
                                )
                            }
                        }

                    }
                    }
                    // Contextual Pop-Up modal overlay for Player controls (Volume / Progress / Playback Options)
                    val dismissOverlay: () -> Unit = {
                        playerOverlay = when {
                            playerOverlay == PlayerOverlay.PROGRESS && progressFromOptions -> {
                                progressFromOptions = false
                                PlayerOverlay.PLAYBACK_OPTIONS
                            }
                            playerOverlay in setOf(
                                PlayerOverlay.LYRIC_SOURCE,
                                PlayerOverlay.LYRIC_TUNING,
                                PlayerOverlay.SLEEP_TIMER,
                                PlayerOverlay.QUEUE,
                                PlayerOverlay.AUDIO_EFFECTS,
                                PlayerOverlay.COMMENTS,
                                PlayerOverlay.LYRIC_POSTER,
                                PlayerOverlay.EARBUD_CONTROLLER,
                                PlayerOverlay.QUALITY_PICKER,
                            ) -> PlayerOverlay.PLAYBACK_OPTIONS
                            else -> PlayerOverlay.NONE
                        }
                    }
                    BackHandler(enabled = overlayOpen, onBack = dismissOverlay)
                    AnimatedVisibility(
                        visible = overlayOpen,
                        enter = fadeIn(tween(if (reduced) 0 else 180, easing = FastOutSlowInEasing)) +
                            scaleIn(if (reduced) snap() else spring(dampingRatio = 0.82f, stiffness = 380f), initialScale = 0.90f),
                        exit = fadeOut(tween(if (reduced) 0 else 140, easing = FastOutSlowInEasing)) +
                            scaleOut(if (reduced) snap() else tween(140, easing = FastOutSlowInEasing), targetScale = 0.92f),
                    ) {
                        val isSubOverlay = (playerOverlay == PlayerOverlay.PROGRESS && progressFromOptions) ||
                            playerOverlay in setOf(
                                PlayerOverlay.LYRIC_SOURCE,
                                PlayerOverlay.LYRIC_TUNING,
                                PlayerOverlay.SLEEP_TIMER,
                                PlayerOverlay.QUEUE,
                                PlayerOverlay.AUDIO_EFFECTS,
                                PlayerOverlay.COMMENTS,
                                PlayerOverlay.LYRIC_POSTER,
                                PlayerOverlay.EARBUD_CONTROLLER,
                                PlayerOverlay.QUALITY_PICKER,
                            )
                        val overlaySwipe = rememberSwipeToDismissBoxState()
                        LaunchedEffect(overlaySwipe.currentValue) {
                            if (overlaySwipe.currentValue == SwipeToDismissValue.Dismissed) {
                                dismissOverlay()
                                overlaySwipe.snapTo(SwipeToDismissValue.Default)
                            }
                        }
                        val overlayBase = if (reduced) Background else lerp(Background, rootTone.value, 0.14f)
                        SwipeToDismissBox(
                            state = overlaySwipe,
                            backgroundScrimColor = if (isSubOverlay) overlayBase else Color.Black.copy(alpha = 0.65f),
                            contentScrimColor = overlayBase,
                            backgroundKey = if (isSubOverlay) "overlay-sub-bg" else "overlay-bg",
                            contentKey = "overlay-content",
                        ) { isBg ->
                            if (isBg) {
                                Box(
                                    Modifier.fillMaxSize().background(
                                        if (isSubOverlay) overlayBase else Color.Black.copy(alpha = 0.65f),
                                    ),
                                )
                            } else {
                                Box(Modifier.fillMaxSize().background(overlayBase)) {
                                    CompositionLocalProvider(LocalPhoneBack provides (if (isPhone) dismissOverlay else null)) {
                                    val targetOverlay = playerOverlay
                                    when (targetOverlay) {
                                        PlayerOverlay.VOLUME -> VolumePage(musicVolume, true)
                                        PlayerOverlay.PROGRESS -> ProgressPage(
                                            track = "$title\u0000$artist",
                                            position = position.value,
                                            duration = duration,
                                            canSeek = if (isRemote) remote.canSeek && remote.connected else local.connected && local.mediaId != null,
                                                active = true,
                                            swipeState = overlaySwipe,
                                            seek = if (isRemote) CloudSessionBridge::seekTo else playerConnection::seekTo,
                                        )
                                        PlayerOverlay.PLAYBACK_OPTIONS -> {
                                            val activeDirect = if (!isRemote && local.isNetEaseDirect) currentNetEaseTrack else null
                                            val activeCloudId = activeDirect?.id ?: activeCloudSongId?.takeIf { it > 0L }
                                            val canLikeCloud = !isRemote && netEaseAccount != null && activeCloudId != null
                                            val isCurrentLiked = activeCloudId != null && activeCloudId in likedSongIds
                                            val hasPlayableTitle = title.isNotBlank() && title != "选择一首歌"
                                            val activeDownloadStatus = activeDirect?.let { downloadStatuses[it.id] ?: DownloadStatus.NotDownloaded }
                                            val currentHasWordSynced = remember(effectiveLyric) { LyricTimeline.hasWordSyncedContent(effectiveLyric) }
                                            val currentFavCandidate: UnifiedFavoriteTrack? = when {
                                                isRemote -> null
                                                currentExternalTrack != null -> currentExternalTrack?.let { UnifiedFavoriteTrack.fromExternal(it) }
                                                activeDirect != null -> UnifiedFavoriteTrack.fromNetEase(activeDirect)
                                                activeSong != null -> UnifiedFavoriteTrack.fromLocal(activeSong)
                                                else -> null
                                            }
                                            val isCurrentUnifiedFavorite = currentFavCandidate != null &&
                                                favoriteItems.any { it.key == currentFavCandidate.key }
                                            PlaybackOptionsPage(
                                                title = title,
                                                shuffle = local.shuffle,
                                                repeatMode = local.repeatMode,
                                                remote = isRemote,
                                                setShuffle = playerConnection::setShuffle,
                                                cycleRepeatMode = playerConnection::cycleUnifiedPlaybackMode,
                                                onOpenSimilarSongs = if (activeCloudId != null && activeCloudId > 0L) {
                                                    {
                                                        playerOverlay = PlayerOverlay.NONE
                                                        navController.navigate("netease/similar/$activeCloudId/${Uri.encode(title)}")
                                                    }
                                                } else null,
                                                progress = { progressFromOptions = true; playerOverlay = PlayerOverlay.PROGRESS },
                                                wordSyncedEnabled = customization.preferWordSyncedLyrics,
                                                hasWordSynced = currentHasWordSynced,
                                                lyricLoading = lyric.second,
                                                lyricSourceLabel = effectiveLyric?.source?.label,
                                                lyricOffsetMs = songLyricOffsetPrefs.getInt("${title}_${artist}", lyricOffset).coerceIn(-10_000, 10_000),
                                                onOpenLyricSource = { playerOverlay = PlayerOverlay.LYRIC_SOURCE },
                                                onOpenLyricTuning = { playerOverlay = PlayerOverlay.LYRIC_TUNING },
                                                onForceRefreshCover = if (isPhone) forceRefreshPhoneCovers else null,
                                                isUnifiedFavorite = isCurrentUnifiedFavorite,
                                                onToggleUnifiedFavorite = if (currentFavCandidate != null) {
                                                    {
                                                        val added = unifiedFavorites.toggle(currentFavCandidate)
                                                        Toast.makeText(
                                                            context,
                                                            if (added) "已加入跨平台聚合收藏" else "已从聚合收藏移除",
                                                            Toast.LENGTH_SHORT,
                                                        ).show()
                                                    }
                                                } else null,
                                                isLiked = isCurrentLiked,
                                                onToggleLike = if (canLikeCloud) {
                                                    {
                                                        val targetId = activeCloudId
                                                        val nextLike = targetId !in likedSongIds
                                                        scope.launch {
                                                            val ok = netEaseDirect.toggleLikeSong(targetId, nextLike)
                                                            Toast.makeText(
                                                                context,
                                                                when {
                                                                    ok && nextLike -> "已红心收藏到「我喜欢的音乐」"
                                                                    ok -> "已取消红心收藏"
                                                                    else -> "红心操作失败，请检查网络或登录状态"
                                                                },
                                                                Toast.LENGTH_SHORT,
                                                            ).show()
                                                        }
                                                    }
                                                } else null,
                                                qualityLabel = when (NetEasePlaybackHost.audioBadge.value) {
                                                    AudioQualityBadge.DOLBY_ATMOS -> "杜比全景声"
                                                    AudioQualityBadge.LOSSLESS -> "无损"
                                                    AudioQualityBadge.EXHIGH -> "极高"
                                                    AudioQualityBadge.STANDARD -> "标准"
                                                    else -> netEaseDirect.quality.value.label
                                                },
                                                onOpenQualityPicker = if (!isRemote && (activeDirect != null || currentExternalTrack != null)) {
                                                    { playerOverlay = PlayerOverlay.QUALITY_PICKER }
                                                } else null,
                                                sleepTimerLabel = sleepTimerState.summaryLabel(),
                                                sleepTimerActive = sleepTimerState.active,
                                                onOpenSleepTimer = if (!isRemote) ({ playerOverlay = PlayerOverlay.SLEEP_TIMER }) else null,
                                                onOpenQueue = if (!isRemote) ({ playerOverlay = PlayerOverlay.QUEUE }) else null,
                                                audioEffectsSummary = "${eqPreset.label} · ${formatSpeedLabel(playbackSpeed)}",
                                                audioEffectsActive = eqPreset != com.cloudwrist.music.playback.EqPreset.OFF || kotlin.math.abs(playbackSpeed - 1.0f) >= 0.02f,
                                                onOpenAudioEffects = if (!isRemote) ({ playerOverlay = PlayerOverlay.AUDIO_EFFECTS }) else null,
                                                onOpenComments = if (hasPlayableTitle) ({ playerOverlay = PlayerOverlay.COMMENTS }) else null,
                                                onOpenLyricPoster = if (isPhone && hasPlayableTitle) ({ playerOverlay = PlayerOverlay.LYRIC_POSTER }) else null,
                                                onOpenEarbudController = { playerOverlay = PlayerOverlay.EARBUD_CONTROLLER },
                                                onEnterAodMode = if (!isPhone && customization.watchAodEnabled) ({
                                                    playerOverlay = PlayerOverlay.NONE
                                                    aodMinimalMode = true
                                                }) else null,
                                                handoffPeers = handoffPeers,
                                                onPushOfflineToPeer = if (isPhone && local.isNetEaseDirect && NetEasePlaybackHost.queueSnapshot.value.first.isNotEmpty()) ({ peer ->
                                                    val batch = NetEasePlaybackHost.queueSnapshot.value.first.take(30).map { tr ->
                                                        HandoffPayload(
                                                            netEaseId = tr.id,
                                                            title = tr.title,
                                                            artist = tr.artist,
                                                            album = tr.album,
                                                            durationMs = tr.durationMs,
                                                            coverUrl = tr.coverUrl,
                                                        )
                                                    }
                                                    val hp = HandoffPayload(
                                                        title = "批量离线推送 (${batch.size} 首)",
                                                        artist = "云腕音乐",
                                                        batchOfflineTracks = batch,
                                                    )
                                                    scope.launch {
                                                        val ok = PlaybackHandoffManager.sendHandoff(peer, hp)
                                                        Toast.makeText(
                                                            context,
                                                            if (ok) "已推送 ${batch.size} 首歌曲到 ${peer.deviceName} 后台缓存" else "推送失败，请确认手机与手表在同一 Wi-Fi",
                                                            Toast.LENGTH_SHORT,
                                                        ).show()
                                                    }
                                                }) else null,
                                                onHandoffToPeer = if (hasPlayableTitle) ({ peer ->
                                                    val activeId = (if (!isRemote && local.isNetEaseDirect) currentNetEaseTrack?.id else null)
                                                        ?: activeCloudSongId?.takeIf { it > 0L } ?: 0L
                                                    val hp = HandoffPayload(
                                                        netEaseId = activeId,
                                                        title = title,
                                                        artist = artist,
                                                        album = album,
                                                        durationMs = duration,
                                                        coverUrl = currentNetEaseTrack?.coverUrl.orEmpty(),
                                                        positionMs = position.value,
                                                    )
                                                    scope.launch {
                                                        val ok = PlaybackHandoffManager.sendHandoff(peer, hp)
                                                        Toast.makeText(
                                                            context,
                                                            if (ok) "已接力到 ${peer.deviceName}" else "接力失败，请确认同一 Wi-Fi",
                                                            Toast.LENGTH_SHORT,
                                                        ).show()
                                                        if (ok && !isRemote && local.playing) playerConnection.toggle()
                                                    }
                                                }) else null,
                                                onToggleWordSynced = {
                                                    val currentlyActive = customization.preferWordSyncedLyrics && currentHasWordSynced
                                                    if (currentlyActive) {
                                                        val next = customization.copy(preferWordSyncedLyrics = false)
                                                        customization = next
                                                        next.save(preferences)
                                                    } else {
                                                        val next = customization.copy(preferWordSyncedLyrics = true, wordHighlight = true)
                                                        customization = next
                                                        next.save(preferences)
                                                        if (!currentHasWordSynced) {
                                                            manualLyricOverride = null
                                                            wordUpgradeNonce++
                                                            lyricRetryNonce++
                                                        }
                                                    }
                                                },
                                                downloadStatus = activeDownloadStatus
                                                    ?: recentExternalTracks[local.mediaId]?.let { ext ->
                                                        downloadStatuses[NetEaseDownloadRepository.externalTrackId(ext.mediaId)]
                                                    },
                                                onDownloadCurrent = if (activeDirect != null || recentExternalTracks[local.mediaId] != null) {
                                                    {
                                                        val targetDirect = activeDirect
                                                        val targetExt = recentExternalTracks[local.mediaId]
                                                        val dlQuality = customization.downloadQuality
                                                        scope.launch {
                                                            val res = when {
                                                                targetDirect != null -> netEaseDownloads.downloadTrack(
                                                                    targetDirect,
                                                                    netEaseDirect,
                                                                    lyricsRepository,
                                                                    dlQuality,
                                                                )
                                                                targetExt != null -> netEaseDownloads.downloadExternalTrack(
                                                                    targetExt,
                                                                    externalMusic,
                                                                    lyricsRepository,
                                                                    dlQuality,
                                                                )
                                                                else -> Result.failure(IllegalStateException("当前曲目不支持下载"))
                                                            }
                                                            if (res.isSuccess) reload()
                                                        }
                                                    }
                                                } else null,
                                            )
                                        }
                                        PlayerOverlay.DOWNLOAD_QUALITY -> {
                                            val activeDirect = if (!isRemote && local.isNetEaseDirect) currentNetEaseTrack else null
                                            val currentExt = recentExternalTracks[local.mediaId]
                                            val currentQuality by netEaseDirect.quality.collectAsStateWithLifecycle()
                                            DownloadQualityPickerPage(
                                                trackTitle = activeDirect?.title ?: currentExt?.title ?: title,
                                                currentQuality = currentQuality,
                                                onPickQuality = { selectedQuality ->
                                                    playerOverlay = PlayerOverlay.NONE
                                                    scope.launch {
                                                        val res = when {
                                                            activeDirect != null -> netEaseDownloads.downloadTrack(
                                                                activeDirect,
                                                                netEaseDirect,
                                                                lyricsRepository,
                                                                selectedQuality,
                                                            )
                                                            currentExt != null -> netEaseDownloads.downloadExternalTrack(
                                                                currentExt,
                                                                externalMusic,
                                                                lyricsRepository,
                                                                selectedQuality,
                                                            )
                                                            else -> Result.failure(IllegalStateException("当前曲目不支持下载"))
                                                        }
                                                        if (res.isSuccess) reload()
                                                    }
                                                },
                                            )
                                        }
                                        PlayerOverlay.LYRIC_SOURCE -> {
                                            LyricSourcePickerPage(
                                                title = title,
                                                artist = artist,
                                                album = album,
                                                durationMs = duration,
                                                cloudSongId = activeCloudSongId,
                                                official = if (isRemote) remote.lyrics else null,
                                                localFilePath = localLyricFilePath,
                                                localContentUri = localLyricUri,
                                                currentLyric = effectiveLyric,
                                                preferWordSynced = customization.preferWordSyncedLyrics,
                                                repository = lyricsRepository,
                                                onSelectAuto = {
                                                    manualLyricOverride = null
                                                    wordUpgradeNonce = 0
                                                    scope.launch {
                                                        lyricsRepository.clearManualOverride(
                                                            title = title,
                                                            artist = artist,
                                                            album = album,
                                                            durationMs = duration,
                                                            cloudSongId = activeCloudSongId,
                                                        )
                                                        lyricRetryNonce++
                                                    }
                                                    playerOverlay = PlayerOverlay.PLAYBACK_OPTIONS
                                                },
                                                onSelectCandidate = { candidate ->
                                                    val chosen = candidate.result ?: return@LyricSourcePickerPage
                                                    manualLyricOverride = chosen
                                                    if (candidate.hasWordSynced && !customization.preferWordSyncedLyrics) {
                                                        val next = customization.copy(preferWordSyncedLyrics = true, wordHighlight = true)
                                                        customization = next
                                                        next.save(preferences)
                                                    }
                                                    scope.launch {
                                                        lyricsRepository.saveManualOverride(
                                                            title = title,
                                                            artist = artist,
                                                            album = album,
                                                            durationMs = duration,
                                                            cloudSongId = activeCloudSongId,
                                                            result = chosen,
                                                        )
                                                    }
                                                    playerOverlay = PlayerOverlay.PLAYBACK_OPTIONS
                                                },
                                            )
                                        }
                                        PlayerOverlay.QUALITY_PICKER -> {
                                            val activeDirect = if (!isRemote && local.isNetEaseDirect) currentNetEaseTrack else null
                                            val activeExt = if (!isRemote) currentExternalTrack else null
                                            TrackQualityPickerPage(
                                                trackTitle = title,
                                                netEaseTrack = activeDirect,
                                                externalTrack = activeExt,
                                                netEaseRepository = netEaseDirect,
                                                externalRepository = externalMusic,
                                                includeDolby = isPhone,
                                                onSelectQuality = { opt ->
                                                    playerConnection.switchTrackQuality(opt.quality)
                                                    Toast.makeText(context, "正在切换至 ${opt.label}…", Toast.LENGTH_SHORT).show()
                                                    playerOverlay = PlayerOverlay.NONE
                                                },
                                            )
                                        }
                                                                                PlayerOverlay.SLEEP_TIMER -> {
                                            SleepTimerPage(
                                                state = sleepTimerState,
                                                onSetMinutes = { mins ->
                                                    playerConnection.setSleepTimerMinutes(mins)
                                                    Toast.makeText(context, "已设置 $mins 分钟后暂停播放", Toast.LENGTH_SHORT).show()
                                                    playerOverlay = PlayerOverlay.PLAYBACK_OPTIONS
                                                },
                                                onSetEndOfTrack = {
                                                    playerConnection.setSleepTimerEndOfTrack()
                                                    Toast.makeText(context, "将在当前曲目播完后停止", Toast.LENGTH_SHORT).show()
                                                    playerOverlay = PlayerOverlay.PLAYBACK_OPTIONS
                                                },
                                                onCancel = {
                                                    playerConnection.cancelSleepTimer()
                                                    Toast.makeText(context, "已关闭睡眠定时", Toast.LENGTH_SHORT).show()
                                                },
                                            )
                                        }
                                        PlayerOverlay.QUEUE -> {
                                            var queueNonce by remember { mutableIntStateOf(0) }
                                            val entries = remember(local.mediaId, currentNetEaseTrack?.id, queueNonce) {
                                                playerConnection.getQueueSnapshot()
                                            }
                                            PlayQueuePage(
                                                entries = entries,
                                                isHeartbeatMode = isHeartbeatActive,
                                                onJump = { idx ->
                                                    playerConnection.jumpToQueueIndex(idx)
                                                    playerOverlay = PlayerOverlay.NONE
                                                },
                                                onRemove = { idx ->
                                                    if (playerConnection.removeFromQueue(idx)) {
                                                        queueNonce++
                                                    }
                                                },
                                                onMoveNext = { idx ->
                                                    if (playerConnection.moveQueueItemToNext(idx)) {
                                                        queueNonce++
                                                        Toast.makeText(context, "已置顶为下一首播放", Toast.LENGTH_SHORT).show()
                                                    }
                                                },
                                                onClearQueue = {
                                                    playerConnection.clearQueue()
                                                    queueNonce++
                                                    Toast.makeText(context, "已清空播放队列", Toast.LENGTH_SHORT).show()
                                                },
                                            )
                                        }
                                        PlayerOverlay.LYRIC_TUNING -> {
                                            val songKey = "${title}_${artist}"
                                            val activeOffset = remember(songKey, songLyricOffsetNonce, lyricOffset) {
                                                songLyricOffsetPrefs.getInt(songKey, lyricOffset).coerceIn(-10_000, 10_000)
                                            }
                                            LyricTuningOverlay(
                                                lyricOffset = activeOffset,
                                                onAdjustLyricOffset = { nextOffset ->
                                                    val clamped = nextOffset.coerceIn(-10_000, 10_000)
                                                    songLyricOffsetPrefs.edit().putInt(songKey, clamped).apply()
                                                    songLyricOffsetNonce++
                                                },
                                                onToggleTranslation = {
                                                    val next = customization.copy(showTranslation = !customization.showTranslation)
                                                    customization = next
                                                    next.save(preferences)
                                                },
                                                onToggleRomanization = {
                                                    val next = customization.copy(showRomanization = !customization.showRomanization)
                                                    customization = next
                                                    next.save(preferences)
                                                },
                                                onDismiss = { playerOverlay = PlayerOverlay.PLAYBACK_OPTIONS },
                                            )
                                        }
                                        PlayerOverlay.AUDIO_EFFECTS -> {
                                            AudioEffectsPage(
                                                currentPreset = eqPreset,
                                                customBands = customEqBands,
                                                currentSpeed = playbackSpeed,
                                                onSelectPreset = { preset ->
                                                    playerConnection.setEqPreset(preset)
                                                },
                                                onAdjustCustomBand = { bandIdx, gainDb ->
                                                    playerConnection.setCustomEqBand(bandIdx, gainDb)
                                                },
                                                onSelectSpeed = { speed ->
                                                    playerConnection.setPlaybackSpeed(speed)
                                                },
                                                btAutoResume = btAutoResume,
                                                onToggleBtAutoResume = { enabled ->
                                                    PlaybackExtrasHost.setBtAutoResume(enabled)
                                                },
                                                loudnessNorm = loudnessNorm,
                                                onToggleLoudnessNorm = { enabled ->
                                                    PlaybackExtrasHost.setLoudnessNorm(enabled)
                                                },
                                                smoothFade = smoothFade,
                                                onToggleSmoothFade = { enabled ->
                                                    PlaybackExtrasHost.setSmoothFade(enabled)
                                                },
                                                crossfadeSeconds = crossfadeSeconds,
                                                onSelectCrossfadeSeconds = { sec ->
                                                    PlaybackExtrasHost.setCrossfadeSeconds(sec)
                                                },
                                                carLyricBroadcast = carLyricBroadcast,
                                                onToggleCarLyricBroadcast = { enabled ->
                                                    PlaybackExtrasHost.setCarLyricBroadcast(enabled)
                                                },
                                            )
                                        }
                                        PlayerOverlay.LYRIC_POSTER -> {
                                            val activeCloudId = (if (!isRemote && local.isNetEaseDirect) currentNetEaseTrack?.id else null)
                                                ?: activeCloudSongId?.takeIf { it > 0L }
                                            LyricSharePosterPage(
                                                title = title,
                                                artist = artist,
                                                artwork = themeArtwork,
                                                lyrics = effectiveLyric,
                                                positionMs = position.value,
                                                cloudSongId = activeCloudId,
                                                localTrackUri = if (isRemote) null else localTrackUri,
                                                repository = netEaseDirect,
                                                simplifyTraditional = lyricSimplify,
                                                lyricOffsetMs = remember(title, artist, lyricOffset, songLyricOffsetNonce) {
                                                    songLyricOffsetPrefs.getInt("${title}_${artist}", lyricOffset).coerceIn(-10_000, 10_000).toLong()
                                                },
                                            )
                                        }
                                        PlayerOverlay.COMMENTS -> {
                                            val activeCloudId = (if (!isRemote && local.isNetEaseDirect) currentNetEaseTrack?.id else null)
                                                ?: activeCloudSongId?.takeIf { it > 0L }
                                            NetEaseCommentsPage(
                                                songId = activeCloudId,
                                                songTitle = title,
                                                songArtist = artist,
                                                repository = netEaseDirect,
                                            )
                                        }
                                        PlayerOverlay.EARBUD_CONTROLLER -> {
                                            EarbudControllerPage()
                                        }
                                        PlayerOverlay.NONE -> Box(Modifier.fillMaxSize())
                                    }
                                    }
                                }
                            }
                        }
                    }
                    if (!isPhone && aodMinimalMode) {
                        val parsedAodLines = remember(effectiveLyric) {
                            effectiveLyric?.let { LyricTimeline.parse(it, preferWordSynced = false) }.orEmpty()
                        }
                        val activeLyricText = remember(parsedAodLines, position.value) {
                            if (parsedAodLines.isEmpty()) ""
                            else {
                                val idx = parsedAodLines.indexOfLast { it.timeMs <= position.value }.coerceAtLeast(0)
                                parsedAodLines.getOrNull(idx)?.text.orEmpty()
                            }
                        }
                        WatchAodPlaybackOverlay(
                            title = title,
                            artist = artist,
                            activeLyricLine = activeLyricText,
                            isPlaying = if (isRemote) remote.playing else local.playing,
                            artwork = themeArtwork,
                            coverTone = rootTone.value,
                            secondaryCoverTone = secondaryCoverTone,
                            accent = accent,
                            progressFraction = if (duration > 0L) (position.value.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f,
                            powerSaving = reduced,
                            burnInProtection = customization.watchAodBurnInProtection,
                            blindGestures = customization.watchAodBlindGestures,
                            onTogglePlay = {
                                if (isRemote) CloudSessionBridge.toggle() else playerConnection.toggle()
                            },
                            onPrev = {
                                if (isRemote) CloudSessionBridge.previous() else playerConnection.previous()
                            },
                            onNext = {
                                if (isRemote) CloudSessionBridge.next() else playerConnection.next()
                            },
                            onExit = { aodMinimalMode = false },
                        )
                    }
                    if (showStartupDisclaimer) {
                        StartupDisclaimerOverlay(
                            onConfirm = { dontShowAgain ->
                                if (dontShowAgain) {
                                    hideStartupDisclaimer = true
                                    preferences.edit().putBoolean("hide_startup_disclaimer", true).apply()
                                }
                                showStartupDisclaimer = false
                            },
                        )
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberLyrics(
    repository: LyricsRepository,
    title: String,
    artist: String,
    album: String,
    duration: Long,
    id: Long?,
    official: LyricsResult?,
    enabled: Boolean,
    retryNonce: Int = 0,
    preferWordSynced: Boolean = true,
    localFilePath: String? = null,
    localContentUri: String? = null,
    bypassLocalForWordUpgrade: Boolean = false,
): Pair<LyricsResult?, Boolean> {
    val trackIdentity = remember(title, artist, album, id, localFilePath) {
        if (id != null && id > 0) "id:$id" else "$title|$artist|$album|${localFilePath.orEmpty()}"
    }
    var result by remember(trackIdentity) { mutableStateOf<LyricsResult?>(null) }
    var loading by remember(trackIdentity) { mutableStateOf(false) }
    LaunchedEffect(trackIdentity, duration, official, enabled, retryNonce, preferWordSynced, bypassLocalForWordUpgrade) {
        if (enabled && title.isNotBlank()) {
            val hasLoaded = result != null && retryNonce == 0
            if (!hasLoaded) loading = true
            try {
                if (retryNonce == 0 && result == null) {
                    result = repository.saved(title, artist, duration, album, id)
                }
                repeat(3) { attempt ->
                    val online = repository.findLyrics(
                        title = title,
                        artist = artist,
                        album = album,
                        durationMs = duration,
                        cloudSongId = id,
                        official = official,
                        forceRefresh = retryNonce > 0 && attempt == 0,
                        preferWordSynced = preferWordSynced,
                        localFilePath = localFilePath,
                        localContentUri = localContentUri,
                        bypassLocalForWordUpgrade = bypassLocalForWordUpgrade,
                    )
                    if (online != null) {
                        result = online
                        return@LaunchedEffect
                    }
                    if (attempt < 2) delay(12_000)
                }
            } finally {
                loading = false
            }
        }
    }
    return result to loading
}

private enum class BackdropSurface { PLAYER, LIST, LYRICS }

@Composable
private fun Backdrop(
    artworkImage: ImageBitmap?,
    surface: BackdropSurface = BackdropSurface.PLAYER,
    phase: State<Float>,
) {
    val lyrics = surface == BackdropSurface.LYRICS
    val mode = LocalBackdropMode.current
    val customization = LocalUiCustomization.current
    val strength = customization.backgroundStrength / 100f
    val colors = MaterialTheme.colorScheme
    val colorDuration = if (!LocalReducedMotion.current && customization.animationsEnabled) {
        (customization.coverDuration * 2).coerceIn(280, 640)
    } else 0
    val tone by animateColorAsState(LocalCoverTone.current, tween(colorDuration), label = "backdrop-tone")
    val primaryContainer by animateColorAsState(colors.primaryContainer, tween(colorDuration), label = "backdrop-primary-container")
    val accent by animateColorAsState(Accent, tween(colorDuration), label = "backdrop-accent")
    val secondaryTone by animateColorAsState(LocalSecondaryCoverTone.current, tween(colorDuration), label = "backdrop-secondary")

    if (LocalReducedMotion.current || mode == BackdropMode.PLAIN) {
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val subtleWash = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to primaryContainer.copy(alpha = 0.34f),
                        0.70f to Color.Transparent,
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.32f),
                    radius = size.maxDimension * 0.82f,
                )
                onDrawBehind { drawRect(subtleWash) }
            },
        )
        return
    }

    if (mode == BackdropMode.BLUR && artworkImage != null) {
        Image(
            bitmap = artworkImage,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.Medium,
        )
    } else if (mode == BackdropMode.FLUID) {
        if (LocalIsPhone.current) {
            val coverLum = LocalCoverLuminance.current
            val adaptivePhoneScrim = (0.14f + ((coverLum - 0.42f).coerceAtLeast(0f) * 0.48f)).coerceIn(0.14f, 0.44f)
            Box(Modifier.fillMaxSize()) {
                AppleMusicFluidMeshBackground(
                    tone = tone,
                    secondaryTone = secondaryTone,
                    primaryContainer = primaryContainer,
                    accent = accent,
                    phase = phase,
                    strength = strength,
                    amplitude = (customization.fluidAmplitude / 7f).coerceIn(0.45f, 1.4f),
                    driftEnabled = customization.fluidDrift && customization.animationMode != AnimationMode.OFF && !LocalReducedMotion.current,
                )
                Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = adaptivePhoneScrim)) })
            }
            return
        }
        val orbitScale = (customization.fluidAmplitude / 10f).coerceIn(0.15f, 1f) * if (lyrics) 0.16f else 0.10f
        val fluidIntensity = (0.35f + 0.65f * strength).coerceIn(0f, 1f)
        val staticFluid = !customization.fluidDrift || customization.animationMode == AnimationMode.OFF || LocalReducedMotion.current
        // Zero-allocation cached radial shaders: when drifting, only translate the canvas matrix (0 Brush/Shader allocations per frame!)
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val r1 = size.maxDimension * 0.98f
                val r2 = size.maxDimension * 0.86f
                val r3 = size.maxDimension * 0.80f
                val c1 = Offset(size.width * 0.42f, size.height * 0.28f)
                val c2 = Offset(size.width * 0.82f, size.height * 0.76f)
                val c3 = Offset(size.width * 0.18f, size.height * 0.82f)
                val primaryGlow = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to tone.copy(alpha = 0.84f * fluidIntensity),
                        0.50f to primaryContainer.copy(alpha = 0.48f * fluidIntensity),
                        1.0f to Color.Transparent,
                    ),
                    center = c1,
                    radius = r1,
                )
                val accentField = Brush.radialGradient(
                    listOf(accent.copy(alpha = 0.46f * fluidIntensity), Color.Transparent),
                    center = c2,
                    radius = r2,
                )
                val secondaryField = Brush.radialGradient(
                    listOf(secondaryTone.copy(alpha = 0.40f * fluidIntensity), Color.Transparent),
                    center = c3,
                    radius = r3,
                )
                onDrawBehind {
                    if (staticFluid) {
                        drawCircle(primaryGlow, radius = r1, center = c1)
                        drawCircle(accentField, radius = r2, center = c2)
                        drawCircle(secondaryField, radius = r3, center = c3)
                    } else {
                        val p = phase.value.toDouble()
                        val dx1 = (sin(p) * size.width * orbitScale).toFloat()
                        val dy1 = (cos(p * 0.85) * size.height * orbitScale).toFloat()
                        val dx2 = (cos(p * 1.15 + 1.2) * size.width * orbitScale).toFloat()
                        val dy2 = (sin(p * 0.9 + 2.1) * size.height * orbitScale).toFloat()
                        val dx3 = (sin(p * 0.7 + 3.4) * size.width * orbitScale).toFloat()
                        val dy3 = (cos(p * 1.1 + 0.6) * size.height * orbitScale).toFloat()
                        withTransform({ translate(left = dx1, top = dy1) }) {
                            drawCircle(primaryGlow, radius = r1, center = c1)
                        }
                        withTransform({ translate(left = dx2, top = dy2) }) {
                            drawCircle(accentField, radius = r2, center = c2)
                        }
                        withTransform({ translate(left = dx3, top = dy3) }) {
                            drawCircle(secondaryField, radius = r3, center = c3)
                        }
                    }
                }
            },
        )
    }
    // Gentle legibility scrim + subtle outer bezel vignette so Fluid and Blur stay vividly visible!
    val coverLum = LocalCoverLuminance.current
    val brightCoverBoost = ((coverLum - 0.38f).coerceAtLeast(0f) * 0.56f).coerceIn(0f, 0.34f)
    val legibilityScrim = when (mode) {
        BackdropMode.PLAIN -> 0.84f
        BackdropMode.FLUID -> (0.28f - strength * 0.14f + brightCoverBoost * 0.7f).coerceIn(0.16f, 0.58f)
        BackdropMode.BLUR -> (0.52f - strength * 0.28f + brightCoverBoost).coerceIn(0.26f, 0.78f)
    }
    Box(
        Modifier.fillMaxSize().drawWithCache {
            val vignette = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to Color.Transparent,
                    0.70f to Color.Transparent,
                    1.0f to Color.Black.copy(alpha = 0.26f),
                ),
                center = Offset(size.width * 0.5f, size.height * 0.5f),
                radius = size.maxDimension * 0.58f,
            )
            onDrawBehind {
                drawRect(Background.copy(alpha = legibilityScrim))
                drawRect(vignette)
            }
        },
    )
}

@Composable
private fun MaterialSurface(modifier: Modifier = Modifier, selected: Boolean = false, content: @Composable () -> Unit) {
    val isPhone = LocalIsPhone.current
    val shape = RoundedCornerShape(if (isPhone) 22.dp else OptionCorner)
    val fill = optionFill(selected)
    Box(
        modifier.adaptiveMaterialSurface(
            shape = shape,
            selected = selected,
            fillColor = fill,
            accentColor = MaterialTheme.colorScheme.primary,
        ),
    ) { content() }
}

@Composable
internal fun IconControl(icon: ImageVector, label: String, onClick: () -> Unit, primary: Boolean = false,
                        selected: Boolean = false, enabled: Boolean = true,
                        mediaAction: Boolean = false) {
    val size = if (primary) 56.dp else 48.dp
    val iconFade = motionDuration(LocalUiCustomization.current.fadeDuration)
    val haptics = rememberWatchHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val customization = LocalUiCustomization.current
    val activePress = pressed && enabled && !LocalReducedMotion.current && customization.animationsEnabled
    val pressSpring = if (LocalReducedMotion.current) snap<Float>() else spring(dampingRatio = 0.52f, stiffness = 580f)
    val scale = animateFloatAsState(if (activePress) 0.87f else 1f, pressSpring, label = "icon-press")
    val rotation = animateFloatAsState(if (!activePress) 0f else when (icon) {
        Icons.Rounded.SkipPrevious -> -10f
        Icons.Rounded.SkipNext -> 10f
        else -> 0f
    }, pressSpring, label = "skip-press")
    val isFrostedBtn = !LocalReducedMotion.current && customization.dockStyle == DockStyle.FROSTED && !primary && !mediaAction && !selected
    val isLiquidBtn = !LocalReducedMotion.current && customization.dockStyle == DockStyle.LIQUID_GLASS && !primary && !mediaAction && !selected
    val colors = if (mediaAction) IconButtonDefaults.filledIconButtonColors(
        containerColor = MaterialTheme.colorScheme.secondary, contentColor = MaterialTheme.colorScheme.onSecondary
    ) else if (primary || selected) IconButtonDefaults.filledIconButtonColors(
        containerColor = Accent, contentColor = MaterialTheme.colorScheme.onPrimary
    ) else IconButtonDefaults.filledTonalIconButtonColors(
        containerColor = if (isFrostedBtn) Color.Transparent else if (isLiquidBtn) LocalSurfaceTone.current.copy(alpha = 0.56f) else LocalSurfaceTone.current.copy(alpha = 0.82f),
        contentColor = Color.White,
    )
    val glassMod = if (isFrostedBtn) {
        Modifier.adaptiveMaterialSurface(
            shape = CircleShape,
            selected = selected,
            fillColor = LocalSurfaceTone.current.copy(alpha = 0.45f),
            accentColor = Accent,
            isCircularButton = true,
        )
    } else if (isLiquidBtn) {
        Modifier.border(0.65.dp, Color.White.copy(alpha = 0.16f), CircleShape)
    } else {
        Modifier
    }
    FilledIconButton(
        onClick = {
            haptics.tap()
            onClick()
        },
        enabled = enabled,
        modifier = Modifier.size(size).graphicsLayer { scaleX = scale.value; scaleY = scale.value }.then(glassMod),
        interactionSource = interaction,
        shapes = IconButtonDefaults.animatedShapes(),
        colors = colors,
        border = null,
    ) {
        AnimatedContent(icon, transitionSpec = { fadeIn(tween(iconFade)) togetherWith fadeOut(tween(iconFade)) }, label = "icon") {
            Icon(it, label, Modifier.size(if (primary) 30.dp else 23.dp).graphicsLayer { rotationZ = rotation.value },
                tint = if (mediaAction) MaterialTheme.colorScheme.onSecondary
                    else if (primary || selected) MaterialTheme.colorScheme.onPrimary else Color.White)
        }
    }
}

@Composable
internal fun SurfaceButton(modifier: Modifier = Modifier, selected: Boolean = false,
                          click: () -> Unit, enabled: Boolean = true, songRow: Boolean = false,
                          transformation: SurfaceTransformation? = null,
                          content: @Composable RowScope.() -> Unit) {
    val haptics = rememberWatchHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val customization = LocalUiCustomization.current
    val reduced = LocalReducedMotion.current
    val activePress = pressed && !reduced && customization.animationsEnabled
    var tapFlash by remember { mutableStateOf(false) }
    LaunchedEffect(tapFlash) {
        if (tapFlash) {
            delay(55L)
            tapFlash = false
        }
    }
    val isPhone = LocalIsPhone.current
    val pressSpring = if (reduced) snap<Float>() else spring(dampingRatio = 0.52f, stiffness = 560f)
    val targetScale = when {
        activePress -> 0.93f
        tapFlash -> if (isPhone) 0.965f else 0.93f
        else -> 1f
    }
    val holdScale = animateFloatAsState(targetScale, pressSpring, label = "surface-press")
    val baseFill = optionFill(selected)
    val targetFill = if (activePress || tapFlash) lerp(baseFill, MaterialTheme.colorScheme.primary, 0.24f) else baseFill
    val fillState = animateColorAsState(targetFill,
        if (reduced) snap() else tween(130, easing = FastOutSlowInEasing), label = "surface-selection")
    if (isPhone) {
        val phoneShape = RoundedCornerShape(if (songRow) 20.dp else 22.dp)
        val useFrosted = !reduced && customization.dockStyle == DockStyle.FROSTED && LocalHazeState.current != null
        val useLiquid = !reduced && customization.dockStyle == DockStyle.LIQUID_GLASS
        val surfaceMod = if (useFrosted) {
            Modifier.adaptiveMaterialSurface(
                shape = phoneShape,
                selected = selected || activePress || tapFlash,
                fillColor = fillState.value,
                accentColor = MaterialTheme.colorScheme.primary,
            )
        } else if (useLiquid) {
            Modifier
                .clip(phoneShape)
                .drawBehind { drawRect(fillState.value.copy(alpha = if (selected) 0.74f else 0.60f)) }
                .border(0.65.dp, Color.White.copy(alpha = if (selected) 0.28f else 0.14f), phoneShape)
        } else {
            Modifier
                .clip(phoneShape)
                .drawBehind { drawRect(fillState.value) }
        }
        Row(
            modifier = modifier
                .heightIn(min = if (songRow) 64.dp else 60.dp)
                .graphicsLayer {
                    val s = holdScale.value
                    scaleX = s
                    scaleY = s
                }
                .then(surfaceMod)
                .clickable(
                    enabled = enabled,
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    role = Role.Button,
                ) {
                    haptics.tap()
                    click()
                    if (!reduced && customization.animationsEnabled) {
                        tapFlash = true
                    }
                }
                .padding(horizontal = if (songRow) 14.dp else 16.dp, vertical = if (songRow) 10.dp else 12.dp)
                .semantics { this.selected = selected },
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
        return
    }
    val cornerSpring = if (reduced) snap<androidx.compose.ui.unit.Dp>() else spring(dampingRatio = 0.58f, stiffness = 520f)
    val corner by animateDpAsState(if (songRow) { if (activePress || tapFlash) SongPressedCorner else SongCorner }
        else { if (activePress || tapFlash) OptionPressedCorner else OptionCorner },
        cornerSpring, label = "surface-shape")
    val watchShape = RoundedCornerShape(corner)
    val watchFrosted = !reduced && customization.dockStyle == DockStyle.FROSTED && LocalHazeState.current != null
    val watchLiquid = !reduced && customization.dockStyle == DockStyle.LIQUID_GLASS
    val watchGlassMod = if (watchFrosted) {
        Modifier.adaptiveMaterialSurface(
            shape = watchShape,
            selected = selected || activePress || tapFlash,
            fillColor = fillState.value,
            accentColor = MaterialTheme.colorScheme.primary,
        )
    } else if (watchLiquid) {
        Modifier.border(0.65.dp, Color.White.copy(alpha = if (selected) 0.26f else 0.14f), watchShape)
    } else {
        Modifier
    }
    FilledTonalButton(
        onClick = {
            haptics.tap()
            click()
            if (!reduced && customization.animationsEnabled) {
                tapFlash = true
            }
        },
        enabled = enabled,
        modifier = modifier.heightIn(min = 56.dp)
            .graphicsLayer {
                val s = holdScale.value
                scaleX = s
                scaleY = s
            }
            .then(watchGlassMod)
            .semantics { this.selected = selected },
        shape = watchShape,
        interactionSource = interaction,
        transformation = transformation,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = if (watchFrosted) Color.Transparent else if (watchLiquid) fillState.value.copy(alpha = if (selected) 0.72f else 0.58f) else fillState.value,
            contentColor = Foreground,
        ),
        contentPadding = if (songRow) PaddingValues(horizontal = 10.dp, vertical = 7.dp) else OptionPadding,
        content = content,
    )
}

@Composable
internal fun Cover(
    artwork: Bitmap?,
    modifier: Modifier,
    title: String = "专辑封面",
    artist: String = "",
    cornerRadius: Dp? = null,
    loadingPlaceholder: Boolean = false,
) {
    val shape = when {
        cornerRadius != null -> RoundedCornerShape(cornerRadius)
        LocalIsPhone.current -> RoundedCornerShape(12.dp)
        else -> RoundedCornerShape(28)
    }
    Box(modifier.clip(shape).background(LocalSurfaceTone.current.copy(alpha = 0.85f)), contentAlignment = Alignment.Center) {
        if (artwork != null) {
            val coverImg = remember(artwork) { artwork.asImageBitmap() }
            Image(
                coverImg,
                title,
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                filterQuality = if (LocalIsPhone.current) androidx.compose.ui.graphics.FilterQuality.High else androidx.compose.ui.graphics.FilterQuality.Low,
            )
        } else if (!loadingPlaceholder) {
            GeneratedCover(title, artist)
        }
    }
}

@Composable
internal fun NowPlayingEqualizer(
    playing: Boolean,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier.size(18.dp),
) {
    val reduced = LocalReducedMotion.current || !LocalUiCustomization.current.animationsEnabled
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val animate = playing && !reduced && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val phase = if (animate) {
        rememberInfiniteTransition(label = "am-eq").animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1_100, easing = LinearEasing), RepeatMode.Restart),
            label = "am-eq-phase",
        )
    } else remember { mutableFloatStateOf(0f) }

    Canvas(modifier.semantics { contentDescription = if (playing) "正在播放" else "已暂停" }) {
        val barCount = 3
        val gap = size.width * 0.14f
        val barWidth = (size.width - gap * (barCount - 1)) / barCount
        val corner = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f, barWidth / 2f)
        val p = phase.value.toDouble()
        for (i in 0 until barCount) {
            val hFrac = if (animate) {
                val wave = 0.5f + 0.5f * sin(p * (1.0 + i * 0.35) + i * 1.9).toFloat()
                (0.28f + wave * 0.68f).coerceIn(0.24f, 0.96f)
            } else {
                when (i) {
                    0 -> 0.36f
                    1 -> 0.58f
                    else -> 0.32f
                }
            }
            val h = size.height * hFrac
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (barWidth + gap), size.height - h),
                size = androidx.compose.ui.geometry.Size(barWidth, h),
                cornerRadius = corner,
            )
        }
    }
}

private val FallbackCoverColors = listOf(0xFF74344B, 0xFF235A54, 0xFF46577B, 0xFF795130,
    0xFF526337, 0xFF694976, 0xFF32636F, 0xFF784C54, 0xFF55595E, 0xFF705C32).map { Color(it) }

@Composable
private fun GeneratedCover(title: String, artist: String) {
    val identity = remember(title, artist) { CoverIdentity.forSong(title, artist) }
    Box(Modifier.fillMaxSize().semantics { contentDescription = "$title，无专辑封面" }.drawWithCache {
        val width = size.width
        val height = size.height
        val ink = Color.White.copy(alpha = 0.15f)
        val step = size.minDimension / (4f + identity.variation * 0.35f)
        val stroke = size.minDimension * 0.035f
        val path = Path().apply {
            when (identity.pattern) {
                0 -> repeat(12) { i ->
                    val x = (i - 5) * step
                    moveTo(x, 0f); lineTo(x + height, height)
                }
                1 -> repeat(7) { i ->
                    val y = i * step
                    moveTo(0f, y); lineTo(width, y)
                    moveTo(y, 0f); lineTo(y, height)
                }
                2 -> repeat(7) { i ->
                    val y = (i - 2) * step
                    moveTo(0f, y + step); lineTo(width * 0.5f, y); lineTo(width, y + step)
                }
                3 -> repeat(5) { i ->
                    val inset = i * step * 0.55f
                    moveTo(inset, height); lineTo(inset, inset); lineTo(width, inset)
                }
                4 -> repeat(7) { i ->
                    val y = (i - 2) * step
                    moveTo(0f, y); cubicTo(width * 0.3f, y + step, width * 0.7f, y - step, width, y + step * 0.5f)
                }
                else -> repeat(6) { i ->
                    val x = i * step
                    moveTo(x, 0f); lineTo(x, height * 0.32f)
                    lineTo(x + step * 0.5f, height * 0.32f); lineTo(x + step * 0.5f, height)
                }
            }
        }
        onDrawBehind {
            drawRect(FallbackCoverColors[identity.colorIndex])
            drawPath(path, ink, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        }
    }, contentAlignment = Alignment.Center) {
        Text(identity.glyph, fontSize = 21.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold,
            color = Color.White, maxLines = 1)
    }
}

private data class TrackCover(val track: String, val artwork: Bitmap?)

@Composable
private fun PlayerPage(title: String, artist: String, artwork: Bitmap?, playing: Boolean, position: State<Long>, duration: Long,
                       toggle: () -> Unit, previous: () -> Unit, next: () -> Unit,
                       openVolume: () -> Unit, openProgress: () -> Unit, openOptions: () -> Unit, inputActive: Boolean,
                       sourceBadge: String? = null, playbackError: String? = null, onDismissError: () -> Unit = {},
                       seek: (Long) -> Unit = {}, canSeek: Boolean = false, artworkKey: String = "", openQualityPicker: (() -> Unit)? = null) {
    LaunchedEffect(playbackError) {
        if (!playbackError.isNullOrBlank()) {
            delay(4_000)
            onDismissError()
        }
    }
    val haptics = rememberWatchHaptics()
    var trackDirection by remember { mutableIntStateOf(1) }
    var lastDirActionMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(lastDirActionMs) {
        if (lastDirActionMs > 0L) {
            delay(450L)
            lastDirActionMs = 0L
        }
    }
    val previousTrack = {
        haptics.tap()
        trackDirection = -1
        lastDirActionMs = SystemClock.uptimeMillis()
        previous()
    }
    val nextTrack = {
        haptics.tap()
        trackDirection = 1
        lastDirActionMs = SystemClock.uptimeMillis()
        next()
    }
    val togglePlayback = {
        haptics.confirm()
        toggle()
    }
    val isPhone = LocalIsPhone.current
    if (isPhone) {
        PhonePlayerPage(
            title = title,
            artist = artist,
            artwork = artwork,
            playing = playing,
            position = position,
            duration = duration,
            toggle = togglePlayback,
            previous = previousTrack,
            next = nextTrack,
            openVolume = openVolume,
            openOptions = openOptions,
            seek = seek,
            canSeek = canSeek,
            sourceBadge = sourceBadge,
            playbackError = playbackError,
            onDismissError = onDismissError,
            trackDirection = trackDirection,
            lastDirActionMs = lastDirActionMs,
            artworkKey = artworkKey,
            openQualityPicker = openQualityPicker,
            visible = inputActive,
        )
        return
    }
    val rotaryAction = LocalUiCustomization.current.rotaryAction
    BoxWithConstraints(Modifier.fillMaxSize().rotaryControl(inputActive,
        onActivate = if (rotaryAction == RotaryAction.VOLUME) openVolume else openProgress,
        onSteps = {})) {
        val customization = LocalUiCustomization.current
        val reduced = LocalReducedMotion.current
        val coverMotion = if (reduced) snap<IntOffset>() else MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
        val coverScaleSpec = if (reduced) snap<Float>() else MaterialTheme.motionScheme.fastSpatialSpec<Float>()
        val coverFade = motionDuration(customization.coverDuration)
        val compact = maxWidth < 210.dp
        val metadataWidth = maxWidth * 0.80f
        val trackKey = remember(title, artist) { "$title\u0000$artist" }
        var displayedCover by remember { mutableStateOf(TrackCover(trackKey, artwork)) }
        LaunchedEffect(trackKey, artwork) {
            if (artwork == null) delay(180)
            displayedCover = TrackCover(trackKey, artwork)
        }
        AnimatedContent(
            targetState = displayedCover,
            contentKey = { it.track },
            modifier = Modifier.align(Alignment.TopCenter).padding(top = maxHeight * if (compact) 0.13f else 0.15f).width(metadataWidth),
            transitionSpec = {
                val direction = trackDirection
                ((slideInHorizontally(coverMotion) { width -> direction * width * customization.slideDistance / 100 } +
                    scaleIn(coverScaleSpec, initialScale = 0.92f) +
                    fadeIn(tween(coverFade))) togetherWith
                    (slideOutHorizontally(coverMotion) { width -> -direction * width * customization.slideDistance / 100 } +
                        scaleOut(coverScaleSpec, targetScale = 0.92f) +
                        fadeOut(tween(coverFade)))).using(null)
            },
            label = "track-metadata-transition",
        ) { snapshot ->
            val trackTitle = snapshot.track.substringBefore('\u0000')
            val trackArtist = snapshot.track.substringAfter('\u0000')
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    trackTitle,
                    fontSize = if (compact) 15.sp else 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .basicMarquee(iterations = if (LocalReducedMotion.current) 0 else 1, initialDelayMillis = 1_600),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (sourceBadge != null) {
                        Box(
                            modifier = Modifier
                                .padding(end = 5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        ) {
                            Text(
                                sourceBadge,
                                fontSize = 9.sp,
                                lineHeight = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                            )
                        }
                    }
                    Text(trackArtist, fontSize = 12.sp, lineHeight = 16.sp, color = Secondary, maxLines = 1, textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Row(Modifier.align(Alignment.Center).offset(y = -maxHeight * 0.01f).height(68.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
            IconControl(Icons.Rounded.SkipPrevious, "上一首", previousTrack, mediaAction = true)
            MediaPlaybackButton(position, duration, playing, togglePlayback, diameter = if (compact) 60.dp else 68.dp, active = inputActive)
            IconControl(Icons.Rounded.SkipNext, "下一首", nextTrack, mediaAction = true)
        }
        val volInteraction = remember { MutableInteractionSource() }
        val optInteraction = remember { MutableInteractionSource() }
        val volPressed by volInteraction.collectIsPressedAsState()
        val optPressed by optInteraction.collectIsPressedAsState()
        val widthSpring = if (reduced) snap<Float>() else MaterialTheme.motionScheme.fastSpatialSpec<Float>()
        val volWeight by animateFloatAsState(if (volPressed && !reduced) 1.28f else 1f, widthSpring, label = "vol-w")
        val optWeight by animateFloatAsState(if (optPressed && !reduced) 1.28f else 1f, widthSpring, label = "opt-w")
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = maxOf(maxHeight * if (compact) 0.12f else 0.14f, 22.dp))
                .widthIn(min = 120.dp, max = 148.dp)
                .fillMaxWidth(0.64f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledIconButton(
                onClick = openVolume,
                modifier = Modifier.weight(volWeight).height(46.dp),
                interactionSource = volInteraction,
                shapes = IconButtonDefaults.animatedShapes(),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ),
            ) {
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, "调节音量", Modifier.size(23.dp))
            }
            FilledIconButton(
                onClick = openOptions,
                modifier = Modifier.weight(optWeight).height(46.dp),
                interactionSource = optInteraction,
                shapes = IconButtonDefaults.animatedShapes(),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ),
            ) {
                Icon(Icons.Rounded.MoreVert, "更多播放选项", Modifier.size(23.dp))
            }
        }
        AnimatedVisibility(
            visible = !playbackError.isNullOrBlank(),
            enter = fadeIn(tween(180)) + scaleIn(MaterialTheme.motionScheme.fastSpatialSpec(), initialScale = 0.90f),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = maxOf(maxHeight * 0.31f, 70.dp), start = 16.dp, end = 16.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .clickable(onClick = onDismissError)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    playbackError.orEmpty(),
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PhonePlayerPage(
    title: String,
    artist: String,
    artwork: Bitmap?,
    playing: Boolean,
    position: State<Long>,
    duration: Long,
    toggle: () -> Unit,
    previous: () -> Unit,
    next: () -> Unit,
    openVolume: () -> Unit,
    openOptions: () -> Unit,
    seek: (Long) -> Unit,
    canSeek: Boolean,
    sourceBadge: String?,
    playbackError: String?,
    onDismissError: () -> Unit,
    trackDirection: Int,
    lastDirActionMs: Long,
    artworkKey: String,
    openQualityPicker: (() -> Unit)? = null,
    visible: Boolean = true,
) {
    val reduced = LocalReducedMotion.current
    val customization = LocalUiCustomization.current
    val bottomInset = LocalPhoneBottomBarInset.current
    val coverTone = LocalCoverTone.current
    val trackKey = remember(title, artist, artworkKey) {
        val idPart = artworkKey.ifBlank { "$title|$artist" }
        "$idPart\u0000$title\u0000$artist"
    }

    val safeArtwork = artwork

    // Consume explicit prev/next direction strictly once per track change; otherwise use clean scale+crossfade (dir = 0)
    var consumedDirActionMs by remember { mutableLongStateOf(0L) }
    val effectiveDir = remember(trackKey) {
        if (lastDirActionMs > 0L &&
            lastDirActionMs != consumedDirActionMs &&
            SystemClock.uptimeMillis() - lastDirActionMs < 500L
        ) {
            consumedDirActionMs = lastDirActionMs
            trackDirection
        } else {
            0
        }
    }

    val coverScale by animateFloatAsState(
        targetValue = if (playing || reduced) 1f else 0.90f,
        animationSpec = if (reduced) snap() else spring(dampingRatio = 0.68f, stiffness = 240f),
        label = "phone-cover-scale",
    )


    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(bottom = bottomInset + 12.dp, start = 24.dp, end = 24.dp, top = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        val coverSize = minOf(maxWidth * 0.86f, maxHeight * 0.48f, 360.dp).coerceAtLeast(180.dp)
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly,
        ) {
            if (!sourceBadge.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f))
                        .padding(horizontal = 14.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (playing) {
                        NowPlayingEqualizer(
                            playing = visible,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                    Text(
                        sourceBadge,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                    )
                }
            } else {
                Spacer(Modifier.height(4.dp))
            }

            // Suppress default GeneratedCover flash for 280ms while real artwork decodes asynchronously
            var showFallbackCover by remember(trackKey) { mutableStateOf(false) }
            LaunchedEffect(trackKey, safeArtwork) {
                if (safeArtwork != null) {
                    showFallbackCover = false
                } else {
                    delay(280L)
                    showFallbackCover = true
                }
            }

            // Large rounded-square album artwork (keyed by trackKey so Compose never reuses previous track's slot)
            val waitLoading = safeArtwork == null && !showFallbackCover
            key(trackKey) {
                Cover(
                    artwork = safeArtwork,
                    modifier = Modifier
                        .size(coverSize)
                        .graphicsLayer {
                            scaleX = coverScale
                            scaleY = coverScale
                        },
                    title = title,
                    artist = artist,
                    cornerRadius = 24.dp,
                    loadingPlaceholder = waitLoading,
                )
            }

            // Track title & artist
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    title,
                    fontSize = 21.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .basicMarquee(iterations = if (reduced) 0 else 2, initialDelayMillis = 1_500),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    artist,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    color = Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            val audioBadge by NetEasePlaybackHost.audioBadge.collectAsStateWithLifecycle()
            // Apple Music-style expanding capsule seekbar + centered Dolby Atmos / Lossless badge
            PhoneSeekBar(
                position = position,
                duration = duration,
                playing = playing,
                canSeek = canSeek,
                onSeek = seek,
                audioBadge = audioBadge,
                onClickQualityBadge = openQualityPicker,
                active = visible,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            )

            // Transport controls
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                IconControl(Icons.Rounded.SkipPrevious, "上一首", previous, mediaAction = true)
                MediaPlaybackButton(position, duration, playing, toggle, diameter = 76.dp, active = visible)
                IconControl(Icons.Rounded.SkipNext, "下一首", next, mediaAction = true)
            }

            // Bottom M3E tonal quick action pills
            Row(
                modifier = Modifier.fillMaxWidth().widthIn(max = 290.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = openVolume,
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.90f),
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    ),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(19.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("音量", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                FilledTonalButton(
                    onClick = openOptions,
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.90f),
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    ),
                ) {
                    Icon(Icons.Rounded.Tune, null, Modifier.size(19.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("选项", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        AnimatedVisibility(
            visible = !playbackError.isNullOrBlank(),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 42.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .clickable(onClick = onDismissError)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    playbackError.orEmpty(),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun PhoneSeekBar(
    position: State<Long>,
    duration: Long,
    playing: Boolean,
    canSeek: Boolean,
    onSeek: (Long) -> Unit,
    audioBadge: AudioQualityBadge = AudioQualityBadge.NONE,
    onClickQualityBadge: (() -> Unit)? = null,
    active: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberWatchHaptics()
    val reduced = LocalReducedMotion.current
    val safeDuration = duration.coerceAtLeast(0L)
    val smoothPos = rememberSmoothPlaybackPosition(
        reportedPosition = position,
        durationMs = safeDuration,
        playing = playing,
        reduced = reduced,
        active = active,
    )
    var draggingFraction by remember { mutableStateOf<Float?>(null) }
    val isInteracting = draggingFraction != null

    // Apple Music expanding capsule bar: sleek 6dp idle -> expands to 12dp on touch/drag
    val barHeight = animateDpAsState(
        targetValue = if (isInteracting) 12.dp else 6.dp,
        animationSpec = if (reduced) snap() else spring(dampingRatio = 0.68f, stiffness = 420f),
        label = "am-seekbar-height",
    )
    val fillAlpha = animateFloatAsState(
        targetValue = if (isInteracting) 1.0f else 0.86f,
        animationSpec = if (reduced) snap() else tween(160),
        label = "am-seekbar-alpha",
    )
    val timeColor by animateColorAsState(
        targetValue = if (isInteracting) Color.White else Secondary,
        animationSpec = if (reduced) snap() else tween(160),
        label = "am-seekbar-time-color",
    )

    // Quantize displayed seconds to 1Hz so Text labels NEVER trigger 120Hz recompositions!
    val displaySec by remember(smoothPos, safeDuration, draggingFraction) {
        derivedStateOf {
            val drag = draggingFraction
            val ms = if (drag != null && safeDuration > 0L) {
                (drag * safeDuration).toLong()
            } else {
                smoothPos.value.coerceIn(0L, safeDuration)
            }
            (ms / 1_000L).coerceAtLeast(0L)
        }
    }
    val remainingSec = ((safeDuration / 1_000L) - displaySec).coerceAtLeast(0L)

    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .pointerInput(canSeek, safeDuration) {
                    if (!canSeek || safeDuration <= 0L) return@pointerInput
                    detectTapGestures { offset ->
                        val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        haptics.tap()
                        onSeek((frac * safeDuration).toLong())
                    }
                }
                .pointerInput(canSeek, safeDuration) {
                    if (!canSeek || safeDuration <= 0L) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            haptics.tap()
                            draggingFraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            draggingFraction?.let { frac ->
                                haptics.confirm()
                                onSeek((frac * safeDuration).toLong())
                            }
                            draggingFraction = null
                        },
                        onDragCancel = { draggingFraction = null },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            draggingFraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        },
                    )
                }
                .drawBehind {
                    // Pure draw-phase progress bar: 120fps silky motion with ZERO Compose recomposition or relayout!
                    val hPx = barHeight.value.toPx().coerceAtMost(size.height)
                    val topY = (size.height - hPx) * 0.5f
                    val radius = androidx.compose.ui.geometry.CornerRadius(hPx * 0.5f, hPx * 0.5f)
                    val trackAlpha = if (isInteracting) 0.28f else 0.20f
                    drawRoundRect(
                        color = Color.White.copy(alpha = trackAlpha),
                        topLeft = Offset(0f, topY),
                        size = androidx.compose.ui.geometry.Size(size.width, hPx),
                        cornerRadius = radius,
                    )
                    val frac = draggingFraction ?: if (safeDuration > 0L) {
                        (smoothPos.value.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    val fillW = (size.width * frac).coerceIn(0f, size.width)
                    if (fillW > 0.5f) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = fillAlpha.value),
                            topLeft = Offset(0f, topY),
                            size = androidx.compose.ui.geometry.Size(fillW, hPx),
                            cornerRadius = radius,
                        )
                    }
                },
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 5.dp),
        ) {
            Text(
                clock(displaySec * 1_000L),
                fontSize = 11.sp,
                fontWeight = if (isInteracting) FontWeight.SemiBold else FontWeight.Medium,
                color = timeColor,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.align(Alignment.CenterStart),
            )
            Box(modifier = Modifier.align(Alignment.Center)) {
                when (audioBadge) {
                    AudioQualityBadge.DOLBY_ATMOS -> AppleMusicDolbyAtmosBadge(onClick = onClickQualityBadge)
                    AudioQualityBadge.LOSSLESS -> AppleMusicLosslessBadge(onClick = onClickQualityBadge)
                    AudioQualityBadge.EXHIGH -> if (onClickQualityBadge != null) AppleMusicQualityPill("极高", onClick = onClickQualityBadge)
                    AudioQualityBadge.STANDARD -> if (onClickQualityBadge != null) AppleMusicQualityPill("标准", onClick = onClickQualityBadge)
                    else -> Unit
                }
            }
            Text(
                if (safeDuration > 0L) "-${clock(remainingSec * 1_000L)}" else "--:--",
                fontSize = 11.sp,
                fontWeight = if (isInteracting) FontWeight.SemiBold else FontWeight.Medium,
                color = timeColor,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
private fun AppleMusicDolbyAtmosBadge(onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 7.dp, vertical = 2.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        // Authentic Dolby Double-D geometric vector mark
        Canvas(modifier = Modifier.size(width = 14.dp, height = 10.dp)) {
            val w = size.width
            val h = size.height
            val gap = w * 0.08f
            val halfW = (w - gap) / 2f
            val r = h / 2f
            val c = Color.White.copy(alpha = 0.88f)
            val leftPath = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, 0f)
                lineTo(halfW - r * 0.45f, 0f)
                cubicTo(halfW + r * 0.15f, 0f, halfW + r * 0.15f, h, halfW - r * 0.45f, h)
                lineTo(0f, h)
                close()
            }
            val rightStart = halfW + gap
            val rightPath = androidx.compose.ui.graphics.Path().apply {
                moveTo(w, 0f)
                lineTo(rightStart + r * 0.45f, 0f)
                cubicTo(rightStart - r * 0.15f, 0f, rightStart - r * 0.15f, h, rightStart + r * 0.45f, h)
                lineTo(w, h)
                close()
            }
            drawPath(leftPath, color = c)
            drawPath(rightPath, color = c)
        }
        Text(
            text = "Dolby Atmos",
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.2.sp,
            color = Color.White.copy(alpha = 0.88f),
            maxLines = 1,
        )
    }
}

@Composable
private fun AppleMusicLosslessBadge(onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 7.dp, vertical = 2.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.GraphicEq,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.84f),
            modifier = Modifier.size(11.dp),
        )
        Text(
            text = "无损",
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.84f),
            maxLines = 1,
        )
    }
}

@Composable
private fun AppleMusicQualityPill(label: String, onClick: (() -> Unit)? = null) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 7.dp, vertical = 2.5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.72f),
            maxLines = 1,
        )
    }
}

internal data class QuickMenuAction(
    val icon: ImageVector,
    val label: String,
    val active: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

@Composable
internal fun QuickActionGrid(
    actions: List<QuickMenuAction>,
    columns: Int = 3,
) {
    if (actions.isEmpty()) return
    val isPhone = LocalIsPhone.current
    val haptics = rememberWatchHaptics()
    val rows = remember(actions, columns) { actions.chunked(columns.coerceAtLeast(1)) }
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = if (isPhone) 4.dp else 2.dp),
        verticalArrangement = Arrangement.spacedBy(if (isPhone) 8.dp else 6.dp),
    ) {
        rows.forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (isPhone) 8.dp else 6.dp),
            ) {
                rowItems.forEach { item ->
                    val fill = optionFill(item.active)
                    val tint = if (item.active) Accent else Color.White.copy(alpha = if (item.enabled) 0.92f else 0.45f)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(if (isPhone) 18.dp else 20.dp))
                            .background(fill)
                            .clickable(enabled = item.enabled, role = Role.Button) {
                                haptics.tap()
                                item.onClick()
                            }
                            .padding(horizontal = if (isPhone) 8.dp else 4.dp, vertical = if (isPhone) 12.dp else 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (isPhone) 5.dp else 3.dp),
                    ) {
                        Icon(
                            item.icon,
                            contentDescription = item.label,
                            modifier = Modifier.size(if (isPhone) 22.dp else 19.dp),
                            tint = tint,
                        )
                        Text(
                            item.label,
                            fontSize = if (isPhone) 12.sp else 10.sp,
                            lineHeight = if (isPhone) 15.sp else 12.sp,
                            fontWeight = if (item.active) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (item.active) Accent else Foreground.copy(alpha = if (item.enabled) 0.92f else 0.5f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                repeat((columns - rowItems.size).coerceAtLeast(0)) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun CollapsibleMoreHeader(
    title: String,
    subtitle: String,
    expanded: Boolean,
    modifier: Modifier = Modifier,
    transformation: SurfaceTransformation? = null,
    onToggle: () -> Unit,
) {
    val isPhone = LocalIsPhone.current
    val reduced = LocalReducedMotion.current
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (reduced) snap() else spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "collapsible-arrow",
    )
    SurfaceButton(modifier.fillMaxWidth(), selected = false, click = onToggle, transformation = transformation) {
        Row(Modifier.heightIn(min = if (isPhone) 28.dp else 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(if (isPhone) 22.dp else 20.dp).graphicsLayer { rotationZ = arrowRotation },
                tint = Secondary,
            )
            Column(Modifier.weight(1f).padding(horizontal = if (isPhone) 12.dp else 10.dp)) {
                Text(
                    title,
                    fontSize = if (isPhone) 14.sp else 12.sp,
                    lineHeight = if (isPhone) 19.sp else 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Foreground.copy(alpha = 0.90f),
                )
                if (subtitle.isNotBlank() && !expanded) {
                    Text(
                        subtitle,
                        fontSize = if (isPhone) 12.sp else 10.sp,
                        lineHeight = if (isPhone) 16.sp else 13.sp,
                        color = Secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaybackOptionsPage(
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
        if (onDownloadCurrent != null && downloadStatus != null) {
            val (dlIcon, dlLabel, isDone, canTap) = when (downloadStatus) {
                is DownloadStatus.Downloaded -> Quad(Icons.Rounded.DownloadDone, "已下载", true, false)
                is DownloadStatus.Downloading -> Quad(Icons.Rounded.Downloading, "${(downloadStatus.progress * 100).toInt()}%", false, false)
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
                    title = "歌词海报与实况",
                    subtitle = "静态图 / 动态实况图 / MP4",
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
private fun LyricSourcePickerPage(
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

@Composable
private fun HomePager(title: String, artist: String, artwork: Bitmap?, playing: Boolean, position: State<Long>, duration: Long,
                     songs: List<Song>, loading: Boolean, error: String?, active: String?, granted: Boolean,
                     lyric: LyricsResult?, lyricLoading: Boolean, lyricSize: Int, lyricBlur: Boolean, radius: Int, strength: Int,
                     centered: Boolean, simplifyTraditional: Boolean, lyricOffset: Int, toggle: () -> Unit, previous: () -> Unit, next: () -> Unit,
                     seek: (Long) -> Unit, shuffle: Boolean, setShuffle: (Boolean) -> Unit,
                     remotePlayback: Boolean, remote: RemotePlayerState,
                     requestPermission: () -> Unit, reload: () -> Unit, play: (Song) -> Unit,
                     openCloud: () -> Unit, openSettings: () -> Unit, selectedPage: Int,
                     onSelectedPageChange: (Int) -> Unit, openVolume: () -> Unit, openProgress: () -> Unit,
                     volume: MusicVolume, controlsActive: Boolean, canSeek: Boolean, openOptions: () -> Unit,
                     openQualityPicker: (() -> Unit)? = null,
                     onToggleSource: () -> Unit,
                     onRetryLyrics: () -> Unit = {},
                     onAdjustSongLyricOffset: ((Int) -> Unit)? = null,
                     onToggleTranslation: (() -> Unit)? = null,
                     onToggleRomanization: (() -> Unit)? = null,
                     onResumeLastPlayback: ((com.cloudwrist.music.playback.LastPlaybackResume) -> Unit)? = null,
                     localSourceBadge: String? = null,
                     netEaseLoggedIn: Boolean = false,
                     playbackError: String? = null,
                     onDismissError: () -> Unit = {},
                     libraryNetEaseMode: Boolean = false,
                     netEasePanelContent: (@Composable (Boolean) -> Unit)? = null,
                     artworkKey: String = "",
                     openExternalSearch: () -> Unit = {},
                     openStats: () -> Unit = {},
                     openFavorites: () -> Unit = {},
                     onDeleteSongs: (List<Song>) -> Unit = {}) {
    val isPhone = LocalIsPhone.current
    val scope = rememberCoroutineScope()
    val reduced = LocalReducedMotion.current
    val currentOnPageChange by rememberUpdatedState(onSelectedPageChange)
    val pagerHaptics = rememberWatchHaptics()

    if (isPhone) {
        val foundationPager = rememberFoundationPagerState(initialPage = selectedPage.coerceIn(0, 2)) { 3 }
        LaunchedEffect(foundationPager) {
            snapshotFlow { foundationPager.settledPage }.distinctUntilChanged().collect { settled ->
                currentOnPageChange(settled)
            }
        }
        LaunchedEffect(selectedPage) {
            val target = selectedPage.coerceIn(0, 2)
            if (foundationPager.settledPage != target && !foundationPager.isScrollInProgress) {
                if (reduced) foundationPager.scrollToPage(target) else foundationPager.animateScrollToPage(target)
            }
        }
        var lastHapticPage by remember { mutableIntStateOf(foundationPager.currentPage) }
        var programmaticTarget by remember { mutableStateOf<Int?>(null) }
        LaunchedEffect(foundationPager.settledPage) {
            if (programmaticTarget != null && foundationPager.settledPage == programmaticTarget) {
                programmaticTarget = null
                lastHapticPage = foundationPager.settledPage
            }
        }
        LaunchedEffect(foundationPager.currentPage) {
            val cur = foundationPager.currentPage
            if (cur != lastHapticPage) {
                lastHapticPage = cur
                // Suppress intermediate page haptics during multi-page Dock jumps (0 -> 2 vibrates once!)
                if (programmaticTarget == null) {
                    pagerHaptics.step()
                }
            }
        }
        BackHandler(enabled = controlsActive && foundationPager.currentPage > 0) {
            scope.launch {
                val prev = (foundationPager.currentPage - 1).coerceAtLeast(0)
                if (reduced) foundationPager.scrollToPage(prev) else foundationPager.animateScrollToPage(prev)
            }
        }

        val customization = LocalUiCustomization.current
        var lyricsImmersive by remember { mutableStateOf(false) }
        LaunchedEffect(foundationPager.currentPage) {
            if (foundationPager.currentPage != 2) lyricsImmersive = false
        }
        val showDock = !(foundationPager.currentPage == 2 && lyricsImmersive)
        val useGlassDock = !reduced && customization.dockStyle != DockStyle.SOLID_M3E
        val dockBackdrop = if (useGlassDock) rememberLayerBackdrop() else null
        CompositionLocalProvider(LocalPhoneBottomBarInset provides 86.dp) {
            Box(Modifier.fillMaxSize()) {
                // Full-bleed rectangular FoundationHorizontalPager — zero circular watch mask!
                FoundationHorizontalPager(
                    state = foundationPager,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (dockBackdrop != null) Modifier.layerBackdrop(dockBackdrop) else Modifier),
                    beyondViewportPageCount = 1,
                ) { panel ->
                    when (panel) {
                        0 -> {
                            val libraryVisible = controlsActive && foundationPager.currentPage == 0 && !foundationPager.isScrollInProgress
                            AnimatedContent(
                                targetState = libraryNetEaseMode && netEasePanelContent != null,
                                transitionSpec = {
                                    if (reduced) {
                                        EnterTransition.None togetherWith ExitTransition.None
                                    } else {
                                        fadeIn(tween(180, easing = FastOutSlowInEasing)) togetherWith
                                            fadeOut(tween(140, easing = FastOutSlowInEasing))
                                    }
                                },
                                label = "phone-library-source-switch",
                            ) { showNetEase ->
                                if (showNetEase && netEasePanelContent != null) {
                                    netEasePanelContent(libraryVisible)
                                } else {
                                    HomeLibraryPanel(
                                        songs, loading, error, active, playing && libraryVisible, granted, openCloud, openSettings,
                                        reload, requestPermission, play, remotePlayback, remote, onToggleSource, netEaseLoggedIn,
                                        pageVisible = libraryVisible,
                                        openExternalSearch = openExternalSearch,
                                        openStats = openStats,
                                        openFavorites = openFavorites,
                                        onDeleteSongs = onDeleteSongs,
                                        onResumeLastPlayback = onResumeLastPlayback,
                                    )
                                }
                            }
                        }
                        1 -> PlayerPage(
                            title, artist, artwork, playing, position, duration, toggle, previous, next,
                            openVolume, openProgress, openOptions, controlsActive && foundationPager.currentPage == 1,
                            sourceBadge = if (remotePlayback) remote.source.shortName else localSourceBadge,
                            playbackError = if (remotePlayback) null else playbackError,
                            onDismissError = onDismissError,
                            seek = seek,
                            canSeek = canSeek,
                            artworkKey = artworkKey,
                            openQualityPicker = openQualityPicker,
                        )
                        else -> AppleLyricsPage(
                            title = title,
                            artist = artist,
                            artwork = artwork,
                            result = lyric,
                            loading = lyricLoading,
                            position = position,
                            duration = duration,
                            playing = playing,
                            fontSize = lyricSize,
                            blurLyrics = lyricBlur,
                            radius = radius,
                            strength = strength,
                            centered = centered,
                            simplifyTraditional = simplifyTraditional,
                            lyricOffset = lyricOffset,
                            seek = seek,
                            visible = controlsActive && (foundationPager.currentPage == 2 || foundationPager.targetPage == 2),
                            onRetry = onRetryLyrics,
                            onTogglePlay = toggle,
                            immersive = lyricsImmersive,
                            onImmersiveChange = { lyricsImmersive = it },
                            onAdjustLyricOffset = onAdjustSongLyricOffset,
                            onToggleTranslation = onToggleTranslation,
                            onToggleRomanization = onToggleRomanization,
                        )
                    }
                }
                // Floating Apple Glass / Frosted / M3E Dock (auto-hides smoothly in Lyrics Immersive Mode)
                AnimatedVisibility(
                    visible = showDock,
                    enter = fadeIn(tween(220)) + slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it / 2 },
                    exit = fadeOut(tween(220)) + slideOutVertically(tween(280, easing = FastOutSlowInEasing)) { it / 2 },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 14.dp, start = 20.dp, end = 20.dp),
                ) {
                    PhoneBottomNavBar(
                        selectedPage = foundationPager.currentPage,
                        onSelectPage = { target ->
                            if (target != foundationPager.currentPage) {
                                programmaticTarget = target
                                pagerHaptics.tap()
                            }
                            scope.launch {
                                if (reduced) foundationPager.scrollToPage(target) else foundationPager.animateScrollToPage(target)
                            }
                        },
                        backdrop = dockBackdrop,
                        style = customization.dockStyle,
                        opacityPercent = customization.dockOpacity,
                        reducedMotion = reduced,
                    )
                }
            }
        }
        return
    }

    val pagerState = rememberPagerState(initialPage = selectedPage.coerceIn(0, 2)) { 3 }
    var lastReportedPage by remember { mutableIntStateOf(selectedPage.coerceIn(0, 2)) }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.distinctUntilChanged().collect { page ->
            lastReportedPage = page
            currentOnPageChange(page)
        }
    }
    LaunchedEffect(selectedPage) {
        val target = selectedPage.coerceIn(0, 2)
        // Only animate when selectedPage was explicitly changed externally (never fight user swipes or source toggles!)
        if (target != lastReportedPage && target != pagerState.currentPage && !pagerState.isScrollInProgress) {
            lastReportedPage = target
            if (reduced) pagerState.scrollToPage(target) else pagerState.animateScrollToPage(target)
        }
    }

    var lastHapticPage by remember { mutableIntStateOf(pagerState.currentPage) }
    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage != lastHapticPage) {
            lastHapticPage = pagerState.currentPage
            pagerHaptics.step()
        }
    }

    BackHandler(enabled = controlsActive && pagerState.currentPage > 0) {
        scope.launch {
            val prev = (pagerState.currentPage - 1).coerceAtLeast(0)
            lastReportedPage = prev
            currentOnPageChange(prev)
            if (reduced) pagerState.scrollToPage(prev) else pagerState.animateScrollToPage(prev)
        }
    }

    val snapFling = PagerDefaults.snapFlingBehavior(
        state = pagerState,
        maxFlingPages = 1,
        snapPositionalThreshold = 0.26f,
        snapAnimationSpec = if (reduced) snap() else spring(dampingRatio = 0.86f, stiffness = 420f),
    )

    HorizontalPagerScaffold(
        pagerState = pagerState,
        pageIndicator = {
            HorizontalPageIndicator(
                pagerState = pagerState,
                selectedColor = MaterialTheme.colorScheme.primary,
                unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f),
                backgroundColor = Color.Transparent,
            )
        },
    ) {
        HorizontalPager(
            state = pagerState,
            flingBehavior = snapFling,
            beyondViewportPageCount = 1,
            rotaryScrollableBehavior = null,
        ) { panel ->
            AnimatedPage(
                pageIndex = panel,
                pagerState = pagerState,
                contentScrimColor = Color.Transparent,
            ) {
                when (panel) {
                    0 -> {
                        val libraryVisible = controlsActive && pagerState.currentPage == 0 && !pagerState.isScrollInProgress
                        AnimatedContent(
                            targetState = libraryNetEaseMode && netEasePanelContent != null,
                            transitionSpec = {
                                if (reduced) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    (fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                                        scaleIn(tween(220, easing = FastOutSlowInEasing), initialScale = 0.96f)) togetherWith
                                        (fadeOut(tween(150, easing = FastOutSlowInEasing)) +
                                            scaleOut(tween(170, easing = FastOutSlowInEasing), targetScale = 0.96f))
                                }
                            },
                            label = "library-source-switch",
                        ) { showNetEase ->
                            if (showNetEase && netEasePanelContent != null) {
                                netEasePanelContent(libraryVisible)
                            } else {
                                HomeLibraryPanel(
                                    songs, loading, error, active, playing && libraryVisible, granted, openCloud, openSettings,
                                    reload, requestPermission, play, remotePlayback, remote, onToggleSource, netEaseLoggedIn,
                                    pageVisible = libraryVisible,
                                    openExternalSearch = openExternalSearch,
                                    openStats = openStats,
                                    openFavorites = openFavorites,
                                    onDeleteSongs = onDeleteSongs,
                                    onResumeLastPlayback = onResumeLastPlayback,
                                )
                            }
                        }
                    }
                    1 -> PlayerPage(
                        title, artist, artwork, playing, position, duration, toggle, previous, next,
                        openVolume, openProgress, openOptions, controlsActive && pagerState.currentPage == 1,
                        sourceBadge = if (remotePlayback) remote.source.shortName else localSourceBadge,
                        playbackError = if (remotePlayback) null else playbackError,
                        onDismissError = onDismissError,
                        seek = seek,
                        canSeek = canSeek,
                    )
                    else -> AppleLyricsPage(
                        title = title,
                        artist = artist,
                        artwork = artwork,
                        result = lyric,
                        loading = lyricLoading,
                        position = position,
                        duration = duration,
                        playing = playing,
                        fontSize = lyricSize,
                        blurLyrics = lyricBlur,
                        radius = radius,
                        strength = strength,
                        centered = centered,
                        simplifyTraditional = simplifyTraditional,
                        lyricOffset = lyricOffset,
                        seek = seek,
                        visible = controlsActive && (pagerState.currentPage == 2 || pagerState.targetPage == 2),
                        onRetry = onRetryLyrics,
                        onAdjustLyricOffset = onAdjustSongLyricOffset,
                        onToggleTranslation = onToggleTranslation,
                        onToggleRomanization = onToggleRomanization,
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneBottomNavBar(
    selectedPage: Int,
    onSelectPage: (Int) -> Unit,
    backdrop: com.kyant.backdrop.Backdrop?,
    style: DockStyle,
    opacityPercent: Int,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberWatchHaptics()
    val items = remember {
        listOf(
            Triple(0, Icons.Rounded.LibraryMusic, "资料库"),
            Triple(1, Icons.Rounded.PlayCircle, "播放"),
            Triple(2, Icons.Rounded.Lyrics, "歌词"),
        )
    }
    val effectiveStyle = if (reducedMotion || backdrop == null) DockStyle.SOLID_M3E else style

    // Track committed target locally so releasing a drag NEVER snaps back to old selectedPage for 1 frame!
    var committedTab by remember { mutableIntStateOf(selectedPage) }
    var awaitingPagerSync by remember { mutableStateOf<Int?>(null) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var lastDragTab by remember { mutableIntStateOf(selectedPage) }
    val isDragging = dragFraction != null

    LaunchedEffect(selectedPage, isDragging) {
        if (isDragging) return@LaunchedEffect
        val pending = awaitingPagerSync
        if (pending == null || selectedPage == pending) {
            committedTab = selectedPage
            awaitingPagerSync = null
        }
    }

    // iOS 26/27 Liquid Glass droplet motion physics (Kyant0/AndroidLiquidGlass + shayann07/liquidglass):
    // Underdamped liquid spring for position + velocity-driven conservation-of-volume gel stretch & squash
    // + proud-edge lift during drag/flight, settling with a silky 1-cycle droplet wobble.
    var rawDragVelocity by remember { mutableFloatStateOf(0f) }
    val animatedFraction by animateFloatAsState(
        targetValue = (dragFraction ?: committedTab.toFloat()).coerceIn(0f, (items.size - 1).toFloat()),
        animationSpec = when {
            reducedMotion -> snap()
            isDragging -> spring(dampingRatio = 0.88f, stiffness = 1_400f)
            else -> spring(dampingRatio = 0.58f, stiffness = 320f)
        },
        label = "dock-bubble-fraction",
    )

    // Estimate flight energy without mutating state in SideEffect (eliminates double-recomposition cascade!)
    val flightGap = (dragFraction ?: committedTab.toFloat()) - animatedFraction
    val flightDelta = flightGap * 0.25f
    val targetMotionSpeed = if (reducedMotion) 0f else {
        val dragSpeed = kotlin.math.abs(rawDragVelocity)
        val springSpeed = (kotlin.math.abs(flightGap) * 1.4f).coerceAtMost(1.2f)
        maxOf(dragSpeed, springSpeed).coerceIn(0f, 1.35f)
    }
    val smoothMotionSpeed by animateFloatAsState(
        targetValue = targetMotionSpeed,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.54f, stiffness = 360f),
        label = "dock-gel-speed",
    )
    val smoothLift by animateFloatAsState(
        targetValue = if (isDragging && !reducedMotion) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.52f, stiffness = 340f),
        label = "dock-gel-lift",
    )
    val smoothSheen by animateFloatAsState(
        targetValue = if (reducedMotion) 0f else {
            val dir = if (isDragging) rawDragVelocity else flightDelta * 22f
            dir.coerceIn(-1f, 1f)
        },
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.64f, stiffness = 380f),
        label = "dock-gel-sheen",
    )
    val motionEnergy = maxOf(smoothLift * 0.85f, (smoothMotionSpeed * 0.85f).coerceAtMost(1f)).coerceIn(0f, 1f)
    // Conservation-of-volume liquid gel deformation: stretches along motion X while squashing Y,
    // multiplied by proud-edge vertical lift when finger presses/drags the droplet.
    val stretchX = 1f + (smoothMotionSpeed * 0.16f).coerceAtMost(0.22f)
    val squashY = 1f / kotlin.math.sqrt(stretchX)
    val bubbleScaleX = (1f + 0.08f * smoothLift) * stretchX
    val bubbleScaleY = (1f + 0.14f * smoothLift) * squashY

    val currentSelected by rememberUpdatedState(selectedPage)
    val currentOnSelect by rememberUpdatedState(onSelectPage)

    BoxWithConstraints(
        modifier = modifier
            .widthIn(max = 316.dp)
            .fillMaxWidth()
            .height(62.dp)
            .phoneDockSurface(
                backdrop = backdrop,
                shape = CircleShape,
                style = style,
                opacityPercent = opacityPercent,
                reducedMotion = reducedMotion,
                tonalBase = MaterialTheme.colorScheme.surfaceContainerHigh,
            )
            .pointerInput(items.size) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val tabW = (size.width / items.size.toFloat()).coerceAtLeast(1f)
                        val frac = ((offset.x / tabW) - 0.5f).coerceIn(0f, (items.size - 1).toFloat())
                        dragFraction = frac
                        rawDragVelocity = 0f
                        lastDragTab = frac.roundToInt().coerceIn(0, items.lastIndex)
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val tabW = (size.width / items.size.toFloat()).coerceAtLeast(1f)
                        val frac = ((change.position.x / tabW) - 0.5f).coerceIn(0f, (items.size - 1).toFloat())
                        dragFraction = frac
                        rawDragVelocity = (dragAmount / (tabW * 0.18f)).coerceIn(-1.35f, 1.35f)
                        val hovered = frac.roundToInt().coerceIn(0, items.lastIndex)
                        if (hovered != lastDragTab) {
                            lastDragTab = hovered
                            haptics.step()
                        }
                    },
                    onDragEnd = {
                        val target = (dragFraction ?: committedTab.toFloat()).roundToInt().coerceIn(0, items.lastIndex)
                        committedTab = target
                        awaitingPagerSync = if (target != currentSelected) target else null
                        dragFraction = null
                        rawDragVelocity = 0f
                        if (target != currentSelected) {
                            currentOnSelect(target)
                        }
                    },
                    onDragCancel = {
                        dragFraction = null
                        rawDragVelocity = 0f
                    },
                )
            }
            .padding(5.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val tabWidth = maxWidth / items.size
        val tabWidthPx = with(androidx.compose.ui.platform.LocalDensity.current) { tabWidth.toPx() }
        val activeVisualIndex = animatedFraction.roundToInt().coerceIn(0, items.lastIndex)

        // Liquid glass droplet strictly BEHIND the crisp icons & labels (zero icon distortion & zero relayout!)
        Box(
            modifier = Modifier
                .width(tabWidth)
                .fillMaxHeight()
                .graphicsLayer {
                    clip = false
                    translationX = tabWidthPx * animatedFraction
                    scaleX = bubbleScaleX
                    scaleY = bubbleScaleY
                }
                .phoneDockSelectionBubble(
                    backdrop = backdrop,
                    shape = CircleShape,
                    style = style,
                    dragging = isDragging,
                    reducedMotion = reducedMotion,
                    primaryContainer = MaterialTheme.colorScheme.primaryContainer,
                    motionEnergy = motionEnergy,
                    sheenShift = smoothSheen,
                ),
        )

        // Foreground icons & labels ALWAYS on top, 100% razor-sharp & unaffected by backdrop refraction
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for ((index, icon, label) in items) {
                val selected = activeVisualIndex == index
                val iconTint by animateColorAsState(
                    targetValue = when {
                        selected && effectiveStyle == DockStyle.SOLID_M3E -> MaterialTheme.colorScheme.onPrimaryContainer
                        selected -> Accent
                        else -> Color.White.copy(alpha = 0.76f)
                    },
                    animationSpec = if (reducedMotion) snap() else tween(140),
                    label = "dock-icon-$index",
                )
                val labelColor by animateColorAsState(
                    targetValue = when {
                        selected && effectiveStyle == DockStyle.SOLID_M3E -> MaterialTheme.colorScheme.onPrimaryContainer
                        selected -> Color.White
                        else -> Color.White.copy(alpha = 0.72f)
                    },
                    animationSpec = if (reducedMotion) snap() else tween(140),
                    label = "dock-label-$index",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab,
                        ) {
                            committedTab = index
                            awaitingPagerSync = if (index != currentSelected) index else null
                            currentOnSelect(index)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(icon, label, Modifier.size(21.dp), tint = iconTint)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        label,
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = labelColor,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun PhoneSourceSegmentedBar(
    isNetEase: Boolean,
    onSelectLocal: () -> Unit,
    onSelectNetEase: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberWatchHaptics()
    val reduced = LocalReducedMotion.current
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f))
            .padding(4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val segWidth = maxWidth / 2
        val offset by animateDpAsState(
            targetValue = if (isNetEase) segWidth else 0.dp,
            animationSpec = if (reduced) snap() else spring(dampingRatio = 0.74f, stiffness = 420f),
            label = "source-seg-offset",
        )
        Box(
            modifier = Modifier
                .offset(x = offset)
                .width(segWidth)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
        )
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .clickable(role = Role.Tab) {
                        if (isNetEase) {
                            haptics.tap()
                            onSelectLocal()
                        }
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val fg = if (!isNetEase) MaterialTheme.colorScheme.onPrimaryContainer else Secondary
                Icon(Icons.Rounded.LibraryMusic, null, Modifier.size(17.dp), tint = fg)
                Spacer(Modifier.width(6.dp))
                Text("本地音乐", fontSize = 13.sp, fontWeight = if (!isNetEase) FontWeight.Bold else FontWeight.Medium, color = fg)
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .clickable(role = Role.Tab) {
                        if (!isNetEase) {
                            haptics.tap()
                            onSelectNetEase()
                        }
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val fg = if (isNetEase) MaterialTheme.colorScheme.onPrimaryContainer else Secondary
                Icon(Icons.Rounded.Cloud, null, Modifier.size(17.dp), tint = fg)
                Spacer(Modifier.width(6.dp))
                Text("网易云音乐", fontSize = 13.sp, fontWeight = if (isNetEase) FontWeight.Bold else FontWeight.Medium, color = fg)
            }
        }
    }
}

@Composable
internal fun SourceModeTogglePill(
    isNetEase: Boolean,
    label: String,
    subtitle: String,
    liveDot: Boolean,
    modifier: Modifier = Modifier,
    transformation: SurfaceTransformation? = null,
    onClick: () -> Unit,
) {
    val haptics = rememberWatchHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduced = LocalReducedMotion.current
    val activePress = pressed && !reduced && LocalUiCustomization.current.animationsEnabled
    val corner by animateDpAsState(
        if (activePress) 14.dp else 26.dp,
        if (reduced) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "source-toggle-corner",
    )
    val scale by animateFloatAsState(
        if (activePress) 0.94f else 1f,
        if (reduced) snap() else spring(dampingRatio = 0.54f, stiffness = 560f),
        label = "source-toggle-scale",
    )
    val bg by animateColorAsState(
        if (isNetEase) MaterialTheme.colorScheme.primaryContainer else optionFill(selected = true),
        if (reduced) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "source-toggle-bg",
    )
    val fg by animateColorAsState(
        if (isNetEase) MaterialTheme.colorScheme.onPrimaryContainer else Foreground,
        if (reduced) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "source-toggle-fg",
    )
    val isPhone = LocalIsPhone.current
    if (isPhone) {
        val cardShape = RoundedCornerShape(22.dp)
        Row(
            modifier = modifier
                .heightIn(min = 60.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(cardShape)
                .background(bg)
                .clickable(
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    role = Role.Button,
                ) {
                    haptics.tap()
                    onClick()
                }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (isNetEase) Icons.Rounded.Cloud else Icons.Rounded.LibraryMusic,
                null,
                Modifier.size(22.dp),
                tint = if (isNetEase) fg else Accent,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
                    if (liveDot) {
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.size(6.dp).clip(CircleShape).background(if (isNetEase) fg else Accent))
                    }
                }
                Text(subtitle, fontSize = 12.sp, lineHeight = 16.sp, color = fg.copy(alpha = 0.74f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Rounded.SwapHoriz, "切换音源", Modifier.size(20.dp), tint = fg.copy(alpha = 0.85f))
        }
        return
    }
    FilledTonalButton(
        onClick = {
            haptics.tap()
            onClick()
        },
        modifier = modifier
            .heightIn(min = 50.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale },
        shape = RoundedCornerShape(corner),
        interactionSource = interaction,
        transformation = transformation,
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = bg, contentColor = fg),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Icon(
            if (isNetEase) Icons.Rounded.Cloud else Icons.Rounded.LibraryMusic,
            null,
            Modifier.size(19.dp),
            tint = if (isNetEase) fg else Accent,
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
                if (liveDot) {
                    Spacer(Modifier.width(5.dp))
                    Box(Modifier.size(5.dp).clip(CircleShape).background(if (isNetEase) fg else Accent))
                }
            }
            Text(subtitle, fontSize = 9.sp, lineHeight = 12.sp, color = fg.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.SwapHoriz, "切换音源", Modifier.size(18.dp), tint = fg.copy(alpha = 0.85f))
    }
}

@Composable
private fun LibraryActionPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val haptics = rememberWatchHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduced = LocalReducedMotion.current
    val activePress = pressed && !reduced && LocalUiCustomization.current.animationsEnabled
    val scale by animateFloatAsState(
        if (activePress) 0.92f else 1f,
        if (reduced) snap() else spring(dampingRatio = 0.54f, stiffness = 560f),
        label = "lib-action-scale",
    )
    val corner by animateDpAsState(
        if (activePress) 13.dp else 22.dp,
        if (reduced) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "lib-action-corner",
    )
    val bg by animateColorAsState(
        if (active) MaterialTheme.colorScheme.primaryContainer else optionFill(false),
        if (reduced) snap() else tween(180, easing = FastOutSlowInEasing),
        label = "lib-action-bg",
    )
    val fg by animateColorAsState(
        if (active) MaterialTheme.colorScheme.onPrimaryContainer else Foreground,
        if (reduced) snap() else tween(180, easing = FastOutSlowInEasing),
        label = "lib-action-fg",
    )
    val isPhone = LocalIsPhone.current
    if (isPhone) {
        Row(
            modifier = modifier
                .height(46.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(RoundedCornerShape(18.dp))
                .background(bg)
                .clickable(
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    role = Role.Button,
                ) {
                    haptics.tap()
                    onClick()
                }
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, Modifier.size(19.dp), tint = if (active) fg else Accent)
            Spacer(Modifier.width(7.dp))
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1)
        }
        return
    }
    FilledTonalButton(
        onClick = {
            haptics.tap()
            onClick()
        },
        modifier = modifier.height(42.dp).graphicsLayer { scaleX = scale; scaleY = scale },
        shape = RoundedCornerShape(corner),
        interactionSource = interaction,
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = bg, contentColor = fg),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
    ) {
        Icon(icon, null, Modifier.size(17.dp), tint = if (active) fg else Accent)
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun HomeLibraryPanel(songs: List<Song>, loading: Boolean, error: String?, active: String?, isPlaying: Boolean, granted: Boolean,
                             openCloud: () -> Unit, openSettings: () -> Unit,
                             reload: () -> Unit, permission: () -> Unit, play: (Song) -> Unit, remotePlayback: Boolean,
                             remote: RemotePlayerState, onToggleSource: () -> Unit, netEaseLoggedIn: Boolean,
                             pageVisible: Boolean = true,
                             openExternalSearch: () -> Unit = {},
                             openStats: () -> Unit = {},
                             openFavorites: () -> Unit = {},
                             onDeleteSongs: (List<Song>) -> Unit = {},
                             onResumeLastPlayback: ((com.cloudwrist.music.playback.LastPlaybackResume) -> Unit)? = null) {
    val cloud = remotePlayback
    val queue = remote.queue
    val androidContext = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchFocusRequestNonce by remember { mutableIntStateOf(0) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedSongIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    val duplicateSongs = remember(songs) { LocalMusicRepository.findDuplicateSongs(songs) }
    LaunchedEffect(songs) {
        if (selectionMode) {
            val validIds = songs.mapTo(HashSet()) { it.id }
            selectedSongIds = selectedSongIds.intersect(validIds)
            if (selectedSongIds.isEmpty()) selectionMode = false
        }
    }
    LaunchedEffect(pageVisible) {
        if (!pageVisible) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            if (query.isBlank()) searching = false
        }
    }
    LaunchedEffect(cloud, remote.source) { if (cloud) CloudSessionBridge.refresh(androidContext) }
    val libPrefs = remember(androidContext) { androidContext.getSharedPreferences("local_library_prefs", Context.MODE_PRIVATE) }
    var hideShortAudio by remember { mutableStateOf(libPrefs.getBoolean("hide_short_audio", false)) }
    val visibleLocalSongs = remember(songs, hideShortAudio) { filterShortLocalSongs(songs, hideShortAudio) }
    val filtered = remember(visibleLocalSongs, query) { visibleLocalSongs.filter { query.isBlank() || it.title.contains(query, true) || it.artist.contains(query, true) } }
    var groupTab by rememberSaveable { mutableStateOf(LocalLibraryGroupTab.ALL) }
    var selectedGroupName by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = !cloud && selectedGroupName != null) { selectedGroupName = null }
    val localGroups = remember(visibleLocalSongs, groupTab) { buildLocalSongGroups(visibleLocalSongs, groupTab) }
    val groupedFiltered = remember(filtered, groupTab, selectedGroupName, localGroups) {
        if (groupTab == LocalLibraryGroupTab.ALL || selectedGroupName == null) filtered
        else localGroups.firstOrNull { it.title == selectedGroupName }?.songs ?: filtered
    }
    val headerTitle = if (cloud) remote.source.displayName else "资料库"
    val countText = if (cloud) "${remote.queue.size} 首队列" else "${songs.size} 首曲目"

    val emptyEdgeButton: (@Composable BoxScope.() -> Unit)? = when {
        !cloud && !granted && songs.isEmpty() -> {
            {
                EdgeButton(onClick = permission) {
                    Text("授权读取", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        !cloud && granted && !loading && songs.isEmpty() -> {
            {
                EdgeButton(onClick = onToggleSource) {
                    Text("去网易云", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        else -> null
    }
    val isPhone = LocalIsPhone.current
    val savedResume = remember(active, cloud) {
        if (!cloud && active == null) com.cloudwrist.music.playback.PlaybackResumeStore.load(androidContext) else null
    }
    WatchList(compact = !isPhone, edgeButton = emptyEdgeButton, scrollToTopKey = searchFocusRequestNonce, scrollToItemIndex = if (isPhone) 0 else 4, rotaryActive = pageVisible && !searching) { spec ->
        if (isPhone) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(
                            headerTitle,
                            fontSize = 26.sp,
                            lineHeight = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                        )
                        Text(
                            countText,
                            fontSize = 12.sp,
                            color = Secondary,
                            maxLines = 1,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(
                                    if (searching) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
                                )
                                .clickable(role = Role.Button) {
                                    val next = !searching
                                    searching = next
                                    if (next) {
                                        searchFocusRequestNonce++
                                    } else {
                                        query = ""
                                        focusManager.clearFocus(force = true)
                                        keyboardController?.hide()
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (searching) Icons.Rounded.Close else Icons.Rounded.Search,
                                if (searching) "关闭搜索" else "搜索",
                                Modifier.size(20.dp),
                                tint = if (searching) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f))
                                .clickable(role = Role.Button, onClick = openSettings),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Settings, "设置", Modifier.size(20.dp), tint = Color.White)
                        }
                    }
                }
            }
            item {
                PhoneSourceSegmentedBar(
                    isNetEase = cloud,
                    onSelectLocal = { if (cloud) onToggleSource() },
                    onSelectNetEase = { if (!cloud) onToggleSource() },
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LibraryActionPill(
                        icon = Icons.Rounded.Bookmarks,
                        label = "聚合收藏",
                        active = false,
                        modifier = Modifier.weight(1f),
                        onClick = openFavorites,
                    )
                    LibraryActionPill(
                        icon = Icons.Rounded.TravelExplore,
                        label = "全网搜歌",
                        active = false,
                        modifier = Modifier.weight(1f),
                        onClick = openExternalSearch,
                    )
                    LibraryActionPill(
                        icon = Icons.Rounded.BarChart,
                        label = "听歌统计",
                        active = false,
                        modifier = Modifier.weight(1f),
                        onClick = openStats,
                    )
                }
            }
        } else {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    WatchPageHeader(headerTitle, SurfaceTransformation(spec))
                    Text(
                        countText,
                        fontSize = 10.sp,
                        color = Secondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
            }
            item {
                SourceModeTogglePill(
                    isNetEase = cloud,
                    label = if (cloud) "网易云 · 联动" else "本地音乐",
                    subtitle = if (cloud) "点击切到本地音乐" else "点击切到网易云音乐",
                    liveDot = netEaseLoggedIn || RemoteSource.NETEASE in remote.availableSources,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    onClick = onToggleSource,
                )
            }
            // Clean Watch action bar: strictly max 2 buttons per row so text is never clipped
            item {
                var showMoreLibTools by remember { mutableStateOf(false) }
                val reducedLib = LocalReducedMotion.current
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LibraryActionPill(
                            icon = if (searching) Icons.Rounded.Close else Icons.Rounded.Search,
                            label = if (searching) "关闭" else "搜索",
                            active = searching,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val next = !searching
                                searching = next
                                if (next) {
                                    searchFocusRequestNonce++
                                } else {
                                    query = ""
                                    focusManager.clearFocus(force = true)
                                    keyboardController?.hide()
                                }
                            },
                        )
                        LibraryActionPill(
                            icon = Icons.Rounded.Settings,
                            label = "设置",
                            active = false,
                            modifier = Modifier.weight(1f),
                            onClick = openSettings,
                        )
                    }
                    LibraryActionPill(
                        icon = if (showMoreLibTools) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        label = if (showMoreLibTools) "收起工具" else "更多工具",
                        active = showMoreLibTools,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { showMoreLibTools = !showMoreLibTools },
                    )
                    AnimatedVisibility(
                        visible = showMoreLibTools,
                        enter = fadeIn(tween(if (reducedLib) 0 else 200)) +
                            expandVertically(if (reducedLib) snap() else spring(dampingRatio = 0.86f, stiffness = 360f)),
                        exit = fadeOut(tween(if (reducedLib) 0 else 160)) +
                            shrinkVertically(if (reducedLib) snap() else spring(dampingRatio = 0.90f, stiffness = 400f)),
                    ) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LibraryActionPill(
                                    icon = Icons.Rounded.Bookmarks,
                                    label = "聚合收藏",
                                    active = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = openFavorites,
                                )
                                LibraryActionPill(
                                    icon = Icons.Rounded.TravelExplore,
                                    label = "全网搜歌",
                                    active = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = openExternalSearch,
                                )
                            }
                            LibraryActionPill(
                                icon = Icons.Rounded.BarChart,
                                label = "听歌统计",
                                active = false,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = openStats,
                            )
                        }
                    }
                }
            }
        }
        // Cross-restart breakpoint resume pill when nothing is actively playing
        if (savedResume != null && onResumeLastPlayback != null) {
            item(key = "resume-last-playback") {
                val mins = (savedResume.positionMs / 60_000L).toInt()
                val secs = ((savedResume.positionMs / 1_000L) % 60L).toInt()
                val timeTag = if (savedResume.positionMs >= 1_000L) " (%02d:%02d)".format(mins, secs) else ""
                LibraryActionPill(
                    icon = Icons.Rounded.PlayArrow,
                    label = "继续：${savedResume.title}$timeTag",
                    active = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onResumeLastPlayback(savedResume) },
                )
            }
        }
        // Full-width expandable search bar right below when searching is active
        item {
            val reduced = LocalReducedMotion.current
            val searchFocus = remember { FocusRequester() }
            LaunchedEffect(searchFocusRequestNonce) {
                if (searchFocusRequestNonce > 0 && searching && pageVisible) {
                    delay(220)
                    if (searching && pageVisible) {
                        runCatching {
                            searchFocus.requestFocus()
                            keyboardController?.show()
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = searching,
                enter = fadeIn(tween(if (reduced) 0 else 200, easing = FastOutSlowInEasing)) +
                    expandVertically(if (reduced) snap() else spring(dampingRatio = 0.86f, stiffness = 340f)),
                exit = fadeOut(tween(if (reduced) 0 else 160, easing = FastOutSlowInEasing)) +
                    shrinkVertically(if (reduced) snap() else spring(dampingRatio = 0.90f, stiffness = 380f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f))
                        .border(1.2.dp, Accent.copy(alpha = 0.65f), RoundedCornerShape(22.dp))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(16.dp), tint = Accent)
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.weight(1f)) {
                        if (pageVisible) {
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                                textStyle = androidx.compose.ui.text.TextStyle(color = Foreground, fontSize = 13.sp),
                                singleLine = true,
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = {
                                    focusManager.clearFocus(force = true)
                                    keyboardController?.hide()
                                }),
                                cursorBrush = SolidColor(Accent),
                                decorationBox = { field ->
                                    if (query.isBlank()) Text("输入歌名或歌手", fontSize = 11.sp, color = Secondary)
                                    field()
                                },
                            )
                        } else {
                            Text(
                                query.ifBlank { "输入歌名或歌手" },
                                fontSize = if (query.isBlank()) 11.sp else 13.sp,
                                color = if (query.isBlank()) Secondary else Foreground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (query.isNotEmpty()) {
                        Box(
                            Modifier.size(24.dp).clip(CircleShape).clickable { query = "" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Clear, "清空", Modifier.size(14.dp), tint = Secondary)
                        }
                    }
                }
            }
        }
        if (!cloud && selectionMode) {
            item(key = "batch-delete-bar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable {
                                selectedSongIds = if (selectedSongIds.size == filtered.size) emptySet()
                                else filtered.mapTo(HashSet()) { it.id }
                            }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (selectedSongIds.size == filtered.size) "全不选" else "全选",
                            fontSize = if (isPhone) 12.sp else 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1.3f)
                            .clip(CircleShape)
                            .background(if (selectedSongIds.isNotEmpty()) MaterialTheme.colorScheme.error else Color.White.copy(alpha = 0.08f))
                            .clickable(enabled = selectedSongIds.isNotEmpty()) {
                                val targets = songs.filter { it.id in selectedSongIds }
                                selectionMode = false
                                selectedSongIds = emptySet()
                                onDeleteSongs(targets)
                            }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "删除(${selectedSongIds.size})",
                            fontSize = if (isPhone) 12.sp else 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(0.9f)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable {
                                selectionMode = false
                                selectedSongIds = emptySet()
                            }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("取消", fontSize = if (isPhone) 12.sp else 10.sp, color = Color.White)
                    }
                }
            }
        } else if (!cloud && duplicateSongs.isNotEmpty()) {
            item(key = "dedup-banner") {
                LibraryActionPill(
                    icon = Icons.Rounded.AutoFixHigh,
                    label = "一键去重（清理 ${duplicateSongs.size} 首重复）",
                    active = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onDeleteSongs(duplicateSongs) },
                )
            }
        }
        when {
            cloud -> {
                item {
                    MenuRow(Icons.Rounded.Refresh, "刷新播放列表", "", { CloudSessionBridge.refresh(androidContext) },
                        modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec))
                }
                if (queue.isEmpty()) item { Status(Icons.AutoMirrored.Rounded.QueueMusic, "暂无播放列表",
                    if (remote.connected) "${remote.source.displayName}未公开当前播放队列" else "请先在${remote.source.displayName}开始播放",
                    "打开${remote.source.shortName}", { openRemoteApp(androidContext, remote.source) }) }
                else {
                    if (!remote.canPlayQueue) item { Text("${remote.source.displayName}未提供队列切歌控制", fontSize = 11.sp, color = Secondary) }
                    val filteredQueue = queue.filter { query.isBlank() || it.title.contains(query, true) || it.artist.contains(query, true) }
                    if (filteredQueue.isEmpty()) item { Status(Icons.Rounded.SearchOff, "没有匹配歌曲", "") }
                    itemsIndexed(filteredQueue, key = { index, song -> "$index:${song.queueId}:${song.mediaId}" }) { _, song ->
                        val currentSong = remote.activeQueueId != -1L && song.queueId == remote.activeQueueId
                        SurfaceButton(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).transformedHeight(this, spec),
                            selected = currentSong,
                            click = { if (CloudSessionBridge.playQueue(song)) openCloud() },
                            enabled = remote.canPlayQueue,
                            songRow = true,
                            transformation = SurfaceTransformation(spec),
                        ) {
                            val cover = song.artwork ?: rememberArtwork(song.artworkUri, preferFastAlbumArt = true)
                            Cover(cover, Modifier.size(38.dp), song.title, song.artist)
                            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                                Text(song.title, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (song.artist.isNotBlank()) Text(song.artist, fontSize = 10.sp, color = Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (currentSong) NowPlayingEqualizer(playing = remote.playing, color = Accent)
                        }
                    }
                }
            }
            !granted && songs.isEmpty() -> item { Status(Icons.Rounded.LibraryMusic, "允许读取音乐", "读取手表本地与手表网易云下载曲目", "授权", permission) }
            error != null -> item { Status(Icons.Rounded.ErrorOutline, "读取失败", error, "重试", reload) }
            loading && songs.isEmpty() -> item { Status(Icons.Rounded.Refresh, "正在整理音乐", "") }
            filtered.isEmpty() -> item { Status(Icons.Rounded.MusicNote, "没有匹配歌曲", "可点击上方切换网易云下载") }
            else -> {
                if (!searching && !selectionMode && songs.isNotEmpty()) {
                    item(key = "local-group-tabs") {
                        LocalLibraryGroupTabRow(
                            selectedTab = groupTab,
                            selectedGroupName = selectedGroupName,
                            onSelectTab = { next ->
                                groupTab = next
                                selectedGroupName = null
                            },
                            onClearGroup = { selectedGroupName = null },
                            hideShortAudio = hideShortAudio,
                            onToggleHideShortAudio = {
                                val nextVal = !hideShortAudio
                                hideShortAudio = nextVal
                                libPrefs.edit().putBoolean("hide_short_audio", nextVal).apply()
                            },
                        )
                    }
                }
                if (groupTab != LocalLibraryGroupTab.ALL && selectedGroupName == null && !searching && !selectionMode) {
                    items(localGroups, key = { it.key }) { grp ->
                        SurfaceButton(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).transformedHeight(this, spec),
                            selected = false,
                            click = { selectedGroupName = grp.title },
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Icon(
                                imageVector = when (groupTab) {
                                    LocalLibraryGroupTab.ARTIST -> Icons.Rounded.Person
                                    LocalLibraryGroupTab.ALBUM -> Icons.Rounded.Album
                                    else -> Icons.Rounded.Folder
                                },
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = Accent,
                            )
                            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                Text(grp.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${grp.songs.size} 首歌曲", fontSize = 10.sp, color = Secondary, maxLines = 1)
                            }
                        }
                    }
                } else {
                    items(groupedFiltered, key = { it.id }) { song ->
                val isChecked = song.id in selectedSongIds
                SongRow(
                    song = song,
                    selected = if (selectionMode) isChecked else song.id.toString() == active,
                    isPlaying = !selectionMode && isPlaying,
                    selectionMode = selectionMode,
                    checked = isChecked,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    onLongPress = {
                        selectionMode = true
                        selectedSongIds = selectedSongIds + song.id
                    },
                ) {
                    if (selectionMode) {
                        selectedSongIds = if (isChecked) selectedSongIds - song.id else selectedSongIds + song.id
                        if (selectedSongIds.isEmpty()) selectionMode = false
                    } else {
                        play(song)
                    }
                }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongRow(song: Song, selected: Boolean, isPlaying: Boolean, modifier: Modifier = Modifier,
                    transformation: SurfaceTransformation? = null,
                    selectionMode: Boolean = false,
                    checked: Boolean = false,
                    onLongPress: (() -> Unit)? = null,
                    play: () -> Unit) {
    val haptics = rememberWatchHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduced = LocalReducedMotion.current
    val activePress = pressed && !reduced && LocalUiCustomization.current.animationsEnabled
    val pressSpring = if (reduced) snap<Float>() else spring(dampingRatio = 0.56f, stiffness = 560f)
    val scale = animateFloatAsState(if (activePress) 0.945f else 1f, pressSpring, label = "song-press")
    val baseFill = optionFill(selected)
    val targetFill = if (activePress) lerp(baseFill, MaterialTheme.colorScheme.primary, 0.16f) else baseFill
    val fillState = animateColorAsState(targetFill, if (reduced) snap() else tween(120), label = "song-selection")
    val infoKey = remember(song) { SongInfoMatch.key(song) }
    val cover = rememberArtwork(song.artworkUri, song.contentUri, informationKey = infoKey, preferFastAlbumArt = true)
    val isPhone = LocalIsPhone.current
    if (isPhone) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 66.dp)
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                .clip(RoundedCornerShape(20.dp))
                .drawBehind { drawRect(fillState.value) }
                .combinedClickable(
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = {
                        haptics.tap()
                        play()
                    },
                    onLongClick = onLongPress?.let { lp ->
                        {
                            haptics.step()
                            lp()
                        }
                    },
                )
                .padding(horizontal = 12.dp, vertical = 9.dp)
                .semantics { this.selected = selected },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) {
                Icon(
                    if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    null,
                    Modifier.size(22.dp),
                    tint = if (checked) Accent else Secondary,
                )
                Spacer(Modifier.width(10.dp))
            }
            Cover(cover, Modifier.size(46.dp), song.title, song.artist)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(song.title, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                    color = if (selected) Accent else Foreground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    val badge = song.origin.badge
                    if (badge != null) {
                        Box(
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        ) {
                            Text(badge, fontSize = 9.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1)
                        }
                    }
                    Text(song.artist, fontSize = 12.sp, lineHeight = 16.sp, color = Secondary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Box(Modifier.width(38.dp), contentAlignment = Alignment.CenterEnd) {
                if (selected) NowPlayingEqualizer(playing = isPlaying, color = Accent)
                else Text(clock(song.durationMs), fontSize = 11.sp, color = Secondary, maxLines = 1)
            }
        }
        return
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(SongCorner))
            .drawBehind { drawRect(fillState.value) }
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = {
                    haptics.tap()
                    play()
                },
                onLongClick = onLongPress?.let { lp ->
                    {
                        haptics.step()
                        lp()
                    }
                },
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectionMode) {
            Icon(
                if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                null,
                Modifier.size(18.dp),
                tint = if (checked) Accent else Secondary,
            )
            Spacer(Modifier.width(8.dp))
        } else {
            Cover(cover, Modifier.size(36.dp), song.title, song.artist)
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) Accent else Foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                song.artist,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                color = Secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected && !selectionMode) {
            Spacer(Modifier.width(4.dp))
            NowPlayingEqualizer(playing = isPlaying, color = Accent)
        }
    }
}

@Composable
private fun SectionTitle(label: String) {
    if (LocalIsPhone.current) {
        Text(
            label,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = Accent.copy(alpha = 0.90f),
            modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 10.dp, bottom = 2.dp),
        )
        return
    }
    ListSubHeader {
        Text(label, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, color = Secondary)
    }
}

@Composable
internal fun ToggleRow(title: String, subtitle: String, checked: Boolean,
                       modifier: Modifier = Modifier, transformation: SurfaceTransformation? = null,
                       click: () -> Unit) {
    val haptics = rememberWatchHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val customization = LocalUiCustomization.current
    val reduced = LocalReducedMotion.current
    val activePress = pressed && !reduced && customization.animationsEnabled
    val pressSpring = if (reduced) snap<Float>() else spring(dampingRatio = 0.56f, stiffness = 560f)
    val cornerSpring = if (reduced) snap<androidx.compose.ui.unit.Dp>() else spring(dampingRatio = 0.62f, stiffness = 520f)
    val scale = animateFloatAsState(if (activePress) 0.945f else 1f, pressSpring, label = "switch-press")
    val corner by animateDpAsState(if (activePress) OptionPressedCorner else OptionCorner, cornerSpring, label = "switch-shape")
    val isPhone = LocalIsPhone.current
    if (isPhone) {
        val trackColor by animateColorAsState(
            if (checked) Accent else Color.White.copy(alpha = 0.22f),
            if (reduced) snap() else tween(180),
            label = "phone-switch-track",
        )
        val thumbOffset by animateDpAsState(
            if (checked) 22.dp else 2.dp,
            if (reduced) snap() else spring(dampingRatio = 0.68f, stiffness = 480f),
            label = "phone-switch-thumb",
        )
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                .clip(RoundedCornerShape(22.dp))
                .background(optionFill(checked))
                .clickable(
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    role = Role.Switch,
                ) {
                    haptics.tap()
                    click()
                }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = Foreground)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, fontSize = 12.sp, lineHeight = 16.sp, color = Secondary, modifier = Modifier.padding(top = 2.dp))
                }
            }
            Box(
                modifier = Modifier
                    .width(48.dp)
                    .height(28.dp)
                    .clip(CircleShape)
                    .background(trackColor),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .offset(x = thumbOffset)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                )
            }
        }
        return
    }
    SwitchButton(
        checked = checked,
        onCheckedChange = {
            haptics.tap()
            click()
        },
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
        interactionSource = interaction,
        transformation = transformation,
        shape = RoundedCornerShape(corner), contentPadding = OptionPadding,
        colors = SwitchButtonDefaults.switchButtonColors(
            checkedContainerColor = optionFill(true), uncheckedContainerColor = optionFill(),
            checkedContentColor = Foreground, uncheckedContentColor = Foreground,
            checkedSecondaryContentColor = Secondary, uncheckedSecondaryContentColor = Secondary),
        label = { Text(title, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold) },
        secondaryLabel = if (subtitle.isBlank()) null else { { Text(subtitle, fontSize = 10.sp, lineHeight = 14.sp) } },
    )
}

private object PhoneFlatTransformationSpec : TransformationSpec {
    override fun getTransformedHeight(
        measuredHeight: Int,
        scrollProgress: TransformingLazyColumnItemScrollProgress,
    ): Int = measuredHeight

    override fun GraphicsLayerScope.applyContentTransformation(
        scrollProgress: TransformingLazyColumnItemScrollProgress,
    ) = Unit

    override fun GraphicsLayerScope.applyContainerTransformation(
        scrollProgress: TransformingLazyColumnItemScrollProgress,
    ) = Unit

    override fun TransformedContainerPainterScope.createTransformedContainerPainter(
        painter: Painter,
        shape: Shape,
        border: BorderStroke?,
    ): Painter = painter
}

@Composable
internal fun WatchList(
    compact: Boolean = false,
    edgeButton: (@Composable BoxScope.() -> Unit)? = null,
    scrollToTopKey: Int = 0,
    scrollToItemIndex: Int = 0,
    rotaryActive: Boolean = true,
    content: TransformingLazyColumnScope.(TransformationSpec) -> Unit,
) {
    val isPhone = LocalIsPhone.current
    val phoneBottomInset = LocalPhoneBottomBarInset.current
    // Preserve scroll position when returning from playlist/detail screens
    val state = rememberTransformingLazyColumnState()
    LaunchedEffect(scrollToTopKey, scrollToItemIndex) {
        if (scrollToTopKey > 0) {
            runCatching { state.animateScrollToItem(scrollToItemIndex.coerceAtLeast(0)) }
        }
    }
    val transformationSpec = if (isPhone) PhoneFlatTransformationSpec else rememberTransformationSpec()
    if (isPhone) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val bottomPad = phoneBottomInset + if (edgeButton != null) 76.dp else 20.dp
            TransformingLazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 560.dp),
                state = state,
                verticalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 9.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPad),
            ) {
                content(transformationSpec)
            }
            if (edgeButton != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = phoneBottomInset + 14.dp, start = 20.dp, end = 20.dp),
                    contentAlignment = Alignment.Center,
                    content = edgeButton,
                )
            }
        }
        return
    }
    val listBody: @Composable BoxScope.(PaddingValues) -> Unit = { scaffoldPadding ->
        val hPad = if (compact) 12.dp else 14.dp
        val mergedPadding = PaddingValues(
            start = hPad,
            end = hPad,
            top = scaffoldPadding.calculateTopPadding().coerceAtLeast(36.dp),
            bottom = scaffoldPadding.calculateBottomPadding().coerceAtLeast(if (edgeButton != null) 64.dp else 44.dp),
        )
        val rotaryFocus = remember { FocusRequester() }
        LaunchedEffect(rotaryActive) {
            if (rotaryActive) {
                withFrameNanos { }
                runCatching { rotaryFocus.requestFocus() }
            }
        }
        val isXiaomiWatch = LocalIsXiaomiWatch.current
        TransformingLazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .rotaryScrollable(
                    behavior = RotaryScrollableDefaults.behavior(state, hapticFeedbackEnabled = true),
                    focusRequester = rotaryFocus,
                ),
            state = state,
            verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 7.dp),
            contentPadding = mergedPadding,
        ) {
            content(transformationSpec)
        }
    }
    if (edgeButton != null) {
        ScreenScaffold(
            scrollState = state,
            edgeButton = edgeButton,
            scrollIndicator = { ScrollIndicator(state) },
            content = listBody,
        )
    } else {
        ScreenScaffold(
            scrollState = state,
            scrollIndicator = { ScrollIndicator(state) },
            content = listBody,
        )
    }
}

@Composable
internal fun WatchPageHeader(
    title: String,
    transformation: SurfaceTransformation? = null,
    action: (() -> Unit)? = null,
) {
    val isPhone = LocalIsPhone.current
    val phoneBack = LocalPhoneBack.current
    if (isPhone) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (phoneBack != null) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f))
                        .clickable(role = Role.Button, onClick = phoneBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", Modifier.size(20.dp), tint = Color.White)
                }
                Spacer(Modifier.width(12.dp))
            }
            Text(
                title,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = if (phoneBack == null) 4.dp else 0.dp),
            )
            if (action != null) {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f))
                        .clickable(role = Role.Button, onClick = action),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Refresh, "刷新", Modifier.size(19.dp), tint = Accent)
                }
            } else if (phoneBack != null) {
                Spacer(Modifier.width(48.dp))
            }
        }
        return
    }
    ListHeader(transformation = transformation) {
        if (action == null) {
            Text(
                title,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Accent,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    title,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Accent,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(role = Role.Button, onClick = action),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Refresh, "刷新", Modifier.size(16.dp), tint = Accent)
                }
            }
        }
    }
}

@Composable
internal fun MenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    click: () -> Unit,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    transformation: SurfaceTransformation? = null,
) {
    val duration = motionDuration(LocalUiCustomization.current.fadeDuration)
    val isPhone = LocalIsPhone.current
    SurfaceButton(modifier.fillMaxWidth(), selected, click, transformation = transformation) {
        Row(Modifier.heightIn(min = if (isPhone) 32.dp else 28.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(if (isPhone) 24.dp else 22.dp), tint = if (selected) Accent else Mint)
            Column(Modifier.weight(1f).padding(horizontal = if (isPhone) 12.dp else 10.dp)) {
                Text(
                    title,
                    fontSize = if (isPhone) 15.sp else 13.sp,
                    lineHeight = if (isPhone) 20.sp else 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        subtitle,
                        fontSize = if (isPhone) 12.sp else 10.sp,
                        lineHeight = if (isPhone) 16.sp else 14.sp,
                        color = Secondary,
                    )
                }
            }
            AnimatedContent(selected, transitionSpec = {
                (scaleIn(tween(duration), initialScale = 0.8f) + fadeIn(tween(duration))) togetherWith fadeOut(tween(duration))
            }, label = "menu-selection") { checked ->
                Icon(if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.ChevronRight,
                    if (checked) "已选择" else null, Modifier.size(18.dp), tint = if (checked) Accent else Secondary)
            }
        }
    }
}

@Composable
private fun CloudConnectionPage(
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
private fun SettingsRootPage(
    lyricsRepository: LyricsRepository,
    customization: UiCustomization,
    openSection: (SettingsSection) -> Unit,
    openSongInfo: () -> Unit,
    openStats: () -> Unit,
    openFavorites: () -> Unit,
    openFeedbackQr: () -> Unit,
    openCredits: () -> Unit,
    openDisclaimer: () -> Unit,
    openAbout: () -> Unit,
    resetDefaults: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var cacheCleared by remember { mutableStateOf(false) }
    var showMoreSettings by rememberSaveable { mutableStateOf(false) }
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
                SettingsSection.APPEARANCE -> "字体 · 背景 · 动效($motionLabel)"
                SettingsSection.LYRICS -> "字号 · 模糊 · 离线缓存"
                SettingsSection.DOWNLOAD -> customization.downloadQuality.label
                SettingsSection.DEVICE -> if (isPhone) "手机手表数据同步" else "数据同步 · OLED息屏 · 旋钮"
                SettingsSection.POWER -> customization.powerSavingMode.title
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
        item { SectionTitle("存储与关于") }
        item {
            val cacheSubtitle = when {
                cacheCleared -> "已清理封面与歌词缓存"
                cacheBytes >= 1_048_576L -> "%.1f MB · 封面与歌词".format(cacheBytes / 1_048_576.0)
                cacheBytes > 0L -> "${(cacheBytes / 1024L).coerceAtLeast(1L)} KB · 封面与歌词"
                else -> "暂无缓存"
            }
            MenuRow(
                icon = Icons.Rounded.CleaningServices,
                title = "清理缓存",
                subtitle = cacheSubtitle,
                click = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            ArtworkRepository.clearDiskCache(context)
                            lyricsRepository.clearCache()
                        }
                        cacheBytes = 0L
                        cacheCleared = true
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
                        title = "歌曲资料",
                        subtitle = "离线信息与封面匹配",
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
private fun SettingsSectionPage(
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
    var cacheUsage by remember { mutableStateOf(CacheUsageSnapshot()) }
    var cacheBusy by remember { mutableStateOf(false) }
    LaunchedEffect(section) {
        if (section == SettingsSection.DOWNLOAD) {
            MediaCacheManager.loadMaxCacheMb(ctx)
            cacheUsage = MediaCacheManager.computeUsage(ctx)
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
                    MenuRow(
                        icon = Icons.Rounded.CleaningServices,
                        title = if (cacheBusy) "正在清理缓存…" else "一键清理全部缓存",
                        subtitle = "音频 ${MediaCacheManager.formatSize(cacheUsage.audioBytes)} · 封面 ${MediaCacheManager.formatSize(cacheUsage.artworkBytes)} · 歌词 ${MediaCacheManager.formatSize(cacheUsage.lyricsBytes)}",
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
                            Icons.Rounded.HighQuality,
                            "强行刷新高清封面",
                            "清除低分辨率缓存并批量替换为 1024px 高清封面",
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
                item { SectionTitle("玻璃材质与半透明按钮") }
                items(DockStyle.entries, key = { it.name }) { style ->
                    MenuRow(
                        icon = when (style) {
                            DockStyle.LIQUID_GLASS -> Icons.Rounded.AutoAwesome
                            DockStyle.FROSTED -> Icons.Rounded.BlurOn
                            DockStyle.SOLID_M3E -> Icons.Rounded.RoundedCorner
                        },
                        title = style.title,
                        subtitle = if (reduced && style != DockStyle.SOLID_M3E) "省电模式下已自动切换为纯色质感" else style.subtitle,
                        click = { customize(customization.copy(dockStyle = style)) },
                        selected = customization.dockStyle == style,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
                if (isPhone || customization.dockStyle == DockStyle.FROSTED) {
                    item {
                        SliderAdjustmentRow(
                            title = "玻璃材质浓度",
                            valueLabel = "${customization.dockOpacity}%",
                            value = customization.dockOpacity,
                            range = 0..100,
                            step = 5,
                            onValueChange = { customize(customization.copy(dockOpacity = it)) },
                        )
                    }
                }
                item { SectionTitle("动效风格") }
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
                item { SectionTitle("排版与预览") }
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
                        val cacheScope = rememberCoroutineScope()
                        var prefetchJob by remember { mutableStateOf<Job?>(null) }
                        var prefetchRunning by remember { mutableStateOf(false) }
                        var doneCount by remember { mutableIntStateOf(0) }
                        var savedCount by remember { mutableIntStateOf(0) }
                        var skippedCount by remember { mutableIntStateOf(0) }
                        var totalCount by remember { mutableIntStateOf(0) }
                        var currentTitle by remember { mutableStateOf("") }
                        var cachedTotal by remember { mutableIntStateOf(0) }
                        LaunchedEffect(lyricsRepository, prefetchRunning) {
                            cachedTotal = withContext(Dispatchers.IO) { lyricsRepository.cachedCount() }
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (!prefetchRunning) {
                                MenuRow(
                                    icon = Icons.Rounded.CloudDownload,
                                    title = "批量预缓存本地歌词",
                                    subtitle = if (localSongs.isEmpty()) "暂无本地歌曲"
                                    else "已缓存 $cachedTotal 份 · 永久保存本地，播放秒开",
                                    click = {
                                        if (localSongs.isEmpty()) return@MenuRow
                                        prefetchRunning = true
                                        doneCount = 0
                                        savedCount = 0
                                        skippedCount = 0
                                        totalCount = localSongs.size
                                        currentTitle = ""
                                        prefetchJob = cacheScope.launch {
                                            try {
                                                for (song in localSongs) {
                                                    ensureActive()
                                                    currentTitle = song.title
                                                    val already = withContext(Dispatchers.IO) {
                                                        lyricsRepository.hasCachedLyrics(
                                                            song.title, song.artist, song.album, song.durationMs, song.cloudId,
                                                        )
                                                    }
                                                    if (already) {
                                                        skippedCount++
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
                                                        if (LyricTimeline.hasSyncedTimeline(fetched)) savedCount++
                                                        delay(360)
                                                    }
                                                    doneCount++
                                                }
                                            } finally {
                                                prefetchRunning = false
                                                currentTitle = ""
                                                cachedTotal = withContext(Dispatchers.IO) { lyricsRepository.cachedCount() }
                                            }
                                        }
                                    },
                                    modifier = Modifier.transformedHeight(this@item, spec),
                                    transformation = SurfaceTransformation(spec),
                                )
                            } else {
                                MenuRow(
                                    icon = Icons.Rounded.Stop,
                                    title = "取消歌词预缓存 ($doneCount/$totalCount)",
                                    subtitle = if (currentTitle.isNotBlank()) "正在获取：$currentTitle · 已存 $savedCount · 跳过 $skippedCount"
                                    else "已存 $savedCount · 跳过 $skippedCount",
                                    click = { prefetchJob?.cancel() },
                                    modifier = Modifier.transformedHeight(this@item, spec),
                                    transformation = SurfaceTransformation(spec),
                                )
                            }
                            if (!prefetchRunning && totalCount > 0) {
                                Text(
                                    "上次批量缓存完成：新增 $savedCount 首 · 跳过已有 $skippedCount 首",
                                    fontSize = 11.sp,
                                    color = Secondary,
                                    textAlign = TextAlign.Center,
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
                    val syncState by DeviceSyncScheduler.state.collectAsStateWithLifecycle()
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
                    val syncState by DeviceSyncScheduler.state.collectAsStateWithLifecycle()
                    val cond = "Wi-Fi:${if (syncState.wifiConnected) "已连" else "未连"} · 蓝牙:${if (syncState.bluetoothConnected) "已连" else "未连"}"
                    ToggleRow(
                        title = "每小时自动同步",
                        subtitle = "需同时连接 Wi-Fi 与手机蓝牙；失败每10分钟重试(最多3次)；打开手机端自动同步 · $cond",
                        checked = syncState.autoSyncEnabled,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        DeviceSyncScheduler.setAutoSyncEnabled(!syncState.autoSyncEnabled)
                    }
                }
                item {
                    val syncState by DeviceSyncScheduler.state.collectAsStateWithLifecycle()
                    Text(
                        syncState.statusText,
                        fontSize = 11.sp,
                        color = Secondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                if (!isPhone) {
                    item { SectionTitle("手表省电息屏 (AOD)") }
                    item {
                        ToggleRow(
                            title = "省电息屏模式 (AOD)",
                            subtitle = "纯黑 OLED 极简息屏显示，支持盲操切歌与防烧屏位移",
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
                                subtitle = "省电模式下启用低亮细字轮廓、边缘安全留白与每分钟像素微移",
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
                                subtitle = if (customization.watchAodBlindGestures) "已开启：单击暂停/续播、左右滑切歌、双击退出"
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
                        MenuRow(if (action == RotaryAction.VOLUME) Icons.AutoMirrored.Rounded.VolumeUp else Icons.Rounded.Tune,
                            action.title, "", { customize(customization.copy(rotaryAction = action)) }, customization.rotaryAction == action,
                            modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec))
                    }
                }
            }
        }
    }
}

@Composable
private fun SliderAdjustmentRow(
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

@Composable
private fun Status(icon: ImageVector, title: String, body: String, action: String? = null, click: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(36.dp), tint = Accent)
        Spacer(Modifier.height(12.dp))
        Text(title, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (body.isNotBlank()) { Spacer(Modifier.height(8.dp)); Text(body, fontSize = 12.sp, lineHeight = 17.sp, color = Secondary, textAlign = TextAlign.Center) }
        if (action != null && click != null) { Spacer(Modifier.height(14.dp)); MenuRow(Icons.Rounded.ChevronRight, action, "", click) }
    }
}

@Composable
internal fun rememberArtwork(uri: String?, trackUri: String? = null, repository: SongInfoRepository? = LocalSongInfo.current,
                            informationKey: String? = null,
                            preferFastAlbumArt: Boolean = false,
                            highResCover: Boolean? = null,
                            refreshNonce: Int? = null,
                            onLoaded: () -> Unit = {}): Bitmap? {
    val context = LocalContext.current.applicationContext
    val isPhoneCover = highResCover ?: LocalIsPhone.current
    val isXiaomiWatch = LocalIsXiaomiWatch.current
    val coverRefreshNonce = refreshNonce ?: LocalCoverRefreshNonce.current
    val infoRepository = repository
    val coverFlow = remember(infoRepository, informationKey) { infoRepository?.catalog?.map {
        it.entries[informationKey]
    }?.distinctUntilChanged() }
    val saved = coverFlow?.collectAsStateWithLifecycle(initialValue = null)?.value
    val savedCover = infoRepository?.coverUri(saved)
    var bitmap by remember(uri, trackUri, savedCover, preferFastAlbumArt, isPhoneCover, coverRefreshNonce) {
        mutableStateOf(ArtworkRepository.cached(trackUri, uri, preferFastAlbumArt, highResCover = isPhoneCover, savedCoverUri = savedCover))
    }
    val loaded by rememberUpdatedState(onLoaded)
    LaunchedEffect(uri, trackUri, savedCover, preferFastAlbumArt, isPhoneCover, coverRefreshNonce) {
        bitmap = ArtworkRepository.load(
            context = context,
            trackUri = trackUri,
            albumUri = uri,
            savedCoverUri = savedCover,
            preferFastAlbumArt = preferFastAlbumArt,
            highResCover = isPhoneCover,
            xiaomiWatch = isXiaomiWatch,
        )
        loaded()
    }
    return bitmap
}
private fun clock(value: Long): String { val seconds = value.coerceAtLeast(0) / 1000; return "%d:%02d".format(seconds / 60, seconds % 60) }
private fun openRemoteApp(context: Context, source: RemoteSource): Boolean {
    val intent = source.launchIntent(context) ?: return false
    return runCatching { context.startActivity(intent); true }.getOrDefault(false)
}
private fun openNotificationAccess(context: Context): Boolean {
    val component = ComponentName(context, com.cloudwrist.music.remote.CloudSessionListenerService::class.java)
    return listOf(Intent("android.settings.NOTIFICATION_LISTENER_DETAIL_SETTINGS").putExtra("android.provider.extra.NOTIFICATION_LISTENER_COMPONENT_NAME", component.flattenToString()),
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)).any { runCatching { context.startActivity(it); true }.getOrDefault(false) }
}

@Composable
private fun SpecialThanksPage() {
    WatchList(compact = true) { spec ->
        item { WatchPageHeader("特别鸣谢", SurfaceTransformation(spec)) }
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.90f))
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.sponsor_xueyu_xtx),
                    contentDescription = "酷安@雪鱼XTX",
                    modifier = Modifier.size(38.dp).clip(CircleShape),
                    contentScale = ContentScale.Crop,
                )
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(
                        "酷安@雪鱼XTX",
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        item {
            Text(
                "感谢每一位参与云腕音乐测试、提出建议与交流反馈的伙伴。",
                fontSize = 10.sp,
                lineHeight = 14.sp,
                color = Secondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/**
 * Fast 2-pass box blur on a tiny downscaled copy (48x48) of the album artwork.
 * Runs ONCE per song on Dispatchers.Default (<1ms), completely eliminating per-frame GPU Modifier.blur() passes!
 */
internal fun preBlurBackdropBitmap(source: Bitmap, radiusDp: Int): Bitmap {
    val size = 48
    val small = Bitmap.createScaledBitmap(source, size, size, true)
    val working = if (small.config == Bitmap.Config.ARGB_8888) small else small.copy(Bitmap.Config.ARGB_8888, true)
    val w = working.width
    val h = working.height
    val pixels = IntArray(w * h)
    val temp = IntArray(w * h)
    working.getPixels(pixels, 0, w, 0, 0, w, h)
    val r = (radiusDp / 3).coerceIn(2, 6)
    val div = r * 2 + 1
    repeat(2) {
        // Horizontal pass
        for (y in 0 until h) {
            val row = y * w
            var rSum = 0; var gSum = 0; var bSum = 0
            for (k in -r..r) {
                val p = pixels[row + k.coerceIn(0, w - 1)]
                rSum += (p shr 16) and 0xFF
                gSum += (p shr 8) and 0xFF
                bSum += p and 0xFF
            }
            for (x in 0 until w) {
                temp[row + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val outP = pixels[row + (x - r).coerceIn(0, w - 1)]
                val inP = pixels[row + (x + r + 1).coerceIn(0, w - 1)]
                rSum += ((inP shr 16) and 0xFF) - ((outP shr 16) and 0xFF)
                gSum += ((inP shr 8) and 0xFF) - ((outP shr 8) and 0xFF)
                bSum += (inP and 0xFF) - (outP and 0xFF)
            }
        }
        // Vertical pass
        for (x in 0 until w) {
            var rSum = 0; var gSum = 0; var bSum = 0
            for (k in -r..r) {
                val p = temp[k.coerceIn(0, h - 1) * w + x]
                rSum += (p shr 16) and 0xFF
                gSum += (p shr 8) and 0xFF
                bSum += p and 0xFF
            }
            for (y in 0 until h) {
                pixels[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val outP = temp[(y - r).coerceIn(0, h - 1) * w + x]
                val inP = temp[(y + r + 1).coerceIn(0, h - 1) * w + x]
                rSum += ((inP shr 16) and 0xFF) - ((outP shr 16) and 0xFF)
                gSum += ((inP shr 8) and 0xFF) - ((outP shr 8) and 0xFF)
                bSum += (inP and 0xFF) - (outP and 0xFF)
            }
        }
    }
    working.setPixels(pixels, 0, w, 0, 0, w, h)
    return working
}

@Composable
private fun DownloadQualityPickerPage(
    trackTitle: String,
    currentQuality: NetEaseQuality,
    onPickQuality: (NetEaseQuality) -> Unit,
) {
    val isPhonePicker = LocalIsPhone.current
    WatchList { spec ->
        item { WatchPageHeader("选择下载音质", SurfaceTransformation(spec)) }
        if (trackTitle.isNotBlank()) {
            item {
                Text(
                    trackTitle,
                    fontSize = 12.sp,
                    color = Secondary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                )
            }
        }
        item {
            Text(
                "下载后自动加入本地音乐，并同步导出到手机 Music/CloudWristMusic 目录",
                fontSize = 10.sp,
                color = Secondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        val pickerQualities = if (isPhonePicker) NetEaseQuality.entries else NetEaseQuality.entries.filter { it != NetEaseQuality.DOLBY }
        items(pickerQualities, key = { it.name }) { quality ->
            val sub = when (quality) {
                NetEaseQuality.STANDARD -> "128 kbps · 体积小，省空间"
                NetEaseQuality.EXHIGH -> "320 kbps · 推荐高清音质"
                NetEaseQuality.LOSSLESS -> "FLAC 无损 · 优先拉取母带/无损音源"
                NetEaseQuality.DOLBY -> "Dolby Atmos · 空间音频（手机端推荐）"
            }
            MenuRow(
                icon = Icons.Rounded.Download,
                title = quality.label,
                subtitle = sub,
                click = { onPickQuality(quality) },
                selected = quality == currentQuality,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
    }
}


@Composable
private fun TrackQualityPickerPage(
    trackTitle: String,
    netEaseTrack: NetEaseTrack?,
    externalTrack: ExternalTrack?,
    netEaseRepository: NetEaseDirectRepository,
    externalRepository: ExternalMusicRepository,
    includeDolby: Boolean,
    onSelectQuality: (com.cloudwrist.music.data.TrackQualityOption) -> Unit,
) {
    val activeQuality by netEaseRepository.quality.collectAsStateWithLifecycle()
    val audioBadge by NetEasePlaybackHost.audioBadge.collectAsStateWithLifecycle()
    var loading by remember(netEaseTrack?.id, externalTrack?.mediaId) { mutableStateOf(true) }
    var options by remember(netEaseTrack?.id, externalTrack?.mediaId) {
        mutableStateOf<List<com.cloudwrist.music.data.TrackQualityOption>>(emptyList())
    }

    LaunchedEffect(netEaseTrack?.id, externalTrack?.mediaId, includeDolby) {
        loading = true
        options = runCatching {
            when {
                netEaseTrack != null -> netEaseRepository.fetchAvailableQualities(
                    songId = netEaseTrack.id,
                    includeDolby = includeDolby,
                )
                externalTrack != null -> externalRepository.fetchAvailableQualities(
                    track = externalTrack,
                    includeDolby = includeDolby,
                    netEaseRepo = netEaseRepository,
                )
                else -> emptyList()
            }
        }.getOrDefault(emptyList())
        loading = false
    }

    val currentEffective = when (audioBadge) {
        AudioQualityBadge.DOLBY_ATMOS -> com.cloudwrist.music.data.NetEaseQuality.DOLBY
        AudioQualityBadge.LOSSLESS -> com.cloudwrist.music.data.NetEaseQuality.LOSSLESS
        AudioQualityBadge.EXHIGH -> com.cloudwrist.music.data.NetEaseQuality.EXHIGH
        AudioQualityBadge.STANDARD -> com.cloudwrist.music.data.NetEaseQuality.STANDARD
        else -> activeQuality
    }

    WatchList { spec ->
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "选择音质",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                )
                if (trackTitle.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        trackTitle,
                        fontSize = 11.sp,
                        color = Secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (loading) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        strokeWidth = 2.5.dp,
                    )
                    Text(
                        "正在获取当前歌曲可用音质…",
                        fontSize = 12.sp,
                        color = Secondary,
                    )
                }
            }
        } else if (options.isEmpty()) {
            item {
                MenuRow(
                    icon = Icons.Rounded.HighQuality,
                    title = "暂无可切换音质",
                    subtitle = "当前音源未返回可选音质列表",
                    click = {},
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        } else {
            item { SectionTitle("当前歌曲可用音质 (${options.size})") }
            items(options, key = { it.quality.name }) { opt ->
                val isSelected = opt.quality == currentEffective
                MenuRow(
                    icon = when (opt.quality) {
                        com.cloudwrist.music.data.NetEaseQuality.DOLBY -> Icons.Rounded.SurroundSound
                        com.cloudwrist.music.data.NetEaseQuality.LOSSLESS -> Icons.Rounded.GraphicEq
                        else -> Icons.Rounded.HighQuality
                    },
                    title = opt.label,
                    subtitle = buildString {
                        append(opt.detail.ifBlank { opt.quality.label })
                        if (isSelected) append(" · 当前播放")
                    },
                    click = { onSelectQuality(opt) },
                    selected = isSelected,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
    }
}
