package com.cloudwrist.music.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material3.*
import androidx.wear.compose.material3.lazy.transformedHeight
import com.cloudwrist.music.data.*
import com.cloudwrist.music.remote.PlaybackHandoffManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val LocalActiveStreamingPlatform = compositionLocalOf { StreamingPlatform.NETEASE }

internal fun StreamingPlatform.libraryTabLabel(): String = when (this) {
    StreamingPlatform.NETEASE -> "网易云音乐"
    StreamingPlatform.KUGOU_CONCEPT -> "酷狗概念版"
    StreamingPlatform.KUGOU_STANDARD -> "酷狗音乐"
    StreamingPlatform.QQ -> "QQ 音乐"
}

private fun decodeQrBitmapFromDataUriOrUrl(dataUri: String, fallbackUrl: String): Bitmap? {
    val cleanData = dataUri.trim()
    if (cleanData.isNotBlank()) {
        val base64Part = cleanData.substringAfter("base64,", cleanData)
        val decoded = runCatching {
            val bytes = Base64.decode(base64Part, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
        if (decoded != null) return decoded
    }
    if (fallbackUrl.isBlank()) return null
    return runCatching { QrCodeBitmap.encode(fallbackUrl, quietZone = 4) }.getOrNull()
}

private enum class PlatformSubView {
    ROOT,
    QR_LOGIN,
    SMS_LOGIN,
    PLAYLIST_TRACKS,
    DAILY_RECOMMEND,
    SEARCH_RESULTS,
}

/**
 * Kugou Concept Edition & Kugou Standard Edition (酷狗概念版 / 酷狗音乐) direct root page.
 * Unified 1:1 with NetEaseDirectRootPage interaction model on both Phone and Watch.
 */
@Composable
internal fun KugouDirectRootPage(
    repository: KugouDirectRepository,
    onPlayTrack: (PlatformTrack, List<PlatformTrack>) -> Unit,
    onSwitchToLocal: () -> Unit,
    pageVisible: Boolean = true,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isPhone = LocalIsPhone.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val edition by repository.edition.collectAsStateWithLifecycle()
    val account by repository.account.collectAsStateWithLifecycle()
    val likedHashes by repository.likedHashes.collectAsStateWithLifecycle()
    val peers by PlaybackHandoffManager.peers.collectAsStateWithLifecycle()
    val watchPeer = peers.firstOrNull { !it.isPhone }

    val platformTitle = if (edition == KugouEdition.CONCEPT) "酷狗概念版" else "酷狗音乐"

    var subView by remember { mutableStateOf(PlatformSubView.ROOT) }
    var activeTitle by remember { mutableStateOf("") }
    var playlists by remember { mutableStateOf<List<PlatformPlaylist>>(emptyList()) }
    var tracks by remember { mutableStateOf<List<PlatformTrack>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var searchFocusNonce by remember { mutableIntStateOf(0) }
    var claimingVip by remember { mutableStateOf(false) }

    LaunchedEffect(pageVisible) {
        if (!pageVisible) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            if (searchQuery.isBlank()) searching = false
        }
    }

    fun loadPlaylists() {
        scope.launch {
            loading = true
            errorMessage = null
            try {
                repository.refreshVipInfo()
                playlists = repository.fetchPlaylists()
                if (playlists.isEmpty()) errorMessage = "未获取到歌单，请检查网络"
            } catch (_: Exception) {
                errorMessage = "加载失败，请重试"
            } finally {
                loading = false
            }
        }
    }

    fun executeSearch(query: String) {
        val q = query.trim()
        if (q.isBlank()) return
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        scope.launch {
            activeTitle = "搜索：$q"
            subView = PlatformSubView.SEARCH_RESULTS
            loading = true
            tracks = repository.searchTracks(q)
            loading = false
        }
    }

    fun openDailyRecommend() {
        scope.launch {
            activeTitle = "${edition.shortLabel}每日推荐"
            subView = PlatformSubView.DAILY_RECOMMEND
            loading = true
            tracks = repository.fetchDailyRecommend()
            loading = false
        }
    }

    LaunchedEffect(account?.userId, edition) {
        if (account != null) {
            if (subView == PlatformSubView.QR_LOGIN || subView == PlatformSubView.SMS_LOGIN) {
                subView = PlatformSubView.ROOT
            }
            loadPlaylists()
        } else {
            playlists = emptyList()
            tracks = emptyList()
            if (subView != PlatformSubView.QR_LOGIN && subView != PlatformSubView.SMS_LOGIN) {
                subView = PlatformSubView.ROOT
            }
        }
    }

    BackHandler(enabled = subView != PlatformSubView.ROOT) {
        subView = PlatformSubView.ROOT
    }

    // Dedicated sub-pages matching NetEase's navigation flow
    when (subView) {
        PlatformSubView.QR_LOGIN -> {
            KugouQrLoginScreen(
                repository = repository,
                title = "${platformTitle}扫码登录",
                onBack = { subView = PlatformSubView.ROOT },
                onLoggedIn = {
                    Toast.makeText(context, "${platformTitle}登录成功", Toast.LENGTH_SHORT).show()
                    subView = PlatformSubView.ROOT
                },
                onSwitchToSms = { subView = PlatformSubView.SMS_LOGIN },
            )
            return
        }
        PlatformSubView.SMS_LOGIN -> {
            KugouSmsLoginScreen(
                repository = repository,
                title = "${platformTitle}验证码登录",
                onBack = { subView = PlatformSubView.ROOT },
                onLoggedIn = {
                    Toast.makeText(context, "${platformTitle}登录成功", Toast.LENGTH_SHORT).show()
                    subView = PlatformSubView.ROOT
                },
                onSwitchToQr = { subView = PlatformSubView.QR_LOGIN },
            )
            return
        }
        PlatformSubView.PLAYLIST_TRACKS, PlatformSubView.DAILY_RECOMMEND, PlatformSubView.SEARCH_RESULTS -> {
            PlatformTrackListScreen(
                title = activeTitle,
                tracks = tracks,
                loading = loading,
                isLiked = { t -> t.hash.lowercase() in likedHashes },
                onBack = { subView = PlatformSubView.ROOT },
                onPlay = { t -> onPlayTrack(t, tracks) },
                onToggleLike = { t ->
                    scope.launch {
                        val (_, msg) = repository.toggleLike(t)
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                },
            )
            return
        }
        PlatformSubView.ROOT -> Unit
    }

    // ==================== Logged-out root (mirrors NetEaseDirectRootPage) ====================
    if (account == null) {
        WatchList(edgeButton = {
            if (isPhone) {
                FilledTonalButton(
                    onClick = { subView = PlatformSubView.SMS_LOGIN },
                    modifier = Modifier.fillMaxWidth().widthIn(max = 360.dp).height(48.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Icon(Icons.Rounded.Sms, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("手机验证码登录", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                EdgeButton(onClick = { subView = PlatformSubView.QR_LOGIN }) {
                    Icon(Icons.Rounded.QrCodeScanner, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("扫码登录", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }) { spec ->
            item { WatchPageHeader(platformTitle, SurfaceTransformation(spec)) }
            item {
                if (isPhone) {
                    PhoneSourceSegmentedBar(
                        isNetEase = true,
                        onSelectLocal = onSwitchToLocal,
                        onSelectNetEase = {},
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                } else {
                    SourceModeTogglePill(
                        isNetEase = true,
                        label = platformTitle,
                        subtitle = "点击切到本地音乐",
                        liveDot = false,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        onClick = onSwitchToLocal,
                    )
                }
            }
            item {
                MenuRow(
                    icon = Icons.Rounded.Sms,
                    title = "手机验证码登录",
                    subtitle = "手机号 + 短信验证码直连登录",
                    click = { subView = PlatformSubView.SMS_LOGIN },
                    selected = isPhone,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
            if (isPhone) {
                item {
                    MenuRow(
                        icon = Icons.Rounded.QrCodeScanner,
                        title = "扫码登录",
                        subtitle = "使用酷狗音乐 App 扫一扫登录",
                        click = { subView = PlatformSubView.QR_LOGIN },
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            }
            item {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Rounded.Cloud, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (isPhone) "${platformTitle}直连" else "手表端${platformTitle}直连",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (edition == KugouEdition.CONCEPT) {
                            if (isPhone) "登录后可直接听歌单、每日推荐、手动领取每日免费 VIP，并一键同步登录态到手表。"
                            else "扫码或由手机一键同步登录态后，即可直连听歌单、每日推荐并支持 KRC 逐字歌词。"
                        } else {
                            if (isPhone) "登录后可直接听酷狗歌单、每日推荐与红心曲库，并一键同步登录态到手表。"
                            else "扫码或由手机一键同步登录态后，即可直连播放酷狗曲库与 KRC 逐字歌词。"
                        },
                        fontSize = if (isPhone) 12.sp else 11.sp,
                        lineHeight = if (isPhone) 18.sp else 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        return
    }

    // ==================== Logged-in root (mirrors NetEaseDirectRootPage) ====================
    val acc = account!!
    WatchList(
        compact = !isPhone,
        scrollToTopKey = searchFocusNonce,
        scrollToItemIndex = if (isPhone) 0 else 4,
        rotaryActive = pageVisible && !searching,
    ) { spec ->
        item {
            WatchPageHeader(
                title = acc.nickname,
                transformation = SurfaceTransformation(spec),
                action = ::loadPlaylists,
            )
        }
        item {
            if (isPhone) {
                PhoneSourceSegmentedBar(
                    isNetEase = true,
                    onSelectLocal = onSwitchToLocal,
                    onSelectNetEase = {},
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            } else {
                SourceModeTogglePill(
                    isNetEase = true,
                    label = platformTitle,
                    subtitle = "点击切到本地音乐",
                    liveDot = true,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    onClick = onSwitchToLocal,
                )
            }
        }
        // Highlighted hero SurfaceButton (mirrors NetEase Heartbeat Mode card)
        item {
            if (edition == KugouEdition.CONCEPT) {
                val vipDesc = buildString {
                    if (acc.vipLabel.isNotBlank()) append(acc.vipLabel) else append("概念版手动领取今日免费 VIP")
                    if (acc.vipExpireText.isNotBlank()) append(" · 至 ${acc.vipExpireText.take(10)}")
                }
                SurfaceButton(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).transformedHeight(this, spec),
                    selected = true,
                    click = {
                        if (!claimingVip) {
                            claimingVip = true
                            scope.launch {
                                try {
                                    val res = repository.claimConceptDailyVip()
                                    Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                                } finally {
                                    claimingVip = false
                                }
                            }
                        }
                    },
                    transformation = SurfaceTransformation(spec),
                ) {
                    Icon(
                        Icons.Rounded.WorkspacePremium,
                        null,
                        Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(
                            if (claimingVip) "正在领取今日 VIP…" else "手动领取今日 VIP",
                            fontSize = if (isPhone) 14.sp else 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            vipDesc,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        Icons.Rounded.CardGiftcard,
                        "领取今日 VIP",
                        Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            } else {
                SurfaceButton(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).transformedHeight(this, spec),
                    selected = true,
                    click = ::openDailyRecommend,
                    transformation = SurfaceTransformation(spec),
                ) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        null,
                        Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(
                            "酷狗每日推荐",
                            fontSize = if (isPhone) 14.sp else 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (isPhone) "根据听歌偏好每日更新 · KRC 逐字歌词" else "每日个性推荐 · KRC 逐字",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        Icons.Rounded.PlayArrow,
                        "进入每日推荐",
                        Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        // Clean 2-per-row quick pills + collapsible "更多功能" (mirrors NetEase)
        item {
            var showMoreTools by remember { mutableStateOf(false) }
            val reducedTools = LocalReducedMotion.current
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PlatformQuickPill(
                        icon = if (searching) Icons.Rounded.Close else Icons.Rounded.Search,
                        label = if (searching) "收起" else "搜索",
                        active = searching,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val next = !searching
                            searching = next
                            if (next) {
                                searchFocusNonce++
                            } else {
                                searchQuery = ""
                                focusManager.clearFocus(force = true)
                                keyboardController?.hide()
                            }
                        },
                    )
                    PlatformQuickPill(
                        icon = Icons.Rounded.AutoAwesome,
                        label = "每日推荐",
                        active = false,
                        modifier = Modifier.weight(1f),
                        onClick = ::openDailyRecommend,
                    )
                }
                PlatformQuickPill(
                    icon = if (showMoreTools) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    label = if (showMoreTools) "收起功能" else "更多功能",
                    active = showMoreTools,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { showMoreTools = !showMoreTools },
                )
                AnimatedVisibility(
                    visible = showMoreTools,
                    enter = fadeIn(tween(if (reducedTools) 0 else 200)) +
                        expandVertically(if (reducedTools) snap() else spring(dampingRatio = 0.86f, stiffness = 360f)),
                    exit = fadeOut(tween(if (reducedTools) 0 else 160)) +
                        shrinkVertically(if (reducedTools) snap() else spring(dampingRatio = 0.90f, stiffness = 400f)),
                ) {
                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (isPhone && watchPeer != null) {
                                PlatformQuickPill(
                                    icon = Icons.Rounded.Watch,
                                    label = "同步到手表",
                                    active = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        scope.launch {
                                            val json = repository.exportSyncCredentialJson().orEmpty()
                                            val ok = PlaybackHandoffManager.sendPlatformCredentialToWatch(json)
                                            Toast.makeText(
                                                context,
                                                if (ok) "已同步${platformTitle}登录态到 ${watchPeer.deviceName}"
                                                else "同步失败，请确认同一 Wi-Fi",
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    },
                                )
                            } else {
                                PlatformQuickPill(
                                    icon = Icons.Rounded.Refresh,
                                    label = "刷新歌单",
                                    active = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = ::loadPlaylists,
                                )
                            }
                            PlatformQuickPill(
                                icon = Icons.AutoMirrored.Rounded.Logout,
                                label = "退出登录",
                                active = false,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    repository.logout()
                                    Toast.makeText(context, "已退出${platformTitle}账号", Toast.LENGTH_SHORT).show()
                                },
                            )
                        }
                    }
                }
            }
        }
        // Expandable search bar (exact match to NetEaseDirectRootPage)
        item {
            PlatformExpandableSearchBar(
                visible = searching,
                pageVisible = pageVisible,
                focusNonce = searchFocusNonce,
                query = searchQuery,
                placeholder = "搜${platformTitle}单曲或歌手",
                onQueryChange = { searchQuery = it },
                onSubmit = { executeSearch(searchQuery) },
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("我的歌单", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val badge = acc.vipLabel.ifBlank { platformTitle }
                Text(badge, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (loading && playlists.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                }
            }
        } else if (errorMessage != null && playlists.isEmpty()) {
            item {
                MenuRow(
                    icon = Icons.Rounded.Refresh,
                    title = errorMessage ?: "加载失败",
                    subtitle = "点击重新加载歌单",
                    click = ::loadPlaylists,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
        items(playlists, key = { it.id }) { pl ->
            MenuRow(
                icon = if (pl.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.QueueMusic,
                title = pl.name,
                subtitle = "${pl.trackCount} 首 · ${edition.shortLabel}",
                click = {
                    scope.launch {
                        activeTitle = pl.name
                        subView = PlatformSubView.PLAYLIST_TRACKS
                        loading = true
                        tracks = repository.fetchPlaylistTracks(pl)
                        loading = false
                    }
                },
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
    }
}

/**
 * QQ Music direct root page.
 * Unified 1:1 with NetEaseDirectRootPage interaction model on both Phone and Watch.
 */
@Composable
internal fun QqMusicDirectRootPage(
    repository: QqMusicDirectRepository,
    onPlayTrack: (PlatformTrack, List<PlatformTrack>) -> Unit,
    onSwitchToLocal: () -> Unit,
    pageVisible: Boolean = true,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isPhone = LocalIsPhone.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val account by repository.account.collectAsStateWithLifecycle()
    val likedMids by repository.likedSongMids.collectAsStateWithLifecycle()
    val peers by PlaybackHandoffManager.peers.collectAsStateWithLifecycle()
    val watchPeer = peers.firstOrNull { !it.isPhone }

    var subView by remember { mutableStateOf(PlatformSubView.ROOT) }
    var loginMethod by remember { mutableStateOf(QqLoginMethod.WECHAT) }
    var activeTitle by remember { mutableStateOf("") }
    var playlists by remember { mutableStateOf<List<PlatformPlaylist>>(emptyList()) }
    var tracks by remember { mutableStateOf<List<PlatformTrack>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var searchFocusNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(pageVisible) {
        if (!pageVisible) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            if (searchQuery.isBlank()) searching = false
        }
    }

    fun loadPlaylists() {
        scope.launch {
            loading = true
            errorMessage = null
            try {
                playlists = repository.fetchPlaylists()
                if (playlists.isEmpty()) errorMessage = "未获取到歌单，请检查网络"
            } catch (_: Exception) {
                errorMessage = "加载失败，请重试"
            } finally {
                loading = false
            }
        }
    }

    fun executeSearch(query: String) {
        val q = query.trim()
        if (q.isBlank()) return
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        scope.launch {
            activeTitle = "搜索：$q"
            subView = PlatformSubView.SEARCH_RESULTS
            loading = true
            tracks = repository.searchTracks(q)
            loading = false
        }
    }

    fun openDailyRecommend() {
        scope.launch {
            activeTitle = "QQ 雷达推荐"
            subView = PlatformSubView.DAILY_RECOMMEND
            loading = true
            tracks = repository.fetchDailyRecommend()
            loading = false
        }
    }

    LaunchedEffect(account?.userId) {
        if (account != null) {
            if (subView == PlatformSubView.QR_LOGIN) subView = PlatformSubView.ROOT
            loadPlaylists()
        } else {
            playlists = emptyList()
            tracks = emptyList()
            if (subView != PlatformSubView.QR_LOGIN) subView = PlatformSubView.ROOT
        }
    }

    BackHandler(enabled = subView != PlatformSubView.ROOT) {
        subView = PlatformSubView.ROOT
    }

    when (subView) {
        PlatformSubView.QR_LOGIN -> {
            QqQrLoginScreen(
                repository = repository,
                method = loginMethod,
                onSwitchMethod = {
                    loginMethod = if (loginMethod == QqLoginMethod.WECHAT) QqLoginMethod.MOBILE_QQ else QqLoginMethod.WECHAT
                },
                onBack = { subView = PlatformSubView.ROOT },
                onLoggedIn = {
                    Toast.makeText(context, "QQ 音乐登录成功", Toast.LENGTH_SHORT).show()
                    subView = PlatformSubView.ROOT
                },
            )
            return
        }
        PlatformSubView.PLAYLIST_TRACKS, PlatformSubView.DAILY_RECOMMEND, PlatformSubView.SEARCH_RESULTS -> {
            PlatformTrackListScreen(
                title = activeTitle,
                tracks = tracks,
                loading = loading,
                isLiked = { t -> t.songMid in likedMids },
                onBack = { subView = PlatformSubView.ROOT },
                onPlay = { t -> onPlayTrack(t, tracks) },
                onToggleLike = { t ->
                    scope.launch {
                        val (_, msg) = repository.toggleLike(t)
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                },
            )
            return
        }
        else -> Unit
    }

    // ==================== Logged-out root (mirrors NetEaseDirectRootPage) ====================
    if (account == null) {
        WatchList(edgeButton = {
            if (isPhone) {
                FilledTonalButton(
                    onClick = {
                        loginMethod = QqLoginMethod.WECHAT
                        subView = PlatformSubView.QR_LOGIN
                    },
                    modifier = Modifier.fillMaxWidth().widthIn(max = 360.dp).height(48.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("微信扫码登录", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                EdgeButton(onClick = {
                    loginMethod = QqLoginMethod.WECHAT
                    subView = PlatformSubView.QR_LOGIN
                }) {
                    Icon(Icons.Rounded.QrCodeScanner, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("扫码登录", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }) { spec ->
            item { WatchPageHeader("QQ 音乐", SurfaceTransformation(spec)) }
            item {
                if (isPhone) {
                    PhoneSourceSegmentedBar(
                        isNetEase = true,
                        onSelectLocal = onSwitchToLocal,
                        onSelectNetEase = {},
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                } else {
                    SourceModeTogglePill(
                        isNetEase = true,
                        label = "QQ 音乐",
                        subtitle = "点击切到本地音乐",
                        liveDot = false,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        onClick = onSwitchToLocal,
                    )
                }
            }
            item {
                MenuRow(
                    icon = Icons.Rounded.QrCodeScanner,
                    title = "微信扫码登录",
                    subtitle = "推荐 · 使用微信扫一扫直连登录",
                    click = {
                        loginMethod = QqLoginMethod.WECHAT
                        subView = PlatformSubView.QR_LOGIN
                    },
                    selected = isPhone,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
            item {
                MenuRow(
                    icon = Icons.Rounded.QrCode2,
                    title = "手机 QQ 扫码登录",
                    subtitle = "使用手机 QQ 扫一扫直连登录",
                    click = {
                        loginMethod = QqLoginMethod.MOBILE_QQ
                        subView = PlatformSubView.QR_LOGIN
                    },
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
            item {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Rounded.Cloud, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (isPhone) "QQ 音乐直连" else "手表端 QQ 音乐直连",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (isPhone) "登录后可直接听“我喜欢”、个人歌单与雷达推荐，并一键同步登录态到手表。"
                        else "扫码或由手机一键同步登录态后，即可在手表端直连播放 QQ 音乐曲库。",
                        fontSize = if (isPhone) 12.sp else 11.sp,
                        lineHeight = if (isPhone) 18.sp else 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        return
    }

    // ==================== Logged-in root (mirrors NetEaseDirectRootPage) ====================
    val acc = account!!
    WatchList(
        compact = !isPhone,
        scrollToTopKey = searchFocusNonce,
        scrollToItemIndex = if (isPhone) 0 else 4,
        rotaryActive = pageVisible && !searching,
    ) { spec ->
        item {
            WatchPageHeader(
                title = acc.nickname,
                transformation = SurfaceTransformation(spec),
                action = ::loadPlaylists,
            )
        }
        item {
            if (isPhone) {
                PhoneSourceSegmentedBar(
                    isNetEase = true,
                    onSelectLocal = onSwitchToLocal,
                    onSelectNetEase = {},
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            } else {
                SourceModeTogglePill(
                    isNetEase = true,
                    label = "QQ 音乐",
                    subtitle = "点击切到本地音乐",
                    liveDot = true,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    onClick = onSwitchToLocal,
                )
            }
        }
        // Highlighted hero SurfaceButton
        item {
            SurfaceButton(
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).transformedHeight(this, spec),
                selected = true,
                click = ::openDailyRecommend,
                transformation = SurfaceTransformation(spec),
            ) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    null,
                    Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    Text(
                        "每日雷达推荐",
                        fontSize = if (isPhone) 14.sp else 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (isPhone) "QQ 音乐个性化猜你喜欢" else "个性化猜你喜欢",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    Icons.Rounded.PlayArrow,
                    "进入雷达推荐",
                    Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        // Clean 2-per-row quick pills + collapsible "更多功能"
        item {
            var showMoreTools by remember { mutableStateOf(false) }
            val reducedTools = LocalReducedMotion.current
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PlatformQuickPill(
                        icon = if (searching) Icons.Rounded.Close else Icons.Rounded.Search,
                        label = if (searching) "收起" else "搜索",
                        active = searching,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val next = !searching
                            searching = next
                            if (next) {
                                searchFocusNonce++
                            } else {
                                searchQuery = ""
                                focusManager.clearFocus(force = true)
                                keyboardController?.hide()
                            }
                        },
                    )
                    PlatformQuickPill(
                        icon = Icons.Rounded.Refresh,
                        label = "刷新歌单",
                        active = false,
                        modifier = Modifier.weight(1f),
                        onClick = ::loadPlaylists,
                    )
                }
                PlatformQuickPill(
                    icon = if (showMoreTools) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    label = if (showMoreTools) "收起功能" else "更多功能",
                    active = showMoreTools,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { showMoreTools = !showMoreTools },
                )
                AnimatedVisibility(
                    visible = showMoreTools,
                    enter = fadeIn(tween(if (reducedTools) 0 else 200)) +
                        expandVertically(if (reducedTools) snap() else spring(dampingRatio = 0.86f, stiffness = 360f)),
                    exit = fadeOut(tween(if (reducedTools) 0 else 160)) +
                        shrinkVertically(if (reducedTools) snap() else spring(dampingRatio = 0.90f, stiffness = 400f)),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (isPhone && watchPeer != null) {
                            PlatformQuickPill(
                                icon = Icons.Rounded.Watch,
                                label = "同步到手表",
                                active = false,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    scope.launch {
                                        val json = repository.exportSyncCredentialJson().orEmpty()
                                        val ok = PlaybackHandoffManager.sendPlatformCredentialToWatch(json)
                                        Toast.makeText(
                                            context,
                                            if (ok) "已同步 QQ 音乐登录态到 ${watchPeer.deviceName}"
                                            else "同步失败，请确认同一 Wi-Fi",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                },
                            )
                        }
                        PlatformQuickPill(
                            icon = Icons.AutoMirrored.Rounded.Logout,
                            label = "退出登录",
                            active = false,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                repository.logout()
                                Toast.makeText(context, "已退出 QQ 音乐账号", Toast.LENGTH_SHORT).show()
                            },
                        )
                    }
                }
            }
        }
        item {
            PlatformExpandableSearchBar(
                visible = searching,
                pageVisible = pageVisible,
                focusNonce = searchFocusNonce,
                query = searchQuery,
                placeholder = "搜 QQ 音乐单曲或歌手",
                onQueryChange = { searchQuery = it },
                onSubmit = { executeSearch(searchQuery) },
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("我的歌单", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(acc.vipLabel.ifBlank { "QQ 音乐直连" }, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (loading && playlists.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                }
            }
        } else if (errorMessage != null && playlists.isEmpty()) {
            item {
                MenuRow(
                    icon = Icons.Rounded.Refresh,
                    title = errorMessage ?: "加载失败",
                    subtitle = "点击重新加载歌单",
                    click = ::loadPlaylists,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
        items(playlists, key = { it.id }) { pl ->
            MenuRow(
                icon = if (pl.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.QueueMusic,
                title = pl.name,
                subtitle = if (pl.trackCount > 0) "${pl.trackCount} 首 · QQ 音乐" else "QQ 音乐歌单",
                click = {
                    scope.launch {
                        activeTitle = pl.name
                        subView = PlatformSubView.PLAYLIST_TRACKS
                        loading = true
                        tracks = repository.fetchPlaylistTracks(pl)
                        loading = false
                    }
                },
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
    }
}

// ==================== Dedicated Login Sub-Pages (Mirrors NetEaseQrLoginPage & NetEasePhoneLoginPage) ====================

@Composable
private fun KugouQrLoginScreen(
    repository: KugouDirectRepository,
    title: String,
    onBack: () -> Unit,
    onLoggedIn: () -> Unit,
    onSwitchToSms: () -> Unit,
) {
    KeepScreenOn(enabled = true)
    var refreshNonce by remember { mutableIntStateOf(0) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var statusText by remember { mutableStateOf("正在生成登录二维码…") }
    var expiredOrFailed by remember { mutableStateOf(false) }

    LaunchedEffect(refreshNonce) {
        expiredOrFailed = false
        qrBitmap = null
        statusText = "正在生成登录二维码…"
        val session = repository.createQrSession()
        if (session == null) {
            statusText = "获取二维码失败，点击刷新重试"
            expiredOrFailed = true
            return@LaunchedEffect
        }
        val bmp = withContext(Dispatchers.Default) {
            decodeQrBitmapFromDataUriOrUrl(session.qrImageBase64, session.qrUrl)
        }
        if (bmp == null) {
            statusText = "二维码生成失败，点击刷新"
            expiredOrFailed = true
            return@LaunchedEffect
        }
        qrBitmap = bmp
        statusText = "请用酷狗音乐 App 扫码"
        while (isActive) {
            delay(2_400L)
            val check = repository.pollQrStatus(session.key)
            when (check.state) {
                KugouQrState.WAITING -> statusText = "请用酷狗音乐 App 扫码"
                KugouQrState.SCANNED -> statusText = "已扫码，请在手机确认"
                KugouQrState.CONFIRMED -> {
                    statusText = check.message.ifBlank { "登录成功" }
                    delay(400L)
                    onLoggedIn()
                    return@LaunchedEffect
                }
                KugouQrState.EXPIRED -> {
                    statusText = "二维码已过期，点击刷新"
                    expiredOrFailed = true
                    return@LaunchedEffect
                }
                KugouQrState.ERROR -> {
                    statusText = check.message.ifBlank { "网络波动，正在重试…" }
                }
            }
        }
    }

    SharedQrLoginLayout(
        title = title,
        qrBitmap = qrBitmap,
        statusText = statusText,
        expiredOrFailed = expiredOrFailed,
        onRefresh = { refreshNonce++ },
        onBack = onBack,
        switchButtonLabel = "改用手机验证码登录",
        switchButtonIcon = Icons.Rounded.Sms,
        onSwitchButton = onSwitchToSms,
    )
}

@Composable
private fun QqQrLoginScreen(
    repository: QqMusicDirectRepository,
    method: QqLoginMethod,
    onSwitchMethod: () -> Unit,
    onBack: () -> Unit,
    onLoggedIn: () -> Unit,
) {
    KeepScreenOn(enabled = true)
    var refreshNonce by remember { mutableIntStateOf(0) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var statusText by remember { mutableStateOf("正在生成登录二维码…") }
    var expiredOrFailed by remember { mutableStateOf(false) }

    LaunchedEffect(method, refreshNonce) {
        expiredOrFailed = false
        qrBitmap = null
        statusText = "正在获取${method.label}二维码…"
        val session = repository.createQrSession(method)
        if (session == null) {
            statusText = "获取二维码失败，点击刷新重试"
            expiredOrFailed = true
            return@LaunchedEffect
        }
        val bmp = withContext(Dispatchers.Default) {
            BitmapFactory.decodeByteArray(session.qrImageBytes, 0, session.qrImageBytes.size)
        }
        if (bmp == null) {
            statusText = "二维码解析失败，点击刷新"
            expiredOrFailed = true
            return@LaunchedEffect
        }
        qrBitmap = bmp
        statusText = if (method == QqLoginMethod.WECHAT) "请用微信扫一扫登录" else "请用手机 QQ 扫码登录"
        while (isActive) {
            delay(2_400L)
            val check = repository.pollQrStatus(session)
            when (check.state) {
                QqQrState.WAITING -> statusText = if (method == QqLoginMethod.WECHAT) "请用微信扫一扫登录" else "请用手机 QQ 扫码登录"
                QqQrState.SCANNED -> statusText = "已扫码，请在手机确认"
                QqQrState.CONFIRMED -> {
                    statusText = check.message.ifBlank { "登录成功" }
                    delay(400L)
                    onLoggedIn()
                    return@LaunchedEffect
                }
                QqQrState.EXPIRED -> {
                    statusText = "二维码已过期，点击刷新"
                    expiredOrFailed = true
                    return@LaunchedEffect
                }
                QqQrState.ERROR -> {
                    statusText = check.message.ifBlank { "网络波动，正在重试…" }
                }
            }
        }
    }

    SharedQrLoginLayout(
        title = if (method == QqLoginMethod.WECHAT) "微信扫码登录" else "手机 QQ 扫码登录",
        qrBitmap = qrBitmap,
        statusText = statusText,
        expiredOrFailed = expiredOrFailed,
        onRefresh = { refreshNonce++ },
        onBack = onBack,
        switchButtonLabel = if (method == QqLoginMethod.WECHAT) "改用手机 QQ 扫码" else "改用微信扫码",
        switchButtonIcon = Icons.Rounded.SwapHoriz,
        onSwitchButton = onSwitchMethod,
    )
}

@Composable
private fun SharedQrLoginLayout(
    title: String,
    qrBitmap: Bitmap?,
    statusText: String,
    expiredOrFailed: Boolean,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    switchButtonLabel: String? = null,
    switchButtonIcon: ImageVector = Icons.Rounded.Sms,
    onSwitchButton: (() -> Unit)? = null,
) {
    val isPhone = LocalIsPhone.current
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .then(if (isPhone) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val qrSize = minOf(minOf(maxWidth, maxHeight) * 0.54f, 240.dp)
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = if (isPhone) 16.dp else 10.dp, top = if (isPhone) 10.dp else 8.dp)
                .size(if (isPhone) 40.dp else 32.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f))
                .clickable(role = Role.Button, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", Modifier.size(if (isPhone) 20.dp else 16.dp), tint = Color.White)
        }
        Text(
            title,
            fontSize = if (isPhone) 18.sp else 14.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = if (isPhone) 18.dp else 14.dp),
        )
        Box(
            modifier = Modifier.size(qrSize),
            contentAlignment = Alignment.Center,
        ) {
            if (qrBitmap != null) {
                val qrImage = remember(qrBitmap) { qrBitmap.asImageBitmap() }
                Image(
                    bitmap = qrImage,
                    contentDescription = title,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .padding(5.dp),
                    filterQuality = FilterQuality.None,
                )
                if (expiredOrFailed) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.68f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        IconControl(Icons.Rounded.Refresh, "刷新二维码", onRefresh, primary = true)
                    }
                }
            } else if (!expiredOrFailed) {
                CircularProgressIndicator(modifier = Modifier.size(32.dp))
            } else {
                IconControl(Icons.Rounded.Refresh, "刷新二维码", onRefresh, primary = true)
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (isPhone) 24.dp else 14.dp, start = 20.dp, end = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                statusText,
                fontSize = if (isPhone) 13.sp else 11.sp,
                lineHeight = if (isPhone) 18.sp else 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (isPhone && switchButtonLabel != null && onSwitchButton != null) {
                Spacer(Modifier.height(12.dp))
                FilledTonalButton(
                    onClick = onSwitchButton,
                    modifier = Modifier.height(40.dp),
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                ) {
                    Icon(switchButtonIcon, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(switchButtonLabel, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun KugouSmsLoginScreen(
    repository: KugouDirectRepository,
    title: String,
    onBack: () -> Unit,
    onLoggedIn: () -> Unit,
    onSwitchToQr: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isPhone = LocalIsPhone.current
    var phoneInput by rememberSaveable { mutableStateOf("") }
    var smsCodeInput by rememberSaveable { mutableStateOf("") }
    var smsCooldown by remember { mutableIntStateOf(0) }
    var submitting by remember { mutableStateOf(false) }

    LaunchedEffect(smsCooldown) {
        if (smsCooldown > 0) {
            delay(1_000L)
            smsCooldown -= 1
        }
    }

    WatchList(compact = !isPhone) { spec ->
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(role = Role.Button, onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", Modifier.size(18.dp), tint = Color.White)
                }
                Text(
                    title,
                    fontSize = if (isPhone) 17.sp else 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        item {
            CompactPlatformTextField(
                value = phoneInput,
                onValueChange = { phoneInput = it.filter(Char::isDigit).take(11) },
                placeholder = "输入 11 位手机号",
                keyboardType = KeyboardType.Phone,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompactPlatformTextField(
                    value = smsCodeInput,
                    onValueChange = { smsCodeInput = it.filter(Char::isDigit).take(6) },
                    placeholder = "短信验证码",
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = {
                        if (smsCooldown == 0) {
                            scope.launch {
                                val (ok, msg) = repository.sendSmsCode(phoneInput)
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                if (ok) smsCooldown = 60
                            }
                        }
                    },
                    enabled = smsCooldown == 0,
                    modifier = Modifier.height(42.dp),
                    shape = RoundedCornerShape(21.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                ) {
                    Text(if (smsCooldown == 0) "获取验证码" else "${smsCooldown}s", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        item {
            FilledTonalButton(
                onClick = {
                    if (!submitting) {
                        submitting = true
                        scope.launch {
                            try {
                                val (ok, msg) = repository.loginWithSms(phoneInput, smsCodeInput)
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                if (ok) onLoggedIn()
                            } finally {
                                submitting = false
                            }
                        }
                    }
                },
                enabled = !submitting,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(if (submitting) "正在登录…" else "登录", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
        item {
            MenuRow(
                icon = Icons.Rounded.QrCodeScanner,
                title = "改用扫码登录",
                subtitle = "使用酷狗音乐 App 扫一扫登录",
                click = onSwitchToQr,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
    }
}

// ==================== Shared NetEase-Matched UI Components ====================

@Composable
private fun PlatformQuickPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val haptics = rememberWatchHaptics()
    FilledTonalButton(
        onClick = {
            haptics.tap()
            onClick()
        },
        modifier = modifier.height(42.dp),
        shape = RoundedCornerShape(21.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f),
            contentColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
        ),
    ) {
        Icon(
            icon,
            null,
            Modifier.size(16.dp),
            tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PlatformExpandableSearchBar(
    visible: Boolean,
    pageVisible: Boolean,
    focusNonce: Int,
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val searchFocus = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(focusNonce) {
        if (focusNonce > 0 && visible && pageVisible) {
            delay(220)
            if (visible && pageVisible) {
                runCatching {
                    searchFocus.requestFocus()
                    keyboardController?.show()
                }
            }
        }
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(if (reduced) 0 else 200, easing = FastOutSlowInEasing)) +
            expandVertically(if (reduced) snap() else spring(dampingRatio = 0.86f, stiffness = 340f)),
        exit = fadeOut(tween(if (reduced) 0 else 160, easing = FastOutSlowInEasing)) +
            shrinkVertically(if (reduced) snap() else spring(dampingRatio = 0.90f, stiffness = 380f)),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f), RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (pageVisible) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) {
                            BasicTextField(
                                value = query,
                                onValueChange = onQueryChange,
                                modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                                textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                decorationBox = { field ->
                                    if (query.isBlank()) {
                                        Text(placeholder, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    field()
                                },
                            )
                        }
                        if (query.isNotEmpty()) {
                            Box(
                                Modifier.size(24.dp).clip(CircleShape).clickable { onQueryChange("") },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Clear, "清空", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                } else {
                    Text(
                        query.ifBlank { placeholder },
                        fontSize = if (query.isBlank()) 11.sp else 13.sp,
                        color = if (query.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
            IconControl(
                Icons.Rounded.Search,
                "在线搜索",
                onSubmit,
                primary = query.isNotBlank(),
            )
        }
    }
}

@Composable
private fun PlatformTrackListScreen(
    title: String,
    tracks: List<PlatformTrack>,
    loading: Boolean,
    isLiked: (PlatformTrack) -> Boolean,
    onBack: () -> Unit,
    onPlay: (PlatformTrack) -> Unit,
    onToggleLike: (PlatformTrack) -> Unit,
) {
    val isPhone = LocalIsPhone.current
    WatchList(compact = !isPhone) { spec ->
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Text(
                    title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (tracks.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .clickable { onPlay(tracks.first()) }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text("播放全部", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
        }
        if (loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(26.dp))
                }
            }
        } else if (tracks.isEmpty()) {
            item {
                Text(
                    "暂无歌曲，可刷新或换个关键词试试",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                )
            }
        } else {
            items(tracks, key = { "${it.platform.id}:${it.id}" }) { tr ->
                val liked = isLiked(tr)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f))
                        .clickable { onPlay(tr) }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tr.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOf(tr.artist, tr.album).filter(String::isNotBlank).joinToString(" · "),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { onToggleLike(tr) }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "红心",
                            tint = if (liked) Color(0xFFFF4D6D) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactPlatformTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: () -> Unit = {},
) {
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(21.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(21.dp))
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
            keyboardActions = KeyboardActions(onSearch = { onImeAction() }, onDone = { onImeAction() }),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(placeholder, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                inner()
            },
        )
    }
}
