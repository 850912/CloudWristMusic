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
import androidx.compose.animation.core.FiniteAnimationSpec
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
import androidx.compose.foundation.pager.PagerDefaults as FoundationPagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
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
import com.cloudwrist.music.remote.RemotePosterRequest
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

internal enum class BackdropMode(val title: String, val subtitle: String) {
    PLAIN("纯色", "最低功耗"), BLUR("封面模糊", "柔和沉浸"), FLUID("流体背景", "动态色场")
}
internal enum class PlayerOverlay { NONE, VOLUME, PROGRESS, PLAYBACK_OPTIONS, LYRIC_SOURCE, LYRIC_TUNING, DOWNLOAD_QUALITY, SLEEP_TIMER, QUEUE, AUDIO_EFFECTS, COMMENTS, LYRIC_POSTER, EARBUD_CONTROLLER, QUALITY_PICKER }
internal enum class SettingsSection(val title: String, val icon: ImageVector) {
    LYRICS("歌词与动效", Icons.Rounded.Lyrics),
    APPEARANCE("外观与主题", Icons.Rounded.Palette),
    DOWNLOAD("音质与缓存", Icons.Rounded.HighQuality),
    DEVICE("设备与同步", Icons.Rounded.Devices),
    POWER("省电与屏幕", Icons.Rounded.BatterySaver),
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
internal val Accent: Color @Composable get() = LocalAccent.current
internal val Mint: Color @Composable get() = MaterialTheme.colorScheme.secondary
private val Background = Color(0xFF000000)
private val Surface = Color(0xFF202124)
internal val Foreground = Color(0xFFFFFFFF)
internal val Secondary: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
private val LocalCoverTone = staticCompositionLocalOf { Color(0xFF403842) }
private val LocalCoverLuminance = staticCompositionLocalOf { 0.25f }
private val LocalSecondaryCoverTone = staticCompositionLocalOf { Color(0xFF323A52) }
private val OptionCorner = 28.dp
internal val SongCorner = 32.dp
private val SongPressedCorner = 15.dp
private val OptionPressedCorner = 14.dp
private val OptionPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)

