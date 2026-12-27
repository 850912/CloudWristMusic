package com.cloudwrist.music.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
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
// Uses built-in QrCodeBitmap encoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val LocalActiveStreamingPlatform = compositionLocalOf { StreamingPlatform.NETEASE }

internal fun StreamingPlatform.libraryTabLabel(): String = when (this) {
    StreamingPlatform.NETEASE -> "网易云音乐"
    StreamingPlatform.KUGOU -> "酷狗音乐"
    StreamingPlatform.QQ -> "QQ 音乐"
}

/**
 * Compact 3-way online streaming platform switcher pill bar:
 * NetEase Cloud Music | Kugou / Concept Edition | QQ Music.
 */
@Composable
internal fun StreamingPlatformSwitcherBar(
    activePlatform: StreamingPlatform,
    onSelect: (StreamingPlatform) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isPhone = LocalIsPhone.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (isPhone) 14.dp else 8.dp, vertical = if (isPhone) 6.dp else 4.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StreamingPlatform.entries.forEach { platform ->
            val selected = platform == activePlatform
            val bg = when {
                !selected -> Color.Transparent
                platform == StreamingPlatform.NETEASE -> Color(0xFFD63638).copy(alpha = 0.88f)
                platform == StreamingPlatform.KUGOU -> Color(0xFF1989FA).copy(alpha = 0.88f)
                else -> Color(0xFF1DB954).copy(alpha = 0.88f)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(if (isPhone) 32.dp else 28.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bg)
                    .clickable { onSelect(platform) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = platform.shortLabel,
                    fontSize = if (isPhone) 12.sp else 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun renderUrlQrBitmap(content: String): Bitmap? {
    if (content.isBlank()) return null
    return runCatching { QrCodeBitmap.encode(content, quietZone = 4) }.getOrNull()
}

private enum class PlatformSubView { ROOT, PLAYLIST_TRACKS, DAILY_RECOMMEND, SEARCH_RESULTS }

/**
 * Kugou Music & Kugou Concept Edition (酷狗正式版 / 酷狗概念版) direct root page.
 */
@Composable
internal fun KugouDirectRootPage(
    repository: KugouDirectRepository,
    onPlayTrack: (PlatformTrack, List<PlatformTrack>) -> Unit,
    onSwitchToLocal: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isPhone = LocalIsPhone.current
    val edition by repository.edition.collectAsStateWithLifecycle()
    val account by repository.account.collectAsStateWithLifecycle()
    val likedHashes by repository.likedHashes.collectAsStateWithLifecycle()
    val peers by PlaybackHandoffManager.peers.collectAsStateWithLifecycle()
    val watchPeer = peers.firstOrNull { !it.isPhone }

    var subView by remember { mutableStateOf(PlatformSubView.ROOT) }
    var activeTitle by remember { mutableStateOf("") }
    var playlists by remember { mutableStateOf<List<PlatformPlaylist>>(emptyList()) }
    var tracks by remember { mutableStateOf<List<PlatformTrack>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var statusTip by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var claimingVip by remember { mutableStateOf(false) }

    // Login states (QR + SMS)
    var useSmsLogin by remember { mutableStateOf(false) }
    var qrSession by remember { mutableStateOf<KugouQrSession?>(null) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var qrStatusText by remember { mutableStateOf("点击生成酷狗登录二维码") }
    var qrNonce by remember { mutableIntStateOf(0) }
    var phoneInput by remember { mutableStateOf("") }
    var smsCodeInput by remember { mutableStateOf("") }
    var smsCooldown by remember { mutableIntStateOf(0) }

    BackHandler(enabled = subView != PlatformSubView.ROOT) {
        subView = PlatformSubView.ROOT
    }

    LaunchedEffect(smsCooldown) {
        if (smsCooldown > 0) {
            delay(1_000L)
            smsCooldown -= 1
        }
    }

    LaunchedEffect(account?.userId, edition) {
        if (account != null) {
            loading = true
            repository.refreshVipInfo()
            playlists = repository.fetchPlaylists()
            loading = false
        } else {
            playlists = emptyList()
            tracks = emptyList()
            subView = PlatformSubView.ROOT
        }
    }

    // Auto-poll QR login while logged out and QR mode is active
    LaunchedEffect(account?.userId, useSmsLogin, qrNonce, edition) {
        if (account != null || useSmsLogin) return@LaunchedEffect
        qrStatusText = "正在获取酷狗二维码…"
        qrBitmap = null
        val session = repository.createQrSession()
        qrSession = session
        if (session == null) {
            qrStatusText = "获取二维码失败，请点击重试"
            return@LaunchedEffect
        }
        qrBitmap = withContext(Dispatchers.Default) { renderUrlQrBitmap(session.qrUrl) }
        qrStatusText = "请使用酷狗音乐 App 扫一扫"
        while (isActive && account == null && !useSmsLogin) {
            delay(2_500L)
            val check = repository.pollQrStatus(session.key)
            qrStatusText = check.message
            if (check.state == KugouQrState.CONFIRMED) {
                Toast.makeText(context, "酷狗账号登录成功", Toast.LENGTH_SHORT).show()
                break
            }
            if (check.state == KugouQrState.EXPIRED) {
                break
            }
        }
    }

    if (subView != PlatformSubView.ROOT) {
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

    WatchList(compact = !isPhone) { spec ->
        item {
            // Edition toggle: Concept Edition vs Standard Edition
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (isPhone) 4.dp else 2.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                KugouEdition.entries.forEach { ed ->
                    val sel = ed == edition
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(32.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (sel) Color(0xFF1989FA).copy(alpha = 0.85f)
                                else Color.White.copy(alpha = 0.08f),
                            )
                            .clickable { repository.setEdition(ed) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (isPhone) ed.label else ed.shortLabel,
                            fontSize = 11.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = if (sel) Color.White else Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        if (account == null) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(false to "扫码登录", true to "验证码登录").forEach { (sms, label) ->
                        val sel = useSmsLogin == sms
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .background(if (sel) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f))
                                .clickable { useSmsLogin = sms },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, fontSize = 11.sp, color = Color.White, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            }
            if (!useSmsLogin) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = 0.07f))
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val bmp = qrBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "酷狗登录二维码",
                                filterQuality = FilterQuality.None,
                                modifier = Modifier
                                    .size(if (isPhone) 176.dp else 118.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White)
                                    .padding(6.dp)
                                    .clickable { qrNonce++ },
                            )
                        } else {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            qrStatusText,
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (isPhone) "点击二维码可刷新 · 当前：${edition.label}" else "提示：手机登录后可一键同步凭据到手表",
                            fontSize = 10.sp,
                            color = Color.White.copy(alpha = 0.55f),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = 0.07f))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CompactPlatformTextField(
                            value = phoneInput,
                            onValueChange = { phoneInput = it.filter(Char::isDigit).take(11) },
                            placeholder = "输入 11 位手机号",
                            keyboardType = KeyboardType.Phone,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            CompactPlatformTextField(
                                value = smsCodeInput,
                                onValueChange = { smsCodeInput = it.filter(Char::isDigit).take(6) },
                                placeholder = "短信验证码",
                                keyboardType = KeyboardType.Number,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (smsCooldown == 0) Color(0xFF1989FA) else Color.White.copy(alpha = 0.12f))
                                    .clickable(enabled = smsCooldown == 0) {
                                        scope.launch {
                                            val (ok, msg) = repository.sendSmsCode(phoneInput)
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                            if (ok) smsCooldown = 60
                                        }
                                    }
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    if (smsCooldown == 0) "获取" else "${smsCooldown}s",
                                    fontSize = 11.sp,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(38.dp)
                                .clip(RoundedCornerShape(19.dp))
                                .background(Color(0xFF1989FA))
                                .clickable {
                                    scope.launch {
                                        val (ok, msg) = repository.loginWithSms(phoneInput, smsCodeInput)
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        if (ok) statusTip = ""
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("验证码登录（${edition.shortLabel}）", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }
            item {
                MenuRow(
                    icon = Icons.Rounded.LibraryMusic,
                    title = "返回本地曲库",
                    subtitle = "切换回本机音乐",
                    click = onSwitchToLocal,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        } else {
            val acc = account!!
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(acc.nickname, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val vipDesc = buildString {
                                append(acc.editionLabel.ifBlank { edition.label })
                                if (acc.vipLabel.isNotBlank()) append(" · ${acc.vipLabel}")
                                if (acc.vipExpireText.isNotBlank()) append("（至 ${acc.vipExpireText.take(10)}）")
                            }
                            Text(vipDesc, fontSize = 10.sp, color = if (acc.isVip) Color(0xFFFFD54F) else Color.White.copy(alpha = 0.68f), maxLines = 2)
                        }
                        IconButton(onClick = {
                            repository.logout()
                            Toast.makeText(context, "已退出酷狗账号", Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = "退出登录", tint = Color.White.copy(alpha = 0.72f))
                        }
                    }
                    // Manual Daily VIP Claim strictly for Concept Edition (user-initiated only)
                    if (edition == KugouEdition.CONCEPT) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(0xFFFFB300).copy(alpha = 0.90f))
                                .clickable(enabled = !claimingVip) {
                                    claimingVip = true
                                    scope.launch {
                                        try {
                                            val res = repository.claimConceptDailyVip()
                                            Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                                        } finally {
                                            claimingVip = false
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (claimingVip) "正在领取今日概念版 VIP…" else "手动领取今日免费 VIP（概念版）",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1A1200),
                                maxLines = 1,
                            )
                        }
                    }
                    if (isPhone && watchPeer != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(34.dp)
                                .clip(RoundedCornerShape(17.dp))
                                .background(Color.White.copy(alpha = 0.12f))
                                .clickable {
                                    scope.launch {
                                        val json = repository.exportSyncCredentialJson().orEmpty()
                                        val ok = PlaybackHandoffManager.sendPlatformCredentialToWatch(json)
                                        Toast.makeText(
                                            context,
                                            if (ok) "已同步酷狗登录态到 ${watchPeer.deviceName}" else "同步失败，请确认同一 Wi-Fi",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("一键同步登录态到手表（${watchPeer.deviceName}）", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            // Quick Search bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompactPlatformTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "搜索酷狗曲库…",
                        imeAction = ImeAction.Search,
                        onImeAction = {
                            if (searchQuery.isNotBlank()) {
                                scope.launch {
                                    activeTitle = "搜索：$searchQuery"
                                    subView = PlatformSubView.SEARCH_RESULTS
                                    loading = true
                                    tracks = repository.searchTracks(searchQuery)
                                    loading = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF1989FA))
                            .clickable {
                                if (searchQuery.isNotBlank()) {
                                    scope.launch {
                                        activeTitle = "搜索：$searchQuery"
                                        subView = PlatformSubView.SEARCH_RESULTS
                                        loading = true
                                        tracks = repository.searchTracks(searchQuery)
                                        loading = false
                                    }
                                }
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("搜", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }

            item {
                MenuRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "每日推荐",
                    subtitle = "根据酷狗听歌偏好定制 · 含 KRC 逐字歌词",
                    click = {
                        scope.launch {
                            activeTitle = "酷狗每日推荐"
                            subView = PlatformSubView.DAILY_RECOMMEND
                            loading = true
                            tracks = repository.fetchDailyRecommend()
                            loading = false
                        }
                    },
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }

            if (loading && playlists.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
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

            item {
                MenuRow(
                    icon = Icons.Rounded.LibraryMusic,
                    title = "返回本地曲库",
                    subtitle = "切换回本机音乐",
                    click = onSwitchToLocal,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
    }
}

/**
 * QQ Music direct account root page (WeChat QR / Mobile QQ QR + Phone-to-Watch credential sync).
 */
@Composable
internal fun QqMusicDirectRootPage(
    repository: QqMusicDirectRepository,
    onPlayTrack: (PlatformTrack, List<PlatformTrack>) -> Unit,
    onSwitchToLocal: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isPhone = LocalIsPhone.current
    val account by repository.account.collectAsStateWithLifecycle()
    val likedMids by repository.likedSongMids.collectAsStateWithLifecycle()
    val peers by PlaybackHandoffManager.peers.collectAsStateWithLifecycle()
    val watchPeer = peers.firstOrNull { !it.isPhone }

    var subView by remember { mutableStateOf(PlatformSubView.ROOT) }
    var activeTitle by remember { mutableStateOf("") }
    var playlists by remember { mutableStateOf<List<PlatformPlaylist>>(emptyList()) }
    var tracks by remember { mutableStateOf<List<PlatformTrack>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    var loginMethod by remember { mutableStateOf(QqLoginMethod.WECHAT) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var qrStatusText by remember { mutableStateOf("正在加载二维码…") }
    var qrNonce by remember { mutableIntStateOf(0) }

    BackHandler(enabled = subView != PlatformSubView.ROOT) {
        subView = PlatformSubView.ROOT
    }

    LaunchedEffect(account?.userId) {
        if (account != null) {
            loading = true
            playlists = repository.fetchPlaylists()
            loading = false
        } else {
            playlists = emptyList()
            tracks = emptyList()
            subView = PlatformSubView.ROOT
        }
    }

    LaunchedEffect(account?.userId, loginMethod, qrNonce) {
        if (account != null) return@LaunchedEffect
        qrBitmap = null
        qrStatusText = "正在获取${loginMethod.label}二维码…"
        val session = repository.createQrSession(loginMethod)
        if (session == null) {
            qrStatusText = "获取二维码失败，点击重试"
            return@LaunchedEffect
        }
        qrBitmap = withContext(Dispatchers.Default) {
            BitmapFactory.decodeByteArray(session.qrImageBytes, 0, session.qrImageBytes.size)
        }
        qrStatusText = if (loginMethod == QqLoginMethod.WECHAT) "请使用微信扫一扫登录" else "请使用手机 QQ 扫码登录"
        while (isActive && account == null) {
            delay(2_500L)
            val check = repository.pollQrStatus(session)
            qrStatusText = check.message
            if (check.state == QqQrState.CONFIRMED) {
                Toast.makeText(context, "QQ 音乐登录成功", Toast.LENGTH_SHORT).show()
                break
            }
            if (check.state == QqQrState.EXPIRED || check.state == QqQrState.ERROR) {
                break
            }
        }
    }

    if (subView != PlatformSubView.ROOT) {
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

    WatchList(compact = !isPhone) { spec ->
        if (account == null) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    QqLoginMethod.entries.forEach { m ->
                        val sel = m == loginMethod
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (sel) Color(0xFF1DB954).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.08f))
                                .clickable { loginMethod = m },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(m.label, fontSize = 11.sp, color = Color.White, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }
            }
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White.copy(alpha = 0.07f))
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val bmp = qrBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "QQ 音乐登录二维码",
                            filterQuality = FilterQuality.None,
                            modifier = Modifier
                                .size(if (isPhone) 176.dp else 118.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .padding(6.dp)
                                .clickable { qrNonce++ },
                        )
                    } else {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(qrStatusText, fontSize = 11.sp, color = Color.White.copy(alpha = 0.85f), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (isPhone) "推荐微信扫码 · 点击二维码可刷新" else "提示：手机登录后可一键同步凭据到手表",
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.55f),
                        textAlign = TextAlign.Center,
                    )
                }
            }
            item {
                MenuRow(
                    icon = Icons.Rounded.LibraryMusic,
                    title = "返回本地曲库",
                    subtitle = "切换回本机音乐",
                    click = onSwitchToLocal,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        } else {
            val acc = account!!
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(acc.nickname, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${acc.editionLabel} · ${acc.vipLabel.ifBlank { "QQ 音乐直连" }}", fontSize = 10.sp, color = Color(0xFF69F0AE))
                        }
                        IconButton(onClick = {
                            repository.logout()
                            Toast.makeText(context, "已退出 QQ 音乐账号", Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = "退出登录", tint = Color.White.copy(alpha = 0.72f))
                        }
                    }
                    if (isPhone && watchPeer != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(34.dp)
                                .clip(RoundedCornerShape(17.dp))
                                .background(Color.White.copy(alpha = 0.12f))
                                .clickable {
                                    scope.launch {
                                        val json = repository.exportSyncCredentialJson().orEmpty()
                                        val ok = PlaybackHandoffManager.sendPlatformCredentialToWatch(json)
                                        Toast.makeText(
                                            context,
                                            if (ok) "已同步 QQ 音乐登录态到 ${watchPeer.deviceName}" else "同步失败，请确认同一 Wi-Fi",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("一键同步登录态到手表（${watchPeer.deviceName}）", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompactPlatformTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "搜索 QQ 音乐曲库…",
                        imeAction = ImeAction.Search,
                        onImeAction = {
                            if (searchQuery.isNotBlank()) {
                                scope.launch {
                                    activeTitle = "搜索：$searchQuery"
                                    subView = PlatformSubView.SEARCH_RESULTS
                                    loading = true
                                    tracks = repository.searchTracks(searchQuery)
                                    loading = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF1DB954))
                            .clickable {
                                if (searchQuery.isNotBlank()) {
                                    scope.launch {
                                        activeTitle = "搜索：$searchQuery"
                                        subView = PlatformSubView.SEARCH_RESULTS
                                        loading = true
                                        tracks = repository.searchTracks(searchQuery)
                                        loading = false
                                    }
                                }
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("搜", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }

            item {
                MenuRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "每日雷达推荐",
                    subtitle = "QQ 音乐个性化猜你喜欢",
                    click = {
                        scope.launch {
                            activeTitle = "QQ 雷达推荐"
                            subView = PlatformSubView.DAILY_RECOMMEND
                            loading = true
                            tracks = repository.fetchDailyRecommend()
                            loading = false
                        }
                    },
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }

            if (loading && playlists.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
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

            item {
                MenuRow(
                    icon = Icons.Rounded.LibraryMusic,
                    title = "返回本地曲库",
                    subtitle = "切换回本机音乐",
                    click = onSwitchToLocal,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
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
                        .background(Color.White.copy(alpha = 0.12f))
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
                    color = Color.White.copy(alpha = 0.6f),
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
                        .background(Color.White.copy(alpha = 0.06f))
                        .clickable { onPlay(tr) }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tr.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOf(tr.artist, tr.album).filter(String::isNotBlank).joinToString(" · "),
                            fontSize = 10.sp,
                            color = Color.White.copy(alpha = 0.65f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { onToggleLike(tr) }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "红心",
                            tint = if (liked) Color(0xFFFF4D6D) else Color.White.copy(alpha = 0.55f),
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
            .height(36.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
            cursorBrush = SolidColor(Color.White),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
            keyboardActions = KeyboardActions(onSearch = { onImeAction() }, onDone = { onImeAction() }),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(placeholder, fontSize = 11.sp, color = Color.White.copy(alpha = 0.45f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                inner()
            },
        )
    }
}