@Composable
internal fun optionFill(selected: Boolean = false): Color {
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
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        runCatching { view.performHapticFeedback(code) }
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
private data class RemotePosterResolvedTrack(
    val title: String,
    val artist: String,
    val artwork: Bitmap?,
    val lyrics: LyricsResult?,
    val positionMs: Long,
    val cloudSongId: Long?,
    val localTrackUri: String?,
    val externalTrack: ExternalTrack?,
    val sourceLabel: String,
)

private fun normalizeRemoteMatchKey(raw: String): String =
    raw.lowercase()
        .replace(Regex("""[\s\p{Punct}（）()【】\[\]·・\-—_]+"""), "")
        .trim()

private fun loadRemoteCoverBitmap(context: Context, coverUrl: String?, localArtworkUri: String?): Bitmap? {
    if (!localArtworkUri.isNullOrBlank()) {
        val localBmp = runCatching {
            context.contentResolver.openInputStream(android.net.Uri.parse(localArtworkUri))?.use {
                android.graphics.BitmapFactory.decodeStream(it)
            }
        }.getOrNull()
        if (localBmp != null) return localBmp
    }
    if (!coverUrl.isNullOrBlank()) {
        val normalized = if (coverUrl.startsWith("http://")) "https://" + coverUrl.removePrefix("http://") else coverUrl
        return runCatching {
            val conn = (java.net.URL(normalized).openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 8_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { android.graphics.BitmapFactory.decodeStream(it) }
                } else null
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }
    return null
}

@Composable
fun CloudMusicApp(
    repository: LocalMusicRepository,
    playerConnection: PlayerConnection,
    permissionGranted: Boolean,
    requestPermission: () -> Unit,
    externalRoute: String? = null,
    onExternalRouteConsumed: () -> Unit = {},
    externalRemotePoster: RemotePosterRequest? = null,
    onExternalRemotePosterConsumed: () -> Unit = {},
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
    var pendingPosterInitialStyle by remember { mutableStateOf<PosterBackgroundStyle?>(null) }
    var activeRemotePosterRequest by remember { mutableStateOf<RemotePosterRequest?>(null) }
    var remotePosterOverrideTrack by remember { mutableStateOf<RemotePosterResolvedTrack?>(null) }
    val handledRemotePosterIds = remember { mutableSetOf<String>() }
    var activeGreetingFestival by remember { mutableStateOf<com.cloudwrist.music.data.FestivalThemeSpec?>(null) }
    var activeGreetingZodiac by remember { mutableStateOf<com.cloudwrist.music.data.ZodiacYearTheme?>(null) }
    var greetingIsManualPreview by remember { mutableStateOf(false) }
    var showWearBtReminder by remember { mutableStateOf(false) }
    var wearBtReminderDismissed by remember { mutableStateOf(false) }
    var aodMinimalMode by rememberSaveable { mutableStateOf(false) }
    val handoffPeers by PlaybackHandoffManager.peers.collectAsStateWithLifecycle()
    var progressFromOptions by rememberSaveable { mutableStateOf(false) }
    var qualityPickerFromOptions by rememberSaveable { mutableStateOf(false) }
    val musicVolume = rememberMusicVolume()
    var sourceSongs by remember { mutableStateOf(emptyList<Song>()) }
    val isPhone = rememberIsPhoneDevice()
    val handoffIsPhone = isPhone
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
    val kugouDirect = remember { KugouDirectRepository(context) }
    val qqMusicDirect = remember { QqMusicDirectRepository(context) }
    var activeStreamingPlatform by remember { mutableStateOf(StreamingPlatformPrefs.getActivePlatform(context)) }
    val externalMusic = remember { ExternalMusicRepository() }
    var recentExternalTracks by remember { mutableStateOf<Map<String, ExternalTrack>>(emptyMap()) }
    val listeningStats = remember(context) { ListeningStatsRepository.getInstance(context) }
    val unifiedFavorites = remember(context) { UnifiedFavoritesRepository.getInstance(context) }
    val netEaseDownloads = remember { NetEaseDownloadRepository.getInstance(context) }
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
    val catalogReady by remember(songInfo) {
        songInfo.catalog.map { it.ready }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false)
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
    LaunchedEffect(songInfo, songs) { DeviceSyncScheduler.attachMetadataSync(songInfo) { songs } }
    val scanner = remember(songInfo, scope, lyricsRepository) { SongInfoScanner(songInfo, scope, lyricsRepository) }
    var automaticInfo by remember { mutableStateOf(preferences.getBoolean("automatic_song_info", false)) }
    var skipExistingInfo by remember { mutableStateOf(preferences.getBoolean("skip_song_info", true)) }
    val activeSong = remember(songs, local.mediaId) { songs.firstOrNull { it.id.toString() == local.mediaId } }
    val isPhoneDevice = rememberIsPhoneDevice()
    LaunchedEffect(automaticInfo, isPhoneDevice, activeSong?.contentUri, catalogReady) {
        if (catalogReady && activeSong != null && (automaticInfo || isPhoneDevice)) {
            songInfo.fetch(activeSong, skipExisting = true, automatic = !isPhoneDevice)
        }
    }
    var customization by remember { mutableStateOf(UiCustomization.load(preferences)) }
    val syncUiPrefsRevision by remember {
        DeviceSyncScheduler.state.map { it.uiPrefsRevision }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = 0)
    LaunchedEffect(syncUiPrefsRevision) {
        if (syncUiPrefsRevision > 0) {
            customization = UiCustomization.load(preferences)
        }
    }
    fun handleIncomingRemotePoster(req: RemotePosterRequest) {
        if (!handledRemotePosterIds.add(req.requestId)) return
        if (handledRemotePosterIds.size > 30) {
            handledRemotePosterIds.iterator().let { it.next(); it.remove() }
        }
        Toast.makeText(context, "收到手表远控海报：${req.title}，正在匹配歌曲信息…", Toast.LENGTH_SHORT).show()
        scope.launch {
            val resolved = withContext(Dispatchers.IO) {
                val targetTitleKey = normalizeRemoteMatchKey(req.title)
                val targetArtistKey = normalizeRemoteMatchKey(req.artist)

                // Tier 1: Phone Local Library
                val localPool = sourceSongs.ifEmpty { runCatching { repository.loadSongs() }.getOrDefault(emptyList()) }
                val localMatch = localPool.firstOrNull { s ->
                    normalizeRemoteMatchKey(s.title) == targetTitleKey &&
                        (targetArtistKey.isBlank() || normalizeRemoteMatchKey(s.artist).contains(targetArtistKey) || targetArtistKey.contains(normalizeRemoteMatchKey(s.artist)))
                } ?: localPool.firstOrNull { s ->
                    normalizeRemoteMatchKey(s.title) == targetTitleKey
                }

                if (localMatch != null) {
                    val bmp = loadRemoteCoverBitmap(context, req.coverUrl, localMatch.artworkUri)
                    val lyr = runCatching {
                        lyricsRepository.findLyrics(
                            title = localMatch.title,
                            artist = localMatch.artist,
                            album = localMatch.album,
                            durationMs = localMatch.durationMs,
                            cloudSongId = localMatch.cloudId ?: req.cloudSongId.takeIf { it > 0L },
                            localFilePath = localMatch.filePath,
                            localContentUri = localMatch.contentUri,
                        )
                    }.getOrNull()
                    return@withContext RemotePosterResolvedTrack(
                        title = localMatch.title,
                        artist = localMatch.artist,
                        artwork = bmp,
                        lyrics = lyr,
                        positionMs = req.positionMs,
                        cloudSongId = localMatch.cloudId ?: req.cloudSongId.takeIf { it > 0L },
                        localTrackUri = localMatch.contentUri,
                        externalTrack = null,
                        sourceLabel = "手机本地曲库",
                    )
                }

                // Tier 2: NetEase Cloud Music search + playable copyright verification
                val query = listOf(req.title, req.artist).filter { it.isNotBlank() }.joinToString(" ").trim()
                val netEaseCandidates = runCatching {
                    netEaseDirect.searchTracks(query, limit = 12)
                }.getOrDefault(emptyList())
                val bestNe = netEaseCandidates.firstOrNull { t ->
                    normalizeRemoteMatchKey(t.title) == targetTitleKey &&
                        (targetArtistKey.isBlank() || normalizeRemoteMatchKey(t.artist).contains(targetArtistKey) || targetArtistKey.contains(normalizeRemoteMatchKey(t.artist)))
                } ?: netEaseCandidates.firstOrNull { t ->
                    normalizeRemoteMatchKey(t.title).contains(targetTitleKey) || targetTitleKey.contains(normalizeRemoteMatchKey(t.title))
                } ?: netEaseCandidates.firstOrNull()

                val neSongId = bestNe?.id ?: req.cloudSongId.takeIf { it > 0L }
                val nePlayableUrl = if (neSongId != null && neSongId > 0L) {
                    runCatching {
                        netEaseDirect.resolveTrackUrl(
                            songId = neSongId,
                            rejectTrial = true,
                            expectedDurationMs = bestNe?.durationMs ?: 0L,
                        )
                    }.getOrNull()
                } else null

                if (neSongId != null && !nePlayableUrl.isNullOrBlank()) {
                    val neTitle = bestNe?.title?.ifBlank { req.title } ?: req.title
                    val neArtist = bestNe?.artist?.ifBlank { req.artist } ?: req.artist
                    val neAlbum = bestNe?.album.orEmpty().ifBlank { req.album }
                    val neCover = bestNe?.coverUrl.orEmpty().ifBlank { req.coverUrl }
                    val bmp = loadRemoteCoverBitmap(context, neCover, null)
                    val lyr = runCatching {
                        lyricsRepository.findLyrics(
                            title = neTitle,
                            artist = neArtist,
                            album = neAlbum,
                            durationMs = bestNe?.durationMs ?: 0L,
                            cloudSongId = neSongId,
                        )
                    }.getOrNull()
                    return@withContext RemotePosterResolvedTrack(
                        title = neTitle,
                        artist = neArtist,
                        artwork = bmp,
                        lyrics = lyr,
                        positionMs = req.positionMs,
                        cloudSongId = neSongId,
                        localTrackUri = null,
                        externalTrack = null,
                        sourceLabel = "网易云音乐",
                    )
                }

                // Tier 3: QQ Music Audio Source Fallback (when NetEase has no match or no playable copyright)
                val qqCandidates = runCatching {
                    externalMusic.search(query, source = ExternalMusicSource.QQ, limit = 12)
                }.getOrDefault(emptyList())
                val bestQq = qqCandidates.firstOrNull { t ->
                    normalizeRemoteMatchKey(t.title) == targetTitleKey &&
                        (targetArtistKey.isBlank() || normalizeRemoteMatchKey(t.artist).contains(targetArtistKey) || targetArtistKey.contains(normalizeRemoteMatchKey(t.artist)))
                } ?: qqCandidates.firstOrNull { t ->
                    normalizeRemoteMatchKey(t.title).contains(targetTitleKey) || targetTitleKey.contains(normalizeRemoteMatchKey(t.title))
                } ?: qqCandidates.firstOrNull()

                if (bestQq != null) {
                    val qqCover = runCatching { externalMusic.resolveCoverUrl(bestQq) }.getOrDefault("")
                        .ifBlank { bestQq.coverUrl }
                        .ifBlank { bestNe?.coverUrl.orEmpty() }
                        .ifBlank { req.coverUrl }
                    val bmp = loadRemoteCoverBitmap(context, qqCover, null)
                    val lyr = runCatching {
                        lyricsRepository.findLyrics(
                            title = bestQq.title.ifBlank { req.title },
                            artist = bestQq.artist.ifBlank { req.artist },
                            album = bestQq.album.ifBlank { req.album },
                            durationMs = bestQq.durationMs,
                            cloudSongId = neSongId,
                        )
                    }.getOrNull()
                    return@withContext RemotePosterResolvedTrack(
                        title = bestQq.title.ifBlank { req.title },
                        artist = bestQq.artist.ifBlank { req.artist },
                        artwork = bmp,
                        lyrics = lyr,
                        positionMs = req.positionMs,
                        cloudSongId = neSongId,
                        localTrackUri = null,
                        externalTrack = bestQq,
                        sourceLabel = "QQ 音乐音源",
                    )
                }

                // Ultimate fallback: render using Watch-selected lyric lines directly
                val syntheticLrc = if (req.selectedLineTexts.isNotEmpty()) {
                    val textBody = req.selectedLineTexts.mapIndexed { idx, line ->
                        val ms = req.selectedLineTimesMs.getOrNull(idx) ?: (idx * 4_000L)
                        if (ms >= 0L) {
                            val min = ms / 60_000
                            val sec = (ms % 60_000) / 1000
                            val cs = (ms % 1000) / 10
                            String.format(java.util.Locale.US, "[%02d:%02d.%02d]%s", min, sec, cs, line)
                        } else {
                            line
                        }
                    }.joinToString("\n")
                    LyricsResult(text = textBody, synced = true, source = LyricsSource.CLOUD_APP)
                } else null
                val fallbackBmp = loadRemoteCoverBitmap(context, bestNe?.coverUrl.orEmpty().ifBlank { req.coverUrl }, null)
                RemotePosterResolvedTrack(
                    title = req.title,
                    artist = req.artist,
                    artwork = fallbackBmp,
                    lyrics = syntheticLrc,
                    positionMs = req.positionMs,
                    cloudSongId = neSongId,
                    localTrackUri = null,
                    externalTrack = null,
                    sourceLabel = "手表同步信息",
                )
            }

            remotePosterOverrideTrack = resolved
            activeRemotePosterRequest = req
            pendingPosterInitialStyle = PosterBackgroundStyle.entries.firstOrNull { it.name == req.bgStyle }
            playerOverlay = PlayerOverlay.LYRIC_POSTER
            Toast.makeText(context, "已通过${resolved.sourceLabel}获取歌曲，正在自动制作海报", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(externalRemotePoster?.requestId) {
        val req = externalRemotePoster ?: return@LaunchedEffect
        onExternalRemotePosterConsumed()
        handleIncomingRemotePoster(req)
    }

    LaunchedEffect(playerOverlay) {
        if (playerOverlay != PlayerOverlay.LYRIC_POSTER && remotePosterOverrideTrack != null) {
            remotePosterOverrideTrack = null
            activeRemotePosterRequest = null
        }
    }

    DisposableEffect(handoffIsPhone) {
        PlaybackHandoffManager.start(context, handoffIsPhone) { payload ->
            scope.launch(Dispatchers.Main) {
                if (payload.syncCredentialJson.isNotBlank()) {
                    val raw = payload.syncCredentialJson
                    val platformId = runCatching { org.json.JSONObject(raw).optString("platform") }.getOrDefault("")
                    val imported = when (platformId) {
                        StreamingPlatform.KUGOU.id -> kugouDirect.importSyncCredentialJson(raw)
                        StreamingPlatform.QQ.id -> qqMusicDirect.importSyncCredentialJson(raw)
                        else -> false
                    }
                    val label = when (platformId) {
                        StreamingPlatform.KUGOU.id -> "酷狗账号"
                        StreamingPlatform.QQ.id -> "QQ 音乐账号"
                        else -> "在线账号"
                    }
                    Toast.makeText(
                        context,
                        if (imported) "已从手机同步${label}登录态" else "同步${label}凭据失败",
                        Toast.LENGTH_LONG,
                    ).show()
                    return@launch
                }
                if (payload.remotePosterAck != null) {
                    val ack = payload.remotePosterAck
                    runCatching {
                        val vib = context.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                            vib?.vibrate(android.os.VibrationEffect.createOneShot(if (ack.success) 60L else 120L, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
                        } else {
                            @Suppress("DEPRECATION")
                            vib?.vibrate(if (ack.success) 60L else 120L)
                        }
                    }
                    var savedDial = false
                    if (ack.watchDialImageBase64.isNotBlank()) {
                        savedDial = withContext(Dispatchers.IO) {
                            runCatching {
                                val bytes = android.util.Base64.decode(ack.watchDialImageBase64, android.util.Base64.DEFAULT)
                                val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching false
                                try {
                                    LyricSharePosterRenderer.saveToGallery(context, bmp, ack.title.ifBlank { "云腕表盘海报" })
                                } finally {
                                    bmp.recycle()
                                }
                            }.getOrDefault(false)
                        }
                    }
                    val srcHint = if (ack.sourceLabel.isNotBlank()) " · ${ack.sourceLabel}" else ""
                    val dialHint = if (savedDial) "（1:1 表盘海报已自动存入本机相册）" else ""
                    val toastText = if (ack.success) {
                        "${ack.message.ifBlank { "手机已完成${ack.modeLabel}制作" }}$srcHint$dialHint"
                    } else {
                        ack.message.ifBlank { "手机制作${ack.modeLabel}失败" }
                    }
                    Toast.makeText(context, toastText, Toast.LENGTH_LONG).show()
                    return@launch
                }
                if (payload.remotePoster != null) {
                    handleIncomingRemotePoster(payload.remotePoster)
                    return@launch
                }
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
                fun normalizeCoverUrl(raw: String): String {
                    val t = raw.trim()
                    return if (t.startsWith("http://")) "https://" + t.removePrefix("http://") else t
                }
                if (payload.netEaseId > 0L) {
                    val initialCover = normalizeCoverUrl(payload.coverUrl)
                    val resolvedCover = if (initialCover.isNotBlank()) {
                        initialCover
                    } else {
                        withContext(Dispatchers.IO) {
                            kotlinx.coroutines.withTimeoutOrNull(2_800L) {
                                val query = listOf(payload.title, payload.artist).filter { it.isNotBlank() }.joinToString(" ").trim()
                                val neList = runCatching { netEaseDirect.searchTracks(query, limit = 8) }.getOrDefault(emptyList())
                                val fromNe = (neList.firstOrNull { it.id == payload.netEaseId }
                                    ?: neList.firstOrNull { normalizeRemoteMatchKey(it.title) == normalizeRemoteMatchKey(payload.title) }
                                    ?: neList.firstOrNull())?.coverUrl.orEmpty()
                                if (fromNe.isNotBlank()) {
                                    normalizeCoverUrl(fromNe)
                                } else {
                                    val extList = runCatching { externalMusic.search(query, limit = 6) }.getOrDefault(emptyList())
                                    val bestExt = extList.firstOrNull { normalizeRemoteMatchKey(it.title) == normalizeRemoteMatchKey(payload.title) }
                                        ?: extList.firstOrNull()
                                    val fromExt = bestExt?.let {
                                        runCatching { externalMusic.resolveCoverUrl(it) }.getOrDefault("").ifBlank { it.coverUrl }
                                    }.orEmpty()
                                    normalizeCoverUrl(fromExt)
                                }
                            }.orEmpty()
                        }
                    }
                    val tr = com.cloudwrist.music.data.NetEaseTrack(
                        id = payload.netEaseId,
                        title = payload.title,
                        artist = payload.artist.ifBlank { "未知音乐人" },
                        album = payload.album,
                        durationMs = payload.durationMs,
                        coverUrl = resolvedCover,
                    )
                    val extraQueue = payload.queueTracks
                        .filter { it.netEaseId > 0L && it.netEaseId != tr.id }
                        .take(20)
                        .map { q ->
                            com.cloudwrist.music.data.NetEaseTrack(
                                id = q.netEaseId,
                                title = q.title,
                                artist = q.artist.ifBlank { "未知音乐人" },
                                album = q.album,
                                durationMs = q.durationMs,
                                coverUrl = normalizeCoverUrl(q.coverUrl),
                            )
                        }
                    val fullQueue = listOf(tr) + extraQueue
                    playerConnection.playNetEase(tr, fullQueue)
                    if (payload.positionMs > 1_000L) {
                        delay(1_200)
                        playerConnection.seekTo(payload.positionMs)
                    }
                    val queueHint = if (extraQueue.isNotEmpty()) "（已同步后续 ${extraQueue.size} 首队列）" else ""
                    Toast.makeText(context, "已接力播放：${payload.title}$queueHint", Toast.LENGTH_SHORT).show()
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
                    } else {
                        val query = listOf(payload.title, payload.artist).filter { it.isNotBlank() }.joinToString(" ").trim()
                        val neHit = withContext(Dispatchers.IO) {
                            runCatching { netEaseDirect.searchTracks(query, limit = 6) }.getOrDefault(emptyList())
                                .firstOrNull { normalizeRemoteMatchKey(it.title) == normalizeRemoteMatchKey(payload.title) }
                                ?: runCatching { netEaseDirect.searchTracks(query, limit = 4) }.getOrDefault(emptyList()).firstOrNull()
                        }
                        if (neHit != null) {
                            val hitWithCover = neHit.copy(
                                coverUrl = normalizeCoverUrl(neHit.coverUrl.ifBlank { payload.coverUrl }),
                            )
                            playerConnection.playNetEase(hitWithCover, listOf(hitWithCover))
                            if (payload.positionMs > 1_000L) {
                                delay(1_200)
                                playerConnection.seekTo(payload.positionMs)
                            }
                            Toast.makeText(context, "已接力播放：${hitWithCover.title}", Toast.LENGTH_SHORT).show()
                        } else {
                            val extHit = withContext(Dispatchers.IO) {
                                runCatching { externalMusic.search(query, limit = 6) }.getOrDefault(emptyList()).firstOrNull()
                            }
                            if (extHit != null) {
                                val resolvedExtCover = withContext(Dispatchers.IO) {
                                    normalizeCoverUrl(
                                        runCatching { externalMusic.resolveCoverUrl(extHit) }.getOrDefault("")
                                            .ifBlank { extHit.coverUrl }
                                            .ifBlank { payload.coverUrl },
                                    )
                                }
                                val readyExt = extHit.copy(coverUrl = resolvedExtCover)
                                playerConnection.playExternal(readyExt, listOf(readyExt))
                                if (payload.positionMs > 1_000L) {
                                    delay(1_200)
                                    playerConnection.seekTo(payload.positionMs)
                                }
                                Toast.makeText(context, "已接力播放：${readyExt.title}", Toast.LENGTH_SHORT).show()
                            }
                        }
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
    val appVersionInfo = remember(context) {
        runCatching {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
            (pi.versionName.orEmpty().ifBlank { "1.2.0.0" }) to code
        }.getOrDefault("1.2.0.0" to 0L)
    }
    val appVersionName = appVersionInfo.first
    val appVersionCode = appVersionInfo.second
    var onboardingCompleted by remember { mutableStateOf(preferences.getBoolean("onboarding_completed_v1", false)) }
    var lastSeenVersionCode by remember { mutableLongStateOf(preferences.getLong("last_seen_version_code", 0L)) }
    val needsVersionUpdateGuide = onboardingCompleted && appVersionCode > 0L && lastSeenVersionCode < appVersionCode
    var onboardingMode by remember {
        mutableStateOf(if (!onboardingCompleted) OnboardingMode.FIRST_INSTALL else OnboardingMode.VERSION_UPDATE)
    }
    var showOnboarding by remember { mutableStateOf(!onboardingCompleted || needsVersionUpdateGuide) }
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
    LaunchedEffect(lifecycleState) {
        PlaybackHandoffManager.setForegroundActive(lifecycleState.isAtLeast(Lifecycle.State.STARTED))
    }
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
    LaunchedEffect(themeArtwork, artworkLoading, isRemote, isPhoneDevice) {
        if (themeArtwork == null && !isRemote && artworkLoading) return@LaunchedEffect
        backdropArtwork = themeArtwork
        if (isPhoneDevice) {
            delay(450L)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.cloudwrist.music.playback.WidgetStateStore.saveCoverAndNotify(context, themeArtwork)
            }
        }
    }
    val systemColors = remember(context) { runCatching { dynamicColorScheme(context) }.getOrNull() }
    val fallbackColors = remember(systemColors) {
        val seed = systemColors?.primary
        if (seed != null) mediaColorScheme(seed) else mediaColorScheme(null)
    }
    val wallpaperMonetTheme = rememberSystemWallpaperMonetTheme(fallbackColors)
    val hasActiveTrack = if (isRemote) remote.connected else local.mediaId != null
    val effectiveThemeArtwork = if (hasActiveTrack) themeArtwork else null
    val themeCacheKey = remember(hasActiveTrack, isRemote, remote.title, remote.artist, effectiveArtworkUri, localTrackUri) {
        if (!hasActiveTrack) null
        else if (isRemote) "r:${remote.title}|${remote.artist}"
        else (effectiveArtworkUri ?: localTrackUri)
    }
    val artworkTheme = rememberArtworkTheme(
        artwork = effectiveThemeArtwork,
        fallbackTheme = wallpaperMonetTheme,
        awaitingArtwork = hasActiveTrack && !isRemote && artworkLoading,
        cacheKey = themeCacheKey,
        compactSample = !isPhoneDevice,
    )
    val colors = artworkTheme.colors
    val coverTone = artworkTheme.seed
    val secondaryCoverTone = artworkTheme.secondarySeed
    val coverLuminance = artworkTheme.coverLuminance
    val accent = colors.primary

    val onboardingTargetRegistry = remember { OnboardingTargetRegistry() }
    CompositionLocalProvider(
        LocalOnboardingTargets provides onboardingTargetRegistry,
        LocalIsPhone provides isPhone,
        LocalIsXiaomiWatch provides isXiaomiWatch,
        LocalSongInfo provides songInfo,
        LocalCoverTone provides coverTone,
        LocalCoverLuminance provides coverLuminance,
        LocalSecondaryCoverTone provides secondaryCoverTone,
        LocalAccent provides accent,
        LocalSurfaceTone provides colors.surfaceContainer,
        LocalBackdropMode provides backdropMode,
        LocalReducedMotion provides reduced,
        LocalCoverRefreshNonce provides coverRefreshNonce,
        LocalUiCustomization provides customization,
        LocalIndication provides remember { ripple() },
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
                initialValue = null,
                backdropArtwork,
                backdropMode,
                backdropBlur,
            ) {
                if (backdropMode != BackdropMode.BLUR) {
                    value = null
                    return@produceState
                }
                val bmp = backdropArtwork
                value = if (bmp == null) {
                    null
                } else {
                    withContext(Dispatchers.Default) {
                        preBlurBackdropBitmap(bmp, backdropBlur).asImageBitmap()
                    }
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
            val sharedAuroraPhase = remember { mutableFloatStateOf(0f) }
            val auroraPeriodSec = (customization.fluidPeriod * 1.2f).coerceIn(10f, 48f)
            LaunchedEffect(animateAurora, auroraPeriodSec) {
                if (!animateAurora) return@LaunchedEffect
                var lastNs = 0L
                var accPhase = sharedAuroraPhase.floatValue.toDouble()
                val radPerSec = (2.0 * PI) / auroraPeriodSec.toDouble()
                // 40*PI is an exact integer multiple of 2*PI for every shader frequency (0.7, 0.85, 0.9, 1.0, 1.1, 1.15, 2.0)
                val seamlessCycle = 40.0 * PI
                while (true) {
                    withFrameNanos { frameNs ->
                        if (lastNs != 0L) {
                            val dtSec = ((frameNs - lastNs) / 1_000_000_000.0).coerceIn(0.0, 0.1)
                            accPhase += dtSec * radPerSec
                            if (accPhase >= seamlessCycle) accPhase -= seamlessCycle
                            sharedAuroraPhase.floatValue = accPhase.toFloat()
                        }
                        lastNs = frameNs
                    }
                }
            }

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
            @Composable
            fun DestinationScreen(
                surface: BackdropSurface = BackdropSurface.LIST,
                showPhoneBack: Boolean = currentRoute != "home",
                isHomeRoute: Boolean = false,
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
                val reserveMiniPlayer = isPhone && hasActiveTrack && !isHomeRoute
                CompositionLocalProvider(LocalPhoneBack provides backAction) {
                    Box(
                        Modifier.fillMaxSize().drawBehind {
                            val base = if (reduced) Background else lerp(Background, rootTone.value, 0.14f)
                            drawRect(base)
                        },
                    ) {
                        Backdrop(backdropImage, surface, sharedAuroraPhase)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (reserveMiniPlayer) {
                                        Modifier.navigationBarsPadding().padding(bottom = 80.dp)
                                    } else Modifier
                                ),
                            content = content,
                        )
                    }
                }
            }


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
                            DestinationScreen(
                                surface = if (homePage == 2) BackdropSurface.LYRICS else if (homePage == 1) BackdropSurface.PLAYER else BackdropSurface.LIST,
                                isHomeRoute = true,
                            ) {
                            LaunchedEffect(Unit) { cloudActive = false }
                            val showDemoOnboardingLyrics = showOnboarding && effectiveLyric == null && homePage == 2
                            val onboardingDemoPosState = remember { mutableLongStateOf(0L) }
                            LaunchedEffect(showDemoOnboardingLyrics) {
                                if (!showDemoOnboardingLyrics) return@LaunchedEffect
                                var startNs = 0L
                                var finished = false
                                while (!finished) {
                                    withFrameNanos { frameNs ->
                                        if (startNs == 0L) startNs = frameNs
                                        val elapsedMs = (frameNs - startNs) / 1_000_000L
                                        if (elapsedMs >= ONBOARDING_DEMO_HOLD_MS) {
                                            onboardingDemoPosState.longValue = ONBOARDING_DEMO_HOLD_MS
                                            finished = true
                                        } else {
                                            onboardingDemoPosState.longValue = elapsedMs
                                        }
                                    }
                                }
                            }
                            val homeLyric = if (showDemoOnboardingLyrics) OnboardingDemoLyrics else effectiveLyric
                            val homePlaying = if (showDemoOnboardingLyrics) true else local.playing
                            val homePosState = if (showDemoOnboardingLyrics) onboardingDemoPosState else localPosition
                            val homeDurMs = if (showDemoOnboardingLyrics) ONBOARDING_DEMO_DURATION_MS else local.durationMs
                            val homeTitle = if (showDemoOnboardingLyrics && localTitle == "选择一首歌") "云腕音乐 · 歌词演示" else localTitle
                            val homeArtist = if (showDemoOnboardingLyrics && localArtist.isBlank()) "AMLL 逐字弹簧歌词" else localArtist
                            HomePager(
                                homeTitle, homeArtist, artwork, homePlaying, homePosState, homeDurMs,
                                songs, loading, error, local.mediaId, permissionGranted,
                                homeLyric, if (showDemoOnboardingLyrics) false else lyric.second, lyricSize, lyricBlur, radius, strength, lyricCentered, lyricSimplify,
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
                                openQualityPicker = if (!isRemote && (currentNetEaseTrack != null || currentExternalTrack != null)) ({ qualityPickerFromOptions = false; playerOverlay = PlayerOverlay.QUALITY_PICKER }) else null,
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
                                onSelectLyricAnimStyle = { style ->
                                    val next = customization.copy(lyricAnimationStyle = style)
                                    customization = next
                                    next.save(preferences)
                                    Toast.makeText(context, "歌词动效：${style.title}", Toast.LENGTH_SHORT).show()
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
                                suppressPageHaptics = showOnboarding,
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
                                    Column(Modifier.fillMaxSize()) {
                                        StreamingPlatformSwitcherBar(
                                            activePlatform = activeStreamingPlatform,
                                            onSelect = { p ->
                                                activeStreamingPlatform = p
                                                StreamingPlatformPrefs.setActivePlatform(context, p)
                                            },
                                        )
                                        Box(Modifier.weight(1f).fillMaxWidth()) {
                                            when (activeStreamingPlatform) {
                                                StreamingPlatform.NETEASE -> NetEaseDirectRootPage(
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
                                                    onOpenCloudDrive = { navController.navigate("netease/cloud_drive") },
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
                                                StreamingPlatform.KUGOU -> KugouDirectRootPage(
                                                    repository = kugouDirect,
                                                    onPlayTrack = { track, queue ->
                                                        val ext = track.toExternalTrack()
                                                        val extQueue = queue.map { it.toExternalTrack() }
                                                        playerConnection.playExternal(ext, extQueue)
                                                        homePage = 1
                                                    },
                                                    onSwitchToLocal = { libraryNetEaseMode = false },
                                                )
                                                StreamingPlatform.QQ -> QqMusicDirectRootPage(
                                                    repository = qqMusicDirect,
                                                    onPlayTrack = { track, queue ->
                                                        val ext = track.toExternalTrack()
                                                        val extQueue = queue.map { it.toExternalTrack() }
                                                        playerConnection.playExternal(ext, extQueue)
                                                        homePage = 1
                                                    },
                                                    onSwitchToLocal = { libraryNetEaseMode = false },
                                                )
                                            }
                                        }
                                    }
                                },
                            )
                                                    }
                        }

                        composable("cloud_home") {
                            DestinationScreen(
                                surface = if (homePage == 2) BackdropSurface.LYRICS else if (homePage == 1) BackdropSurface.PLAYER else BackdropSurface.LIST,
                                isHomeRoute = true,
                            ) {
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
                                onOpenCloudDrive = { navController.navigate("netease/cloud_drive") },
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

                        composable("netease/cloud_drive") {
                            DestinationScreen(BackdropSurface.LIST) {
                            NetEaseTrackListPage(
                                title = "音乐云盘",
                                loader = { netEaseDirect.fetchCloudDriveTracks(limit = 50, offset = 0) },
                                loadMore = { offset -> netEaseDirect.fetchCloudDriveTracks(limit = 50, offset = offset) },
                                emptyMessage = "云盘暂无歌曲或未登录",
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
                                    onPlayNextTrack = { track ->
                                        recentExternalTracks = recentExternalTracks + (track.mediaId to track)
                                        playerConnection.playNextExternal(track)
                                    },
                                    onDownloaded = { scope.launch { reload() } },
                                )
                            }
                        }

                        composable("stats") {
                            DestinationScreen(BackdropSurface.LIST) {
                                LaunchedEffect(Unit) { listeningStats.reload() }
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
                                openOnboarding = {
                                    navController.popBackStack("home", inclusive = false)
                                    onboardingMode = OnboardingMode.FIRST_INSTALL
                                    showOnboarding = true
                                },
                                openUpdateGuide = {
                                    navController.popBackStack("home", inclusive = false)
                                    onboardingMode = OnboardingMode.VERSION_UPDATE
                                    showOnboarding = true
                                },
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
                                onForceRefreshCovers = { navController.navigate("song_info") },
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
                                lyricsRepository = lyricsRepository,
                            )
                                                    }
                        }

                        composable(
                            route = "song_info/{key}",
                            arguments = listOf(navArgument("key") { type = NavType.StringType }),
                        ) { entry ->
                            DestinationScreen(BackdropSurface.LIST) {
                            val key = Uri.decode(entry.arguments?.getString("key").orEmpty())
                            SingleSongInfoPage(songs, key, songInfo, scanner, lyricsRepository = lyricsRepository)
                                                    }
                        }

                        composable("about") {
                            DestinationScreen(BackdropSurface.LIST) {
                            AboutPage(
                                openDeveloperCode = { navController.navigate("about/dev_qr") },
                                openLicenses = { navController.navigate("about/licenses") },
                                onPreviewFestivalGreeting = {
                                    com.cloudwrist.music.data.FestivalThemeManager.ensureCacheLoaded(context)
                                    val cat = com.cloudwrist.music.data.FestivalThemeManager.state.value
                                    val cal = java.util.Calendar.getInstance()
                                    val y = cal.get(java.util.Calendar.YEAR)
                                    val m = cal.get(java.util.Calendar.MONTH) + 1
                                    val d = cal.get(java.util.Calendar.DAY_OF_MONTH)
                                    val fest = com.cloudwrist.music.data.FestivalPosterEngine.resolveActiveFestival(cat.themes, y, m, d)
                                        ?: cat.themes.firstOrNull { it.id == "spring_festival" }
                                        ?: cat.themes.firstOrNull()
                                    if (fest != null) {
                                        activeGreetingFestival = fest
                                        activeGreetingZodiac = com.cloudwrist.music.data.FestivalPosterEngine.resolveDisplayZodiac(fest, y, m, d, cat.yearlyOverrides)
                                        greetingIsManualPreview = true
                                        navController.popBackStack("home", false)
                                    }
                                },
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
                            ) -> PlayerOverlay.PLAYBACK_OPTIONS
                            playerOverlay == PlayerOverlay.QUALITY_PICKER -> if (qualityPickerFromOptions) PlayerOverlay.PLAYBACK_OPTIONS else PlayerOverlay.NONE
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
                            ) || (playerOverlay == PlayerOverlay.QUALITY_PICKER && qualityPickerFromOptions)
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
                                                    { qualityPickerFromOptions = true; playerOverlay = PlayerOverlay.QUALITY_PICKER }
                                                } else null,
                                                sleepTimerLabel = sleepTimerState.summaryLabel(),
                                                sleepTimerActive = sleepTimerState.active,
                                                onOpenSleepTimer = if (!isRemote) ({ playerOverlay = PlayerOverlay.SLEEP_TIMER }) else null,
                                                onOpenQueue = if (!isRemote) ({ playerOverlay = PlayerOverlay.QUEUE }) else null,
                                                audioEffectsSummary = "${eqPreset.label} · ${formatSpeedLabel(playbackSpeed)}",
                                                audioEffectsActive = eqPreset != com.cloudwrist.music.playback.EqPreset.OFF || kotlin.math.abs(playbackSpeed - 1.0f) >= 0.02f,
                                                onOpenAudioEffects = if (!isRemote) ({ playerOverlay = PlayerOverlay.AUDIO_EFFECTS }) else null,
                                                onOpenComments = if (hasPlayableTitle) ({ playerOverlay = PlayerOverlay.COMMENTS }) else null,
                                                onOpenLyricPoster = if (hasPlayableTitle) ({ playerOverlay = PlayerOverlay.LYRIC_POSTER }) else null,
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
                                                    val extTrackSnapshot = if (!isRemote) (recentExternalTracks[local.mediaId] ?: currentExternalTrack) else null
                                                    val localArtSnapshot = local.artworkUri?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                                                    scope.launch {
                                                        val rawCover = currentNetEaseTrack?.coverUrl?.takeIf { it.isNotBlank() }
                                                            ?: extTrackSnapshot?.coverUrl?.takeIf { it.isNotBlank() }
                                                            ?: localArtSnapshot
                                                            ?: extTrackSnapshot?.let { tr ->
                                                                withContext(Dispatchers.IO) {
                                                                    runCatching { externalMusic.resolveCoverUrl(tr) }.getOrDefault("")
                                                                }
                                                            }.orEmpty()
                                                        val normalizedCover = if (rawCover.startsWith("http://")) {
                                                            "https://" + rawCover.removePrefix("http://")
                                                        } else {
                                                            rawCover
                                                        }
                                                        val upcomingQueue = if (!isRemote && local.isNetEaseDirect) {
                                                            val (qList, qIdx) = NetEasePlaybackHost.queueSnapshot.value
                                                            if (qList.size > 1 && qIdx in qList.indices) {
                                                                qList.drop(qIdx + 1).take(20).map { qt ->
                                                                    val qCover = qt.coverUrl.trim().let { u ->
                                                                        if (u.startsWith("http://")) "https://" + u.removePrefix("http://") else u
                                                                    }
                                                                    HandoffPayload(
                                                                        netEaseId = qt.id,
                                                                        title = qt.title,
                                                                        artist = qt.artist,
                                                                        album = qt.album,
                                                                        durationMs = qt.durationMs,
                                                                        coverUrl = qCover,
                                                                    )
                                                                }
                                                            } else emptyList()
                                                        } else emptyList()
                                                        val hp = HandoffPayload(
                                                            netEaseId = activeId,
                                                            title = title,
                                                            artist = artist,
                                                            album = album,
                                                            durationMs = duration,
                                                            coverUrl = normalizedCover,
                                                            positionMs = position.value,
                                                            queueTracks = upcomingQueue,
                                                        )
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
                                                    ?: (if (!isRemote) (recentExternalTracks[local.mediaId] ?: currentExternalTrack) else null)?.let { ext ->
                                                        downloadStatuses[NetEaseDownloadRepository.externalTrackId(ext.mediaId)]
                                                            ?: DownloadStatus.NotDownloaded
                                                    },
                                                onDownloadCurrent = if (activeDirect != null || (!isRemote && (recentExternalTracks[local.mediaId] ?: currentExternalTrack) != null)) {
                                                    {
                                                        val targetDirect = activeDirect
                                                        val targetExt = if (!isRemote) (recentExternalTracks[local.mediaId] ?: currentExternalTrack) else null
                                                        val targetName = targetDirect?.title ?: targetExt?.title ?: title
                                                        val dlQuality = customization.downloadQuality
                                                        Toast.makeText(context, "开始下载《$targetName》…", Toast.LENGTH_SHORT).show()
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
                                                            if (res.isSuccess) {
                                                                reload()
                                                                Toast.makeText(context, "已下载《$targetName》到本地", Toast.LENGTH_SHORT).show()
                                                            } else {
                                                                Toast.makeText(
                                                                    context,
                                                                    res.exceptionOrNull()?.message ?: "下载失败，请稍后重试",
                                                                    Toast.LENGTH_SHORT,
                                                                ).show()
                                                            }
                                                        }
                                                    }
                                                } else null,
                                            )
                                        }
                                        PlayerOverlay.DOWNLOAD_QUALITY -> {
                                            val activeDirect = if (!isRemote && local.isNetEaseDirect) currentNetEaseTrack else null
                                            val currentExt = if (!isRemote) (recentExternalTracks[local.mediaId] ?: currentExternalTrack) else null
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
                                                    netEaseDirect.setQuality(opt.quality)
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
                                                onMoveItem = { from, to ->
                                                    if (playerConnection.moveQueueItem(from, to)) {
                                                        queueNonce++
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
                                                onSelectLyricAnimStyle = { style ->
                                                    val next = customization.copy(lyricAnimationStyle = style)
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
                                            val remoteOverride = remotePosterOverrideTrack
                                            val activeCloudId = remoteOverride?.cloudSongId
                                                ?: (if (!isRemote && local.isNetEaseDirect) currentNetEaseTrack?.id else null)
                                                ?: activeCloudSongId?.takeIf { it > 0L }
                                            val activeExtTrack = remoteOverride?.externalTrack
                                                ?: if (!isRemote) (recentExternalTracks[local.mediaId] ?: currentExternalTrack) else null
                                            val useOnboardingPosterDemo = remoteOverride == null && showOnboarding && effectiveLyric == null
                                            val posterTitle = remoteOverride?.title
                                                ?: if (useOnboardingPosterDemo && (title.isBlank() || title == "选择一首歌")) "云腕音乐" else title
                                            val posterArtist = remoteOverride?.artist
                                                ?: if (useOnboardingPosterDemo && artist.isBlank()) "歌词海报与实况演示" else artist
                                            LyricSharePosterPage(
                                                title = posterTitle,
                                                artist = posterArtist,
                                                artwork = remoteOverride?.artwork ?: themeArtwork,
                                                lyrics = remoteOverride?.lyrics ?: if (useOnboardingPosterDemo) OnboardingDemoLyrics else effectiveLyric,
                                                positionMs = remoteOverride?.positionMs ?: if (useOnboardingPosterDemo) 8_000L else position.value,
                                                cloudSongId = activeCloudId,
                                                localTrackUri = remoteOverride?.localTrackUri ?: if (isRemote) null else localTrackUri,
                                                repository = netEaseDirect,
                                                externalTrack = activeExtTrack,
                                                externalRepository = externalMusic,
                                                simplifyTraditional = lyricSimplify,
                                                lyricOffsetMs = remember(posterTitle, posterArtist, lyricOffset, songLyricOffsetNonce) {
                                                    songLyricOffsetPrefs.getInt("${posterTitle}_${posterArtist}", lyricOffset).coerceIn(-10_000, 10_000).toLong()
                                                },
                                                initialStyle = pendingPosterInitialStyle,
                                                coverUrl = (currentNetEaseTrack?.coverUrl?.takeIf { it.isNotBlank() }
                                                    ?: activeExtTrack?.coverUrl?.takeIf { it.isNotBlank() }
                                                    ?: local.artworkUri?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                                                    ?: "").let { u -> if (u.startsWith("http://")) "https://" + u.removePrefix("http://") else u },
                                                remotePosterRequest = activeRemotePosterRequest,
                                                remoteSourceLabel = remoteOverride?.sourceLabel.orEmpty(),
                                                onRemotePosterConsumed = { activeRemotePosterRequest = null },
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
                    if (isPhone && hasActiveTrack && currentRoute != "home" && currentRoute != "cloud_home" && playerOverlay == PlayerOverlay.NONE) {
                        var miniSwipeX by remember { mutableFloatStateOf(0f) }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .widthIn(max = 520.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                                .pointerInput(isRemote) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { miniSwipeX = 0f },
                                        onHorizontalDrag = { _, dragAmount -> miniSwipeX += dragAmount },
                                        onDragEnd = {
                                            when {
                                                miniSwipeX < -72f -> if (isRemote) CloudSessionBridge.next() else playerConnection.next()
                                                miniSwipeX > 72f -> if (isRemote) CloudSessionBridge.previous() else playerConnection.previous()
                                            }
                                            miniSwipeX = 0f
                                        },
                                    )
                                }
                                .clickable {
                                    homePage = 1
                                    navController.popBackStack("home", inclusive = false)
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Cover(
                                    artwork = themeArtwork,
                                    modifier = Modifier.size(40.dp),
                                    title = title,
                                    artist = artist,
                                    cornerRadius = 10.dp,
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        title.ifBlank { "云腕音乐" },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        artist.ifBlank { "左右滑动切歌 · 点击返回播放页" },
                                        fontSize = 11.sp,
                                        color = Secondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                val miniPlaying = if (isRemote) remote.playing else local.playing
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.90f))
                                        .clickable {
                                            if (isRemote) CloudSessionBridge.toggle() else playerConnection.toggle()
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        if (miniPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (miniPlaying) "暂停" else "播放",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .clickable {
                                            if (isRemote) CloudSessionBridge.next() else playerConnection.next()
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Rounded.SkipNext,
                                        contentDescription = "下一首",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp),
                                    )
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
                    LaunchedEffect(showOnboarding, showStartupDisclaimer) {
                        if (showOnboarding || showStartupDisclaimer) return@LaunchedEffect
                        com.cloudwrist.music.data.FestivalThemeManager.ensureCacheLoaded(context)
                        com.cloudwrist.music.data.FestivalThemeManager.syncHotUpdate(context, force = false)
                        val cat = com.cloudwrist.music.data.FestivalThemeManager.state.value
                        val cal = java.util.Calendar.getInstance()
                        val y = cal.get(java.util.Calendar.YEAR)
                        val m = cal.get(java.util.Calendar.MONTH) + 1
                        val d = cal.get(java.util.Calendar.DAY_OF_MONTH)
                        val todayFest = com.cloudwrist.music.data.FestivalPosterEngine.resolveActiveFestival(cat.themes, y, m, d)
                        if (todayFest != null && !com.cloudwrist.music.data.FestivalGreetingPrefs.hasShown(context, todayFest.id, y)) {
                            activeGreetingFestival = todayFest
                            activeGreetingZodiac = com.cloudwrist.music.data.FestivalPosterEngine.resolveDisplayZodiac(todayFest, y, m, d, cat.yearlyOverrides)
                            greetingIsManualPreview = false
                        }
                    }
                    var prevLocalPlayingForBt by remember { mutableStateOf(false) }
                    LaunchedEffect(local.playing, isPhone, isRemote) {
                        val startedNow = local.playing && !prevLocalPlayingForBt
                        prevLocalPlayingForBt = local.playing
                        if (startedNow && !isPhone && !isRemote && !wearBtReminderDismissed) {
                            if (!hasWearExternalAudioOutput(context)) {
                                showWearBtReminder = true
                            }
                        }
                    }
                    val greetingFest = activeGreetingFestival
                    if (greetingFest != null && !showOnboarding && !showStartupDisclaimer && currentRoute == "home") {
                        FestivalLaunchGreetingOverlay(
                            isPhone = isPhone,
                            festival = greetingFest,
                            zodiac = activeGreetingZodiac,
                            artwork = themeArtwork,
                            songTitle = title.takeIf { it.isNotBlank() && it != "选择一首歌" } ?: "云腕音乐",
                            songArtist = artist.ifBlank { "云起指尖，声落腕间" },
                            onTryPoster = {
                                if (!greetingIsManualPreview) {
                                    val y = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
                                    com.cloudwrist.music.data.FestivalGreetingPrefs.markShown(context, greetingFest.id, y)
                                }
                                activeGreetingFestival = null
                                pendingPosterInitialStyle = PosterBackgroundStyle.FESTIVAL
                                homePage = 1
                                playerOverlay = PlayerOverlay.LYRIC_POSTER
                            },
                            onDismiss = {
                                if (!greetingIsManualPreview) {
                                    val y = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
                                    com.cloudwrist.music.data.FestivalGreetingPrefs.markShown(context, greetingFest.id, y)
                                }
                                activeGreetingFestival = null
                            },
                        )
                    }
                    if (showWearBtReminder && !isPhone && currentRoute == "home") {
                        WearBluetoothReminderOverlay(
                            onOpenBluetooth = {
                                showWearBtReminder = false
                                runCatching {
                                    context.startActivity(
                                        android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                                            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                        },
                                    )
                                }
                            },
                            onContinueOnWatch = {
                                wearBtReminderDismissed = true
                                showWearBtReminder = false
                            },
                        )
                    }
                    if (showOnboarding && currentRoute == "home") {
                        OnboardingGuideOverlay(
                            isPhone = isPhone,
                            mode = onboardingMode,
                            appVersion = appVersionName,
                            includeDisclaimer = showStartupDisclaimer && onboardingMode == OnboardingMode.FIRST_INSTALL,
                            currentHomePage = homePage,
                            currentVolume = musicVolume.current.toFloat(),
                            rotaryAction = customization.rotaryAction,
                            currentPlayerOverlay = playerOverlay,
                            libraryNetEaseMode = libraryNetEaseMode,
                            onNavigateHomePage = { page -> homePage = page },
                            onSetPlayerOverlay = { overlay -> playerOverlay = overlay },
                            onEnsureLocalLibrary = { libraryNetEaseMode = false },
                            onDisclaimerConfirmed = { dontShowAgain ->
                                if (dontShowAgain) {
                                    hideStartupDisclaimer = true
                                    preferences.edit().putBoolean("hide_startup_disclaimer", true).apply()
                                }
                                showStartupDisclaimer = false
                            },
                            onFinish = {
                                showOnboarding = false
                                val editor = preferences.edit()
                                if (!onboardingCompleted) {
                                    onboardingCompleted = true
                                    editor.putBoolean("onboarding_completed_v1", true)
                                }
                                if (appVersionCode > 0L && lastSeenVersionCode < appVersionCode) {
                                    lastSeenVersionCode = appVersionCode
                                    editor.putLong("last_seen_version_code", appVersionCode)
                                }
                                editor.apply()
                            },
                        )
                    } else if (showStartupDisclaimer) {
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

private const val WATCH_FLUID_AGSL = """
uniform float2 uRes;
uniform float uPhase;
uniform float uOrbit;
uniform float uIntensity;
uniform float uScrim;
uniform float3 uTone;
uniform float3 uContainer;
uniform float3 uAccent;
uniform float3 uSecondary;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uRes, float2(1.0));
    float p = uPhase;
    float2 c1 = float2(0.42, 0.28) + float2(sin(p), cos(p * 0.85)) * uOrbit;
    float2 c2 = float2(0.82, 0.76) + float2(cos(p * 1.15 + 1.2), sin(p * 0.9 + 2.1)) * uOrbit;
    float2 c3 = float2(0.18, 0.82) + float2(sin(p * 0.7 + 3.4), cos(p * 1.1 + 0.6)) * uOrbit;

    float d1 = clamp(1.0 - length(uv - c1) / 0.98, 0.0, 1.0);
    float d2 = clamp(1.0 - length(uv - c2) / 0.86, 0.0, 1.0);
    float d3 = clamp(1.0 - length(uv - c3) / 0.80, 0.0, 1.0);

    float3 col = float3(0.039, 0.043, 0.055);
    float3 g1 = mix(uContainer * 0.55, uTone, smoothstep(0.0, 0.65, d1));
    col = mix(col, g1, d1 * d1 * 0.84 * uIntensity);
    col += uAccent * (d2 * d2 * 0.42 * uIntensity);
    col += uSecondary * (d3 * d3 * 0.36 * uIntensity);

    // Legibility scrim + subtle outer bezel vignette in the same single GPU pass
    col = mix(col, float3(0.039, 0.043, 0.055), uScrim);
    float vig = smoothstep(0.40, 0.62, length(uv - float2(0.5, 0.5)));
    col *= (1.0 - vig * 0.26);
    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""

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
        (customization.coverDuration * 2).coerceIn(260, 520)
    } else 0
    // Keep State<Color> handles (read ONLY inside Draw phase -> ZERO recompositions per frame on track switch!)
    val toneState = animateColorAsState(LocalCoverTone.current, tween(colorDuration), label = "backdrop-tone")
    val primaryContainerState = animateColorAsState(colors.primaryContainer, tween(colorDuration), label = "backdrop-primary-container")
    val accentState = animateColorAsState(Accent, tween(colorDuration), label = "backdrop-accent")
    val secondaryToneState = animateColorAsState(LocalSecondaryCoverTone.current, tween(colorDuration), label = "backdrop-secondary")

    if (LocalReducedMotion.current || mode == BackdropMode.PLAIN) {
        Box(
            Modifier.fillMaxSize().drawBehind {
                val subtleWash = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to primaryContainerState.value.copy(alpha = 0.34f),
                        0.70f to Color.Transparent,
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.32f),
                    radius = size.maxDimension * 0.82f,
                )
                drawRect(subtleWash)
            },
        )
        return
    }

    val coverLum = LocalCoverLuminance.current
    val brightCoverBoost = ((coverLum - 0.38f).coerceAtLeast(0f) * 0.56f).coerceIn(0f, 0.34f)
    val legibilityScrim = when (mode) {
        BackdropMode.PLAIN -> 0.84f
        BackdropMode.FLUID -> (0.28f - strength * 0.14f + brightCoverBoost * 0.7f).coerceIn(0.16f, 0.58f)
        BackdropMode.BLUR -> (0.52f - strength * 0.28f + brightCoverBoost).coerceIn(0.26f, 0.78f)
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
            val adaptivePhoneScrim = (0.14f + ((coverLum - 0.42f).coerceAtLeast(0f) * 0.48f)).coerceIn(0.14f, 0.44f)
            Box(Modifier.fillMaxSize()) {
                AppleMusicFluidMeshBackground(
                    tone = toneState.value,
                    secondaryTone = secondaryToneState.value,
                    primaryContainer = primaryContainerState.value,
                    accent = accentState.value,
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Single-pass AGSL RuntimeShader on Wear OS 4+/5/6: 1 GPU draw call, 0 recompositions, 0 allocations/frame!
            val watchShader = remember { runCatching { android.graphics.RuntimeShader(WATCH_FLUID_AGSL) }.getOrNull() }
            if (watchShader != null) {
                val watchBrush = remember(watchShader) { androidx.compose.ui.graphics.ShaderBrush(watchShader) }
                Box(
                    Modifier.fillMaxSize().drawBehind {
                        val t = toneState.value
                        val pc = primaryContainerState.value
                        val ac = accentState.value
                        val sc = secondaryToneState.value
                        watchShader.setFloatUniform("uRes", size.width, size.height)
                        watchShader.setFloatUniform("uPhase", if (staticFluid) 0f else phase.value)
                        watchShader.setFloatUniform("uOrbit", if (staticFluid) 0f else orbitScale)
                        watchShader.setFloatUniform("uIntensity", fluidIntensity)
                        watchShader.setFloatUniform("uScrim", legibilityScrim)
                        watchShader.setFloatUniform("uTone", t.red, t.green, t.blue)
                        watchShader.setFloatUniform("uContainer", pc.red, pc.green, pc.blue)
                        watchShader.setFloatUniform("uAccent", ac.red, ac.green, ac.blue)
                        watchShader.setFloatUniform("uSecondary", sc.red, sc.green, sc.blue)
                        drawRect(watchBrush)
                    },
                )
                return
            }
        }
        Box(
            Modifier.fillMaxSize().drawBehind {
                val r1 = size.maxDimension * 0.98f
                val r2 = size.maxDimension * 0.86f
                val r3 = size.maxDimension * 0.80f
                val c1 = Offset(size.width * 0.42f, size.height * 0.28f)
                val c2 = Offset(size.width * 0.82f, size.height * 0.76f)
                val c3 = Offset(size.width * 0.18f, size.height * 0.82f)
                val primaryGlow = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to toneState.value.copy(alpha = 0.84f * fluidIntensity),
                        0.50f to primaryContainerState.value.copy(alpha = 0.48f * fluidIntensity),
                        1.0f to Color.Transparent,
                    ),
                    center = c1,
                    radius = r1,
                )
                val accentField = Brush.radialGradient(
                    listOf(accentState.value.copy(alpha = 0.46f * fluidIntensity), Color.Transparent),
                    center = c2,
                    radius = r2,
                )
                val secondaryField = Brush.radialGradient(
                    listOf(secondaryToneState.value.copy(alpha = 0.40f * fluidIntensity), Color.Transparent),
                    center = c3,
                    radius = r3,
                )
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
            },
        )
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
internal fun MaterialSurface(modifier: Modifier = Modifier, selected: Boolean = false, content: @Composable () -> Unit) {
    val isPhone = LocalIsPhone.current
    val shape = RoundedCornerShape(if (isPhone) 22.dp else OptionCorner)
    val fill = optionFill(selected)
    Box(Modifier.clip(shape).then(modifier).clip(shape).background(fill)) { content() }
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
    val reduced = LocalReducedMotion.current
    val isPhone = LocalIsPhone.current
    val animAllowed = enabled && !reduced && customization.animationsEnabled
    val skipTiltDir = when (icon) {
        Icons.Rounded.SkipPrevious -> -1f
        Icons.Rounded.SkipNext -> 1f
        else -> 0f
    }
    // Lightweight single GPU-phase animation without competing LaunchedEffects or per-frame shape morphing
    val pressProgress by animateFloatAsState(
        targetValue = if (pressed && animAllowed) 1f else 0f,
        animationSpec = if (!animAllowed) snap() else if (pressed) tween(65, easing = FastOutSlowInEasing) else tween(140, easing = FastOutSlowInEasing),
        label = "icon-press",
    )
    val colors = if (mediaAction) IconButtonDefaults.filledIconButtonColors(
        containerColor = MaterialTheme.colorScheme.secondary, contentColor = MaterialTheme.colorScheme.onSecondary
    ) else if (primary || selected) IconButtonDefaults.filledIconButtonColors(
        containerColor = Accent, contentColor = MaterialTheme.colorScheme.onPrimary
    ) else IconButtonDefaults.filledTonalIconButtonColors(
        containerColor = LocalSurfaceTone.current.copy(alpha = 0.82f),
        contentColor = Color.White,
    )
    val iconTint = if (mediaAction) MaterialTheme.colorScheme.onSecondary
        else if (primary || selected) MaterialTheme.colorScheme.onPrimary else Color.White
    val iconSize = if (primary) 30.dp else 23.dp
    FilledIconButton(
        onClick = {
            haptics.tap()
            onClick()
        },
        enabled = enabled,
        modifier = Modifier.size(size).graphicsLayer {
            val s = 1f - 0.10f * pressProgress
            scaleX = s
            scaleY = s
        },
        interactionSource = interaction,
        // Avoid Wear M3 per-frame RoundedPolygon morphing on Watch skip buttons (major source of frame drops)
        shapes = if (primary && isPhone && animAllowed) IconButtonDefaults.animatedShapes() else IconButtonDefaults.shapes(),
        colors = colors,
        border = null,
    ) {
        if (skipTiltDir != 0f) {
            Icon(
                icon,
                label,
                Modifier.size(iconSize).graphicsLayer {
                    translationX = skipTiltDir * 2.5.dp.toPx() * pressProgress
                },
                tint = iconTint,
            )
        } else {
            AnimatedContent(icon, transitionSpec = { fadeIn(tween(iconFade)) togetherWith fadeOut(tween(iconFade)) }, label = "icon") {
                Icon(
                    it,
                    label,
                    Modifier.size(iconSize),
                    tint = iconTint,
                )
            }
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
        Row(
            modifier = modifier
                .heightIn(min = if (songRow) 64.dp else 60.dp)
                .graphicsLayer {
                    val s = holdScale.value
                    scaleX = s
                    scaleY = s
                }
                .clip(phoneShape)
                .drawBehind { drawRect(fillState.value) }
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
    val idleCorner = if (songRow) SongCorner else OptionCorner
    val pressedCorner = if (songRow) SongPressedCorner else OptionPressedCorner
    val cornerMorph = remember { Animatable(0f) }
    val morphActive = (activePress || tapFlash) && !reduced && customization.animationsEnabled
    LaunchedEffect(morphActive, reduced) {
        val target = if (morphActive) 1f else 0f
        if (reduced) {
            cornerMorph.snapTo(target)
        } else {
            cornerMorph.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.56f, stiffness = 540f),
            )
        }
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
                val idlePx = idleCorner.toPx()
                val pressedPx = pressedCorner.toPx()
                val r = (idlePx + (pressedPx - idlePx) * cornerMorph.value).coerceAtLeast(0f)
                shape = RoundedCornerShape(r)
                clip = true
            }
            .semantics { this.selected = selected },
        shape = androidx.compose.ui.graphics.RectangleShape,
        interactionSource = interaction,
        transformation = transformation,
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = fillState.value, contentColor = Foreground),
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
    idleAppIcon: Boolean = false,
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
        } else if (idleAppIcon) {
            Image(
                painter = painterResource(id = R.drawable.ic_about_app_icon),
                contentDescription = "云腕音乐",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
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
    // Continuous monotonic clock with incommensurate harmonics + exponential smoothing:
    // zero loop seam, zero jump/snap, and organic non-repetitive bar motion.
    val barHeights = remember { androidx.compose.runtime.mutableStateListOf(0.32f, 0.56f, 0.42f, 0.28f) }
    LaunchedEffect(animate) {
        if (!animate) {
            val rest = floatArrayOf(0.30f, 0.52f, 0.38f, 0.24f)
            for (i in rest.indices) barHeights[i] = rest[i]
            return@LaunchedEffect
        }
        var tSec = 0.0
        var lastNanos = 0L
        val freqsA = doubleArrayOf(4.13, 5.71, 6.89, 4.97)
        val freqsB = doubleArrayOf(7.43, 9.19, 10.61, 8.27)
        val freqsC = doubleArrayOf(1.618, 2.236, 1.914, 2.618)
        val phases = doubleArrayOf(0.4, 2.1, 4.3, 5.7)
        while (true) {
            androidx.compose.runtime.withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016 else ((frameNanos - lastNanos) / 1_000_000_000.0).coerceIn(0.0, 0.05)
                lastNanos = frameNanos
                tSec += dt
                val alpha = (1.0 - kotlin.math.exp(-dt * 14.0)).toFloat().coerceIn(0.05f, 0.45f)
                for (i in 0 until 4) {
                    val primary = sin(tSec * freqsA[i] + phases[i])
                    val harmonic = 0.52 * sin(tSec * freqsB[i] + phases[i] * 1.7 + 1.1)
                    val envelope = 0.65 + 0.35 * sin(tSec * freqsC[i] + i * 1.37)
                    val raw = ((0.5 + 0.33 * (primary + harmonic)) * envelope).toFloat()
                    val target = (0.18f + raw.coerceIn(0f, 1f) * 0.78f).coerceIn(0.18f, 0.96f)
                    barHeights[i] = barHeights[i] + (target - barHeights[i]) * alpha
                }
            }
        }
    }

    Canvas(modifier.semantics { contentDescription = if (playing) "正在播放" else "已暂停" }) {
        val barCount = 4
        val gap = size.width * 0.11f
        val barWidth = (size.width - gap * (barCount - 1)) / barCount
        val corner = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f, barWidth / 2f)
        for (i in 0 until barCount) {
            val hFrac = barHeights[i].coerceIn(0.18f, 0.96f)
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
private fun WatchPlayerBottomPills(
    reduced: Boolean,
    openVolume: () -> Unit,
    openOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val volInteraction = remember { MutableInteractionSource() }
    val optInteraction = remember { MutableInteractionSource() }
    val volPressed by volInteraction.collectIsPressedAsState()
    val optPressed by optInteraction.collectIsPressedAsState()
    val volAnim = remember { Animatable(0f) }
    val optAnim = remember { Animatable(0f) }
    val spatialSpec = if (reduced) snap<Float>() else MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    LaunchedEffect(volPressed, reduced) {
        val target = if (volPressed && !reduced) 1f else 0f
        if (reduced) volAnim.snapTo(target) else volAnim.animateTo(target, spatialSpec)
    }
    LaunchedEffect(optPressed, reduced) {
        val target = if (optPressed && !reduced) 1f else 0f
        if (reduced) optAnim.snapTo(target) else optAnim.animateTo(target, spatialSpec)
    }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledIconButton(
            onClick = openVolume,
            modifier = Modifier.weight(1f).height(46.dp).graphicsLayer {
                val vp = volAnim.value
                val op = optAnim.value
                transformOrigin = TransformOrigin(0f, 0.5f)
                scaleX = (1f + 0.14f * vp - 0.14f * op).coerceIn(0.84f, 1.18f)
                scaleY = 1f - 0.04f * vp
            },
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
            modifier = Modifier.weight(1f).height(46.dp).onboardingTarget("player_options").graphicsLayer {
                val vp = volAnim.value
                val op = optAnim.value
                transformOrigin = TransformOrigin(1f, 0.5f)
                scaleX = (1f + 0.14f * op - 0.14f * vp).coerceIn(0.84f, 1.18f)
                scaleY = 1f - 0.04f * op
            },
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
}

@Composable
private fun PlayerPage(title: String, artist: String, artwork: Bitmap?, playing: Boolean, position: State<Long>, duration: Long,
                       toggle: () -> Unit, previous: () -> Unit, next: () -> Unit,
                       openVolume: () -> Unit, openProgress: () -> Unit, openOptions: () -> Unit, inputActive: Boolean,
                       sourceBadge: String? = null, playbackError: String? = null, onDismissError: () -> Unit = {},
                       seek: (Long) -> Unit = {}, canSeek: Boolean = false, artworkKey: String = "", openQualityPicker: (() -> Unit)? = null,
                       watchVolume: MusicVolume? = null) {
    LaunchedEffect(playbackError) {
        if (!playbackError.isNullOrBlank()) {
            delay(4_000)
            onDismissError()
        }
    }
    val haptics = rememberWatchHaptics()
    val isPhone = LocalIsPhone.current
    var trackDirection by remember { mutableIntStateOf(1) }
    var lastDirActionMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(isPhone, lastDirActionMs) {
        if (isPhone && lastDirActionMs > 0L) {
            delay(450L)
            lastDirActionMs = 0L
        }
    }
    val previousTrack = {
        haptics.tap()
        trackDirection = -1
        if (isPhone) lastDirActionMs = SystemClock.uptimeMillis()
        previous()
    }
    val nextTrack = {
        haptics.tap()
        trackDirection = 1
        if (isPhone) lastDirActionMs = SystemClock.uptimeMillis()
        next()
    }
    val togglePlayback = {
        haptics.confirm()
        toggle()
    }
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
    val effectiveWatchVolume = watchVolume ?: rememberMusicVolume()
    val useSamsungNativeBezelVolume = isSamsungWatchDevice(isPhone = false) &&
        rotaryAction == RotaryAction.VOLUME
    BoxWithConstraints(Modifier.fillMaxSize().rotaryControl(
        enabled = inputActive,
        onActivate = when {
            useSamsungNativeBezelVolume -> null
            rotaryAction == RotaryAction.VOLUME -> openVolume
            else -> openProgress
        },
        onSteps = { steps ->
            if (useSamsungNativeBezelVolume) effectiveWatchVolume.adjust(steps, showSystemUi = true)
        },
    )) {
        val customization = LocalUiCustomization.current
        val reduced = LocalReducedMotion.current
        val coverMotion = if (reduced) snap<IntOffset>() else tween<IntOffset>(
            durationMillis = motionDuration(customization.coverDuration).coerceIn(180, 260),
            easing = FastOutSlowInEasing,
        )
        val coverFade = motionDuration(customization.coverDuration).coerceIn(140, 220)
        val compact = maxWidth < 210.dp
        val metadataWidth = maxWidth * 0.80f
        // Zero-delay track switch on Watch (Watch player renders metadata only, never stalls 180ms waiting on artwork!)
        val trackKey = remember(title, artist) { "$title\u0000$artist" }
        AnimatedContent(
            targetState = trackKey,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = maxHeight * if (compact) 0.13f else 0.15f).width(metadataWidth),
            transitionSpec = {
                val direction = trackDirection
                ((slideInHorizontally(coverMotion) { width -> direction * width * customization.slideDistance / 100 } +
                    fadeIn(tween(coverFade))) togetherWith
                    (slideOutHorizontally(coverMotion) { width -> -direction * width * customization.slideDistance / 100 } +
                        fadeOut(tween(coverFade)))).using(null)
            },
            label = "track-metadata-transition",
        ) { key ->
            val trackTitle = key.substringBefore('\u0000')
            val trackArtist = key.substringAfter('\u0000')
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
        WatchPlayerBottomPills(
            reduced = reduced,
            openVolume = openVolume,
            openOptions = openOptions,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = maxOf(maxHeight * if (compact) 0.12f else 0.14f, 22.dp))
                .widthIn(min = 120.dp, max = 148.dp)
                .fillMaxWidth(0.64f),
        )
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
        val isLandscapeOrWide = maxWidth >= 560.dp && maxWidth > maxHeight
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
        val isIdlePlayer = safeArtwork == null && !playing && (title.isBlank() || title == "选择一首歌")
        val waitLoading = safeArtwork == null && !showFallbackCover && !isIdlePlayer
        val audioBadge by NetEasePlaybackHost.audioBadge.collectAsStateWithLifecycle()

        if (isLandscapeOrWide) {
            val wideCoverSize = minOf(maxHeight * 0.78f, maxWidth * 0.40f, 340.dp).coerceAtLeast(140.dp)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 920.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
            ) {
                Column(
                    modifier = Modifier.weight(0.46f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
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
                    }
                    key(trackKey) {
                        Cover(
                            artwork = safeArtwork,
                            modifier = Modifier
                                .size(wideCoverSize)
                                .graphicsLayer {
                                    scaleX = coverScale
                                    scaleY = coverScale
                                },
                            title = title,
                            artist = artist,
                            cornerRadius = 24.dp,
                            loadingPlaceholder = waitLoading,
                            idleAppIcon = isIdlePlayer,
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(0.54f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            title,
                            fontSize = 20.sp,
                            lineHeight = 25.sp,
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        IconControl(Icons.Rounded.SkipPrevious, "上一首", previous, mediaAction = true)
                        MediaPlaybackButton(position, duration, playing, toggle, diameter = 68.dp, active = visible)
                        IconControl(Icons.Rounded.SkipNext, "下一首", next, mediaAction = true)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().widthIn(max = 290.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = openVolume,
                            modifier = Modifier.weight(1f).height(42.dp),
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.90f),
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            ),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("音量", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        FilledTonalButton(
                            onClick = openOptions,
                            modifier = Modifier.weight(1f).height(42.dp).onboardingTarget("player_options"),
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.90f),
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            ),
                        ) {
                            Icon(Icons.Rounded.Tune, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("选项", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        } else {
            val coverSize = minOf(maxWidth * 0.86f, maxHeight * 0.46f, 360.dp).coerceAtLeast(136.dp)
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

                // Large rounded-square album artwork: show 云腕音乐 app icon immediately when idle (no music playing)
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
                        idleAppIcon = isIdlePlayer,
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
                        modifier = Modifier.weight(1f).height(46.dp).onboardingTarget("player_options"),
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
    val tint = Color.White.copy(alpha = 0.92f)
    Row(
        modifier = Modifier
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick,
                    )
                } else Modifier,
            )
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        // Official Dolby Double-D geometric mark (borderless, true semicircular arcs)
        Canvas(modifier = Modifier.size(width = 16.dp, height = 10.5.dp)) {
            val w = size.width
            val h = size.height
            val r = h / 2f
            val centerGap = (w * 0.085f).coerceAtLeast(1f)
            val halfW = (w - centerGap) / 2f
            val stemW = (halfW - r).coerceAtLeast(0.6f)
            val leftPath = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, 0f)
                lineTo(stemW, 0f)
                arcTo(
                    rect = androidx.compose.ui.geometry.Rect(
                        left = stemW - r,
                        top = 0f,
                        right = stemW + r,
                        bottom = h,
                    ),
                    startAngleDegrees = -90f,
                    sweepAngleDegrees = 180f,
                    forceMoveTo = false,
                )
                lineTo(0f, h)
                close()
            }
            val rightInnerX = w - stemW
            val rightPath = androidx.compose.ui.graphics.Path().apply {
                moveTo(w, 0f)
                lineTo(rightInnerX, 0f)
                arcTo(
                    rect = androidx.compose.ui.geometry.Rect(
                        left = rightInnerX - r,
                        top = 0f,
                        right = rightInnerX + r,
                        bottom = h,
                    ),
                    startAngleDegrees = -90f,
                    sweepAngleDegrees = -180f,
                    forceMoveTo = false,
                )
                lineTo(w, h)
                close()
            }
            drawPath(leftPath, color = tint)
            drawPath(rightPath, color = tint)
        }
        Text(
            text = androidx.compose.ui.text.buildAnnotatedString {
                pushStyle(
                    androidx.compose.ui.text.SpanStyle(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.25.sp,
                    ),
                )
                append("Dolby ")
                pop()
                pushStyle(
                    androidx.compose.ui.text.SpanStyle(
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.2.sp,
                    ),
                )
                append("Atmos")
                pop()
            },
            fontSize = 11.sp,
            color = tint,
            style = androidx.compose.ui.text.TextStyle(
                shadow = androidx.compose.ui.graphics.Shadow(
                    color = Color.Black.copy(alpha = 0.32f),
                    offset = Offset(0f, 1f),
                    blurRadius = 3f,
                ),
            ),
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
internal fun CollapsibleMoreHeader(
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

// PlaybackOptionsPage & LyricSourcePickerPage modularized into PlaybackOptionsPages.kt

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
    onSelectLyricAnimStyle: ((LyricAnimationStyle) -> Unit)? = null,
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
                     onDeleteSongs: (List<Song>) -> Unit = {},
                     suppressPageHaptics: Boolean = false) {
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
                // Suppress intermediate page haptics during multi-page Dock jumps & onboarding tutorial
                if (programmaticTarget == null && !suppressPageHaptics) {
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
                val phoneFling = FoundationPagerDefaults.flingBehavior(
                    state = foundationPager,
                    pagerSnapDistance = PagerSnapDistance.atMost(1),
                    snapPositionalThreshold = 0.48f,
                )
                FoundationHorizontalPager(
                    state = foundationPager,
                    flingBehavior = phoneFling,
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
                            onSelectLyricAnimStyle = onSelectLyricAnimStyle,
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
                        .padding(bottom = 14.dp, start = 20.dp, end = 20.dp)
                        .onboardingTarget("phone_dock"),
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

    val pagerState = rememberFoundationPagerState(initialPage = selectedPage.coerceIn(0, 2)) { 3 }
    var lastReportedPage by remember { mutableIntStateOf(selectedPage.coerceIn(0, 2)) }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.distinctUntilChanged().collect { page ->
            lastReportedPage = page
            currentOnPageChange(page)
        }
    }
    LaunchedEffect(selectedPage) {
        val target = selectedPage.coerceIn(0, 2)
        if (target != lastReportedPage && target != pagerState.currentPage && !pagerState.isScrollInProgress) {
            lastReportedPage = target
            if (reduced) pagerState.scrollToPage(target) else pagerState.animateScrollToPage(target)
        }
    }

    var lastHapticPage by remember { mutableIntStateOf(pagerState.currentPage) }
    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage != lastHapticPage) {
            lastHapticPage = pagerState.currentPage
            if (!suppressPageHaptics) pagerHaptics.step()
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

    // Identical FoundationHorizontalPager & fling physics to Phone:
    // - 1:1 finger tracking with 50% snap threshold (never prematurely snaps before halfway)
    // - Zero AnimatedPage full-screen offscreen circular-clip re-rasterization per drag frame
    // - Zero isScrollInProgress / targetPage recomposition stalls on touch-down
    val watchFling = FoundationPagerDefaults.flingBehavior(
        state = pagerState,
        pagerSnapDistance = PagerSnapDistance.atMost(1),
        snapPositionalThreshold = 0.50f,
        snapAnimationSpec = if (reduced) snap() else spring(dampingRatio = 0.88f, stiffness = 460f),
    )

    val dotSelectedColor = MaterialTheme.colorScheme.primary
    val dotUnselectedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)
    Box(Modifier.fillMaxSize()) {
        FoundationHorizontalPager(
            state = pagerState,
            flingBehavior = watchFling,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
        ) { panel ->
            Box(Modifier.fillMaxSize()) {
                when (panel) {
                    0 -> {
                        val libraryVisible = controlsActive && pagerState.currentPage == 0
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
                        watchVolume = volume,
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
                        visible = controlsActive && pagerState.currentPage == 2,
                        onRetry = onRetryLyrics,
                        onAdjustLyricOffset = onAdjustSongLyricOffset,
                        onToggleTranslation = onToggleTranslation,
                        onToggleRomanization = onToggleRomanization,
                        onSelectLyricAnimStyle = onSelectLyricAnimStyle,
                    )
                }
            }
        }
        // Zero-recomposition GPU Canvas page indicator (reads pagerState purely in Draw phase)
        Canvas(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp)
                .size(width = 34.dp, height = 6.dp),
        ) {
            val cy = size.height * 0.5f
            val baseR = 2.2.dp.toPx()
            val activeR = 2.8.dp.toPx()
            val step = 11.dp.toPx()
            val startX = size.width * 0.5f - step
            val pos = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 2f)
            for (i in 0..2) {
                val dist = kotlin.math.abs(pos - i).coerceIn(0f, 1f)
                val t = 1f - dist
                val r = baseR + (activeR - baseR) * t
                val col = lerp(dotUnselectedColor, dotSelectedColor, t)
                drawCircle(color = col, radius = r, center = Offset(startX + i * step, cy))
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
            .onboardingTarget("source_toggle")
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
    val targetModifier = modifier.onboardingTarget("source_toggle")
    if (isPhone) {
        val cardShape = RoundedCornerShape(22.dp)
        Row(
            modifier = targetModifier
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
        modifier = targetModifier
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

// HomeLibraryPanel, LibraryActionPill, and SongRow moved to HomeLibraryPanel.kt

@Composable
internal fun SectionTitle(label: String) {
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
        label = { Text(title, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        secondaryLabel = if (subtitle.isBlank()) null else { { Text(subtitle, fontSize = 10.sp, lineHeight = 14.sp, maxLines = 4, overflow = TextOverflow.Ellipsis) } },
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

// Settings pages modularized into SettingsPages.kt

@Composable
internal fun Status(icon: ImageVector, title: String, body: String, action: String? = null, click: (() -> Unit)? = null) {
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
internal fun clock(value: Long): String { val seconds = value.coerceAtLeast(0) / 1000; return "%d:%02d".format(seconds / 60, seconds % 60) }
internal fun openRemoteApp(context: Context, source: RemoteSource): Boolean {
    val intent = source.launchIntent(context) ?: return false
    return runCatching { context.startActivity(intent); true }.getOrDefault(false)
}
internal fun openNotificationAccess(context: Context): Boolean {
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
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.90f))
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.sponsor_star_zer0),
                    contentDescription = "GitHub @星澪Star_ZER0",
                    modifier = Modifier.size(38.dp).clip(CircleShape),
                    contentScale = ContentScale.Crop,
                )
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(
                        "GitHub @星澪Star_ZER0",
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "cnwearoverlay 等 Wear OS 开源项目作者",
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        color = Secondary,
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


private fun hasWearExternalAudioOutput(context: Context): Boolean {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager ?: return true
    val outputs = audioManager.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
    return outputs.any { dev ->
        when (dev.type) {
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
            android.media.AudioDeviceInfo.TYPE_USB_DEVICE -> true
            else -> if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                dev.type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    dev.type == android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER
            } else false
        }
    }
}

@Composable
private fun FestivalLaunchGreetingOverlay(
    isPhone: Boolean,
    festival: com.cloudwrist.music.data.FestivalThemeSpec,
    zodiac: com.cloudwrist.music.data.ZodiacYearTheme?,
    artwork: Bitmap?,
    songTitle: String,
    songArtist: String,
    onTryPoster: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var previewBmp by remember(festival.id, zodiac?.lunarYear) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(festival.id, zodiac?.lunarYear, artwork) {
        val sampleLines = listOf(
            com.cloudwrist.music.data.LyricLine(0L, festival.poeticTag.ifBlank { "云起指尖，声落腕间" }),
            com.cloudwrist.music.data.LyricLine(4000L, "愿今宵每一段旋律，都伴你岁岁欢愉"),
        )
        val rendered = withContext(Dispatchers.Default) {
            runCatching {
                val festCover = FestivalPosterRenderer.renderFestivalCoverArtwork(
                    theme = festival,
                    zodiac = zodiac,
                    sizePx = 360,
                )
                try {
                    LyricSharePosterRenderer.render(
                        context = context,
                        title = songTitle,
                        artist = songArtist,
                        artwork = festCover,
                        lines = sampleLines,
                        style = PosterBackgroundStyle.FESTIVAL,
                        festivalTheme = festival,
                        zodiacYear = zodiac,
                        includeTranslation = false,
                        includeRomanization = false,
                        aspectRatio = PosterAspectRatio.PORTRAIT_3_4,
                        includeQrCode = false,
                        cardShadow = true,
                        songShareUrl = buildPosterFeedbackQrUrl(PosterBackgroundStyle.FESTIVAL, festival, zodiac),
                        targetWidth = 720,
                        qrFooterFeedbackHint = false,
                    )
                } finally {
                    if (!festCover.isRecycled) festCover.recycle()
                }
            }.getOrNull()
        }
        previewBmp = rendered
    }

    val accentColor = remember(festival.accentHex) {
        Color(FestivalPosterRenderer.parseColorSafe(festival.accentHex, android.graphics.Color.rgb(232, 198, 123)))
    }
    val cardTopColor = remember(festival.bgTopHex) {
        Color(FestivalPosterRenderer.parseColorSafe(festival.bgTopHex, android.graphics.Color.rgb(34, 24, 28)))
    }
    val cardBotColor = remember(festival.bgBottomHex) {
        Color(FestivalPosterRenderer.parseColorSafe(festival.bgBottomHex, android.graphics.Color.rgb(18, 14, 18)))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(if (isPhone) 0.88f else 0.92f)
                .widthIn(max = 390.dp)
                .clip(RoundedCornerShape(if (isPhone) 28.dp else 22.dp))
                .background(Brush.verticalGradient(listOf(cardTopColor, cardBotColor)))
                .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(if (isPhone) 28.dp else 22.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (isPhone) 20.dp else 14.dp, vertical = if (isPhone) 18.dp else 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (isPhone) 10.dp else 6.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.18f))
                    .border(0.8.dp, accentColor.copy(alpha = 0.45f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            ) {
                Text(
                    text = if (festival.includeZodiacBadge && zodiac != null) {
                        "${festival.shortLabel}限定 · ${zodiac.stemBranch}${zodiac.animal}年"
                    } else {
                        "${festival.shortLabel}节日限定"
                    },
                    fontSize = if (isPhone) 11.sp else 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor,
                )
            }
            Text(
                text = festival.greetingTitle.ifBlank { festival.name },
                fontSize = if (isPhone) 20.sp else 14.sp,
                fontWeight = FontWeight.Bold,
                color = if (festival.isLight) Color(0xFF1F1C18) else Color.White,
                textAlign = TextAlign.Center,
            )
            Text(
                text = festival.greetingBody.ifBlank { festival.poeticTag },
                fontSize = if (isPhone) 13.sp else 10.sp,
                lineHeight = if (isPhone) 19.sp else 14.sp,
                color = if (festival.isLight) Color(0xFF3E3830) else Color.White.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
            )
            val bmp = previewBmp
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "节日限定海报预览",
                    modifier = Modifier
                        .fillMaxWidth(if (isPhone) 0.68f else 0.62f)
                        .aspectRatio(3f / 4f)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(if (isPhone) 0.68f else 0.62f)
                        .aspectRatio(3f / 4f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("正在绘制限定预览…", fontSize = 11.sp, color = Color.White.copy(alpha = 0.7f))
                }
            }
            Button(
                onClick = onTryPoster,
                modifier = Modifier.fillMaxWidth().height(if (isPhone) 44.dp else 36.dp),
                shape = RoundedCornerShape(999.dp),
            ) {
                Text(
                    "体验节日限定海报",
                    fontSize = if (isPhone) 14.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 14.dp, vertical = 4.dp),
            ) {
                Text(
                    "稍后再说",
                    fontSize = if (isPhone) 12.sp else 10.sp,
                    color = if (festival.isLight) Color(0xFF5A5248) else Color.White.copy(alpha = 0.68f),
                )
            }
        }
    }
}

@Composable
private fun WearBluetoothReminderOverlay(
    onOpenBluetooth: () -> Unit,
    onContinueOnWatch: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.76f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onContinueOnWatch,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF1A1E28))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                .padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Rounded.BluetoothAudio,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                "未连接蓝牙耳机",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(
                "连接蓝牙耳机可获得更佳音质并延长手表续航",
                fontSize = 10.sp,
                lineHeight = 14.sp,
                color = Color.White.copy(alpha = 0.78f),
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onOpenBluetooth,
                modifier = Modifier.fillMaxWidth().height(36.dp),
                shape = RoundedCornerShape(999.dp),
            ) {
                Text("去连接蓝牙耳机", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onContinueOnWatch)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text("仍用手表播放", fontSize = 10.sp, color = Color.White.copy(alpha = 0.68f))
            }
        }
    }
}
