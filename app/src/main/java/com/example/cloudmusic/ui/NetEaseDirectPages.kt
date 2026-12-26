package com.cloudwrist.music.ui

import androidx.activity.compose.BackHandler

import android.widget.Toast
import com.cloudwrist.music.playback.NetEasePlaybackHost

import android.graphics.Bitmap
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.material3.*
import androidx.wear.compose.material3.lazy.transformedHeight
import com.cloudwrist.music.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun NetEaseQrLoginPage(
    repository: NetEaseDirectRepository,
    onLoggedIn: () -> Unit,
    onSwitchToPhoneLogin: (() -> Unit)? = null,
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
        val unikey = repository.createQrKey()
        if (unikey.isNullOrBlank()) {
            statusText = "无法连接网易云，请检查手表网络"
            expiredOrFailed = true
            return@LaunchedEffect
        }
        val url = repository.qrUrl(unikey)
        val bitmap = withContext(Dispatchers.Default) { QrCodeBitmap.encode(url, quietZone = 4) }
        if (bitmap == null) {
            statusText = "二维码生成失败"
            expiredOrFailed = true
            return@LaunchedEffect
        }
        qrBitmap = bitmap
        statusText = "请用网易云音乐扫码"
        while (true) {
            delay(2_400)
            val check = repository.checkQrLogin(unikey)
            when (check.status) {
                NetEaseQrStatus.WAITING -> statusText = "请用网易云音乐扫码"
                NetEaseQrStatus.CONFIRMING -> statusText = "已扫码，请在手机确认"
                NetEaseQrStatus.AUTHORIZED -> {
                    statusText = check.message.ifBlank { "登录成功" }
                    delay(450)
                    onLoggedIn()
                    return@LaunchedEffect
                }
                NetEaseQrStatus.EXPIRED -> {
                    statusText = "二维码已过期，点击刷新"
                    expiredOrFailed = true
                    return@LaunchedEffect
                }
                NetEaseQrStatus.ERROR -> {
                    statusText = check.message.ifBlank { "网络波动，正在重试…" }
                }
            }
        }
    }

    val isPhone = LocalIsPhone.current
    val phoneBack = LocalPhoneBack.current
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .then(if (isPhone) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val qrSize = minOf(minOf(maxWidth, maxHeight) * 0.54f, 240.dp)
        if (isPhone && phoneBack != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 16.dp, top = 10.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f))
                    .clickable(role = Role.Button, onClick = phoneBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", Modifier.size(20.dp), tint = Color.White)
            }
        }
        Text(
            "网易云扫码登录",
            fontSize = if (isPhone) 18.sp else 14.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = if (isPhone) 18.dp else 14.dp),
        )
        Box(
            modifier = Modifier.size(qrSize),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = qrBitmap
            if (bmp != null) {
                val qrImage = remember(bmp) { bmp.asImageBitmap() }
                Image(
                    bitmap = qrImage,
                    contentDescription = "网易云登录二维码",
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
                        IconControl(Icons.Rounded.Refresh, "刷新二维码", { refreshNonce++ }, primary = true)
                    }
                }
            } else if (!expiredOrFailed) {
                CircularProgressIndicator(modifier = Modifier.size(32.dp))
            } else {
                IconControl(Icons.Rounded.Refresh, "刷新二维码", { refreshNonce++ }, primary = true)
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
            if (isPhone && onSwitchToPhoneLogin != null) {
                Spacer(Modifier.height(12.dp))
                FilledTonalButton(
                    onClick = onSwitchToPhoneLogin,
                    modifier = Modifier.height(40.dp),
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                ) {
                    Icon(Icons.Rounded.Sms, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("改用手机验证码登录", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
internal fun NetEasePhoneLoginPage(
    repository: NetEaseDirectRepository,
    onLoggedIn: () -> Unit,
    onSwitchToQrLogin: () -> Unit,
) {
    val isPhone = LocalIsPhone.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val codeFocusRequester = remember { FocusRequester() }
    val countryCodes = remember { listOf("86", "852", "853", "886", "65", "1") }

    var countryCodeIndex by rememberSaveable { mutableIntStateOf(0) }
    var phone by rememberSaveable { mutableStateOf("") }
    var captcha by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var loggingIn by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    var riskBlocked by remember { mutableStateOf(false) }
    var showCookieLogin by rememberSaveable { mutableStateOf(false) }
    var cookieInput by rememberSaveable { mutableStateOf("") }

    val countryCode = countryCodes[countryCodeIndex % countryCodes.size]

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1_000)
            countdown -= 1
        }
    }

    fun requestSmsCode() {
        if (sending || countdown > 0) return
        val cleanPhone = NetEaseDirectRepository.normalizePhoneNumber(phone)
        if (cleanPhone.length < 6) {
            statusMessage = "请输入正确的手机号"
            statusIsError = true
            return
        }
        scope.launch {
            sending = true
            statusMessage = null
            riskBlocked = false
            val res = repository.sendSmsCaptcha(cleanPhone, countryCode)
            sending = false
            statusMessage = res.message
            statusIsError = !res.success
            riskBlocked = res.riskBlocked
            if (res.success) {
                countdown = 60
                runCatching { codeFocusRequester.requestFocus() }
            }
        }
    }

    fun submitLogin() {
        if (loggingIn) return
        val cleanPhone = NetEaseDirectRepository.normalizePhoneNumber(phone)
        val cleanCaptcha = captcha.filter { it.isDigit() }
        if (cleanPhone.length < 6) {
            statusMessage = "请输入正确的手机号"
            statusIsError = true
            return
        }
        if (cleanCaptcha.length < 4) {
            statusMessage = "请输入短信验证码"
            statusIsError = true
            return
        }
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        scope.launch {
            loggingIn = true
            statusMessage = "正在验证登录…"
            statusIsError = false
            riskBlocked = false
            val res = repository.loginWithPhoneCaptcha(cleanPhone, cleanCaptcha, countryCode)
            loggingIn = false
            statusMessage = res.message
            statusIsError = !res.success
            riskBlocked = res.riskBlocked
            if (res.success) {
                delay(350)
                onLoggedIn()
            }
        }
    }

    WatchList(compact = !isPhone) { spec ->
        item { WatchPageHeader("手机验证码登录", SurfaceTransformation(spec)) }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.90f))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                        RoundedCornerShape(22.dp),
                    )
                    .padding(horizontal = 12.dp, vertical = if (isPhone) 12.dp else 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
                        .clickable(role = Role.Button) { countryCodeIndex = (countryCodeIndex + 1) % countryCodes.size }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "+$countryCode",
                        fontSize = if (isPhone) 13.sp else 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (phone.isEmpty()) {
                        Text(
                            "输入手机号",
                            fontSize = if (isPhone) 15.sp else 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        )
                    }
                    BasicTextField(
                        value = phone,
                        onValueChange = { next -> phone = next.filter { it.isDigit() || it == ' ' || it == '-' }.take(18) },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = Color.White,
                            fontSize = if (isPhone) 15.sp else 13.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Phone,
                            imeAction = ImeAction.Next,
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { runCatching { codeFocusRequester.requestFocus() } },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (phone.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.Close,
                        "清空手机号",
                        Modifier
                            .size(18.dp)
                            .clickable(role = Role.Button) { phone = "" },
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.90f))
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                            RoundedCornerShape(22.dp),
                        )
                        .padding(horizontal = 12.dp, vertical = if (isPhone) 12.dp else 9.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (captcha.isEmpty()) {
                        Text(
                            "短信验证码",
                            fontSize = if (isPhone) 15.sp else 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        )
                    }
                    BasicTextField(
                        value = captcha,
                        onValueChange = { next -> captcha = next.filter { it.isDigit() }.take(8) },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = Color.White,
                            fontSize = if (isPhone) 15.sp else 13.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { submitLogin() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(codeFocusRequester),
                    )
                }
                FilledTonalButton(
                    onClick = ::requestSmsCode,
                    enabled = !sending && countdown == 0,
                    modifier = Modifier.height(if (isPhone) 46.dp else 40.dp),
                    shape = RoundedCornerShape(22.dp),
                    contentPadding = PaddingValues(horizontal = if (isPhone) 14.dp else 10.dp, vertical = 0.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                ) {
                    when {
                        sending -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        countdown > 0 -> Text("${countdown}s", fontSize = if (isPhone) 13.sp else 11.sp, fontWeight = FontWeight.Bold)
                        else -> Text("获取验证码", fontSize = if (isPhone) 13.sp else 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        }
        val msg = statusMessage
        if (!msg.isNullOrBlank()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (statusIsError) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
                            else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        msg,
                        fontSize = if (isPhone) 13.sp else 11.sp,
                        lineHeight = if (isPhone) 18.sp else 14.sp,
                        color = if (statusIsError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        item {
            FilledTonalButton(
                onClick = ::submitLogin,
                enabled = !loggingIn && phone.filter { it.isDigit() }.length >= 6 && captcha.filter { it.isDigit() }.length >= 4,
                modifier = Modifier.fillMaxWidth().height(if (isPhone) 50.dp else 44.dp),
                shape = RoundedCornerShape(26.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                if (loggingIn) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("正在登录…", fontSize = if (isPhone) 15.sp else 13.sp, fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.AutoMirrored.Rounded.Login, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("验证码登录", fontSize = if (isPhone) 15.sp else 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            MenuRow(
                icon = Icons.Rounded.QrCodeScanner,
                title = if (riskBlocked) "改用扫码登录（推荐）" else "改用扫码登录",
                subtitle = "使用另一台设备的网易云音乐扫码",
                click = onSwitchToQrLogin,
                selected = riskBlocked,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        item {
            MenuRow(
                icon = Icons.Rounded.Key,
                title = "使用 Cookie (MUSIC_U) 登录",
                subtitle = if (riskBlocked) "风控时的备用直连方式" else "粘贴 MUSIC_U 凭证直接登录",
                click = { showCookieLogin = !showCookieLogin },
                selected = showCookieLogin,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        if (showCookieLogin || riskBlocked) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.90f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black.copy(alpha = 0.28f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        if (cookieInput.isEmpty()) {
                            Text(
                                "粘贴 MUSIC_U=... 或完整 Cookie",
                                fontSize = if (isPhone) 13.sp else 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            )
                        }
                        BasicTextField(
                            value = cookieInput,
                            onValueChange = { cookieInput = it.take(4096) },
                            maxLines = 3,
                            textStyle = androidx.compose.ui.text.TextStyle(
                                color = Color.White,
                                fontSize = if (isPhone) 13.sp else 11.sp,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            if (loggingIn) return@FilledTonalButton
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                            scope.launch {
                                loggingIn = true
                                statusMessage = "正在验证 Cookie…"
                                statusIsError = false
                                val res = repository.loginWithCookie(cookieInput)
                                loggingIn = false
                                statusMessage = res.message
                                statusIsError = !res.success
                                if (res.success) {
                                    delay(350)
                                    onLoggedIn()
                                }
                            }
                        },
                        enabled = !loggingIn && cookieInput.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(if (isPhone) 44.dp else 38.dp),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    ) {
                        Text("使用 Cookie 登录", fontSize = if (isPhone) 14.sp else 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
internal fun NetEaseDirectRootPage(
    repository: NetEaseDirectRepository,
    downloadRepository: NetEaseDownloadRepository,
    watchNetEaseCount: Int,
    onOpenQrLogin: () -> Unit,
    onOpenPhoneLogin: () -> Unit,
    onOpenDaily: () -> Unit,
    onOpenHeartbeat: () -> Unit,
    onOpenToplists: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenCloudDrive: () -> Unit = {},
    onOpenPlaylist: (NetEasePlaylist) -> Unit,
    onOpenSearch: (String) -> Unit,
    onSwitchToLocal: () -> Unit,
    onSwitchToRemoteSync: () -> Unit,
    pageVisible: Boolean = true,
) {
    val context = LocalContext.current
    val account by repository.account.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(pageVisible) {
        if (!pageVisible) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }
    val quality by repository.quality.collectAsStateWithLifecycle()
    val downloadedTracks by downloadRepository.tracks.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var playlists by remember { mutableStateOf<List<NetEasePlaylist>>(emptyList()) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var newPlaylistPrivate by remember { mutableStateOf(false) }
    var deletePlaylistTarget by remember { mutableStateOf<NetEasePlaylist?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun loadPlaylists() {
        scope.launch {
            loading = true
            errorMessage = null
            try {
                repository.refreshAccount()
                playlists = repository.fetchPlaylists()
                if (playlists.isEmpty()) errorMessage = "未获取到歌单，请检查网络"
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                errorMessage = "加载失败，请重试"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(account?.uid) {
        if (account != null && playlists.isEmpty()) loadPlaylists()
        if (account != null && downloadRepository.autoCacheLikedOnWifi.value) {
            scope.launch {
                runCatching { downloadRepository.syncLikedTopTracksIfWifi(repository, limit = 30) }
            }
        }
    }

    val isPhone = LocalIsPhone.current
    if (account == null) {
        WatchList(edgeButton = {
            if (isPhone) {
                FilledTonalButton(
                    onClick = onOpenPhoneLogin,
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
                EdgeButton(onClick = onOpenQrLogin) {
                    Icon(Icons.Rounded.QrCodeScanner, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("扫码登录", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }) { spec ->
            item { WatchPageHeader("网易云音乐", SurfaceTransformation(spec)) }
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
                        label = "网易云音乐",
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
                    icon = if (isPhone) Icons.Rounded.Sms else Icons.Rounded.Sms,
                    title = "手机验证码登录",
                    subtitle = "手机号 + 短信验证码直连登录",
                    click = onOpenPhoneLogin,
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
                        subtitle = "用另一台设备扫码登录",
                        click = onOpenQrLogin,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            }
            item {
                MenuRow(
                    Icons.Rounded.Leaderboard,
                    "网易云音乐榜",
                    "飙升榜 · 热歌榜 · 新歌榜",
                    onOpenToplists,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
            if (downloadedTracks.isNotEmpty() || watchNetEaseCount > 0) {
                item {
                    val totalOffline = downloadedTracks.size + watchNetEaseCount
                    MenuRow(
                        Icons.Rounded.DownloadDone,
                        "已下载与手表网易云",
                        "$totalOffline 首离线可播",
                            onOpenDownloads,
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
                        if (isPhone) "网易云直连与离线下载" else "纯手表端直连与离线下载",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (isPhone) "登录后可直接听歌单、每日推荐并离线缓存歌曲，听歌自动累计网易云听歌时长。"
                        else "扫码登录后可直接听歌单、每日推荐并下载歌曲到手表，离线也能在本播放器播放。",
                        fontSize = if (isPhone) 12.sp else 11.sp,
                        lineHeight = if (isPhone) 18.sp else 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (!isPhone) {
                item {
                    MenuRow(
                        Icons.Rounded.Watch,
                        "手表应用联动",
                        "同步控制官方网易云会话",
                        onSwitchToRemoteSync,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            }
        }
        return
    }

    var searching by rememberSaveable { mutableStateOf(false) }
    var searchFocusNonce by remember { mutableIntStateOf(0) }
    LaunchedEffect(pageVisible) {
        if (!pageVisible && searchQuery.isBlank()) {
            searching = false
        }
    }

    WatchList(compact = !isPhone, scrollToTopKey = searchFocusNonce, scrollToItemIndex = if (isPhone) 0 else 4, rotaryActive = pageVisible && !searching) { spec ->
        item {
            WatchPageHeader(
                title = account?.nickname ?: "网易云音乐",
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
                    label = "网易云音乐",
                    subtitle = "点击切到本地音乐",
                    liveDot = true,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    onClick = onSwitchToLocal,
                )
            }
        }
        // Heartbeat Mode (心动模式)
        item {
            SurfaceButton(
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).transformedHeight(this, spec),
                selected = true,
                click = onOpenHeartbeat,
                transformation = SurfaceTransformation(spec),
            ) {
                Icon(
                    Icons.Rounded.Favorite,
                    null,
                    Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    Text(
                        "心动模式",
                        fontSize = if (isPhone) 14.sp else 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (isPhone) "根据红心喜好智能推送歌曲" else "根据喜好智能推送",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    Icons.Rounded.PlayArrow,
                    "进入心动模式",
                    Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        // Clean 2-per-row primary actions + animated collapsible "更多" drawer (never 3-per-row on Watch)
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
                    NetEaseQuickPill(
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
                    NetEaseQuickPill(
                        icon = Icons.Rounded.AutoAwesome,
                        label = "每日推荐",
                        active = false,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenDaily,
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    var fmLoading by remember { mutableStateOf(false) }
                    NetEaseQuickPill(
                        icon = Icons.Rounded.Radio,
                        label = if (fmLoading) "加载中…" else "私人漫游",
                        active = fmLoading,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (!fmLoading) {
                                fmLoading = true
                                scope.launch {
                                    val fm = runCatching { repository.fetchPersonalFmBatch(targetCount = 12) }.getOrDefault(emptyList())
                                    fmLoading = false
                                    if (fm.isNotEmpty()) {
                                        NetEasePlaybackHost.play(fm.first(), fm, personalFmMode = true)
                                    } else {
                                        Toast.makeText(context, "暂无私人漫游曲目", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        },
                    )
                    var jjLoading by remember { mutableStateOf(false) }
                    NetEaseQuickPill(
                        icon = Icons.Rounded.MusicNote,
                        label = if (jjLoading) "加载中…" else "林俊杰",
                        active = jjLoading,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (!jjLoading) {
                                jjLoading = true
                                scope.launch {
                                    val jjTracks = runCatching {
                                        repository.fetchArtistTopTracks(artistId = 3684L, artistName = "林俊杰", shuffle = true)
                                    }.getOrDefault(emptyList())
                                    jjLoading = false
                                    if (jjTracks.isNotEmpty()) {
                                        NetEasePlaybackHost.play(jjTracks.first(), jjTracks)
                                        Toast.makeText(context, "开始播放林俊杰 · 共 ${jjTracks.size} 首", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, "林俊杰歌曲加载失败，请重试", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        },
                    )
                }
                NetEaseQuickPill(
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
                            NetEaseQuickPill(
                                icon = Icons.Rounded.Leaderboard,
                                label = "音乐榜",
                                active = false,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenToplists,
                            )
                            NetEaseQuickPill(
                                icon = Icons.Rounded.Person,
                                label = "个人主页",
                                active = false,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenProfile,
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            NetEaseQuickPill(
                                icon = Icons.Rounded.Cloud,
                                label = "音乐云盘",
                                active = false,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenCloudDrive,
                            )
                            NetEaseQuickPill(
                                icon = Icons.Rounded.DownloadDone,
                                label = "离线缓存",
                                active = false,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenDownloads,
                            )
                        }
                    }
                }
            }
        }
        // Expandable search bar (only mounted when user explicitly taps 搜索)
        item {
            val reduced = LocalReducedMotion.current
            val searchFocus = remember { FocusRequester() }
            LaunchedEffect(searchFocusNonce) {
                if (searchFocusNonce > 0 && searching && pageVisible) {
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
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                                        textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 13.sp),
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = {
                                            val q = searchQuery.trim()
                                            if (q.isNotBlank()) {
                                                focusManager.clearFocus(force = true)
                                                keyboardController?.hide()
                                                onOpenSearch(q)
                                            }
                                        }),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        decorationBox = { field ->
                                            if (searchQuery.isBlank()) {
                                                Text("搜单曲、歌手或歌单", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            field()
                                        },
                                    )
                                }
                                if (searchQuery.isNotEmpty()) {
                                    Box(
                                        Modifier.size(24.dp).clip(CircleShape).clickable { searchQuery = "" },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Rounded.Clear, "清空", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        } else {
                            Text(
                                searchQuery.ifBlank { "搜单曲、歌手或歌单" },
                                fontSize = if (searchQuery.isBlank()) 11.sp else 13.sp,
                                color = if (searchQuery.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                        }
                    }
                    IconControl(
                        Icons.Rounded.Search,
                        "在线搜索",
                        {
                            val q = searchQuery.trim()
                            if (q.isNotBlank()) {
                                focusManager.clearFocus(force = true)
                                keyboardController?.hide()
                                onOpenSearch(q)
                            }
                        },
                        primary = searchQuery.isNotBlank(),
                    )
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("我的歌单", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "+ 新建歌单",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            newPlaylistName = ""
                            newPlaylistPrivate = false
                            showCreatePlaylistDialog = true
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
                // Playlists front and center!
        if (loading && playlists.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            }
        } else if (errorMessage != null && playlists.isEmpty()) {
            item {
                Text(
                    errorMessage.orEmpty(),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                )
            }
        } else {
            items(playlists, key = { it.id }) { playlist ->
                SurfaceButton(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp).transformedHeight(this, spec),
                    click = { onOpenPlaylist(playlist) },
                    songRow = true,
                    transformation = SurfaceTransformation(spec),
                ) {
                    val cover = rememberNetEaseCover(playlist.coverUrl)
                    NetEaseThumb(cover, playlist.name, Modifier.size(38.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(playlist.name, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${playlist.trackCount} 首", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (playlists.firstOrNull()?.id != playlist.id) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "删除歌单",
                            modifier = Modifier
                                .size(22.dp)
                                .clickable { deletePlaylistTarget = playlist }
                                .padding(2.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        // Secondary management actions placed cleanly below playlists
        item {
            val totalBytes = remember(downloadedTracks) { downloadRepository.totalDownloadedBytes() }
            val dlSubtitle = when {
                downloadedTracks.isNotEmpty() && watchNetEaseCount > 0 ->
                    "本机 ${downloadedTracks.size} 首 · 手表网易云 $watchNetEaseCount 首"
                downloadedTracks.isNotEmpty() ->
                    "${downloadedTracks.size} 首 · ${formatBytes(totalBytes)}"
                watchNetEaseCount > 0 ->
                    "手表网易云已发现 $watchNetEaseCount 首"
                else -> "含本机下载与手表网易云"
            }
            MenuRow(
                Icons.Rounded.DownloadDone,
                "已下载歌曲",
                dlSubtitle,
                onOpenDownloads,
                selected = downloadedTracks.isNotEmpty() || watchNetEaseCount > 0,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        item {
            MenuRow(
                Icons.Rounded.GraphicEq,
                "在线与下载音质",
                quality.label,
                {
                    val nextQ = if (!isPhone && quality == NetEaseQuality.LOSSLESS) NetEaseQuality.STANDARD else quality.next()
                    repository.setQuality(nextQ)
                    com.cloudwrist.music.playback.ExternalPlaybackHost.switchQuality(nextQ)
                },
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        item {
            MenuRow(
                Icons.Rounded.Watch,
                "手表应用联动",
                "同步控制官方网易云会话",
                onSwitchToRemoteSync,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        item {
            MenuRow(
                Icons.AutoMirrored.Rounded.Logout,
                "退出网易云账号",
                account?.nickname.orEmpty(),
                {
                    repository.logout()
                    playlists = emptyList()
                },
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
    }

    val dialogCtx = androidx.compose.ui.platform.LocalContext.current
    if (showCreatePlaylistDialog) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { showCreatePlaylistDialog = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("新建网易云歌单", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                androidx.compose.foundation.text.BasicTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 13.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    decorationBox = { inner ->
                        if (newPlaylistName.isEmpty()) {
                            Text("输入歌单名称", fontSize = 12.sp, color = Color.White.copy(alpha = 0.5f))
                        }
                        inner()
                    },
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { newPlaylistPrivate = !newPlaylistPrivate }
                        .padding(vertical = 4.dp),
                ) {
                    Icon(
                        if (newPlaylistPrivate) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (newPlaylistPrivate) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.6f),
                    )
                    Text("设为隐私歌单（仅自己可见）", fontSize = 12.sp, color = Color.White.copy(alpha = 0.88f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable { showCreatePlaylistDialog = false }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("取消", fontSize = 12.sp, color = Color.White) }
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .clickable {
                                val name = newPlaylistName.trim()
                                if (name.isNotBlank()) {
                                    showCreatePlaylistDialog = false
                                    scope.launch {
                                        val created = repository.createPlaylist(name, newPlaylistPrivate)
                                        if (created != null) {
                                            playlists = listOf(created) + playlists
                                            Toast.makeText(dialogCtx, "已创建歌单「${created.name}」", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(dialogCtx, "创建失败，请检查网络或登录状态", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("创建", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer) }
                }
            }
        }
    }
    deletePlaylistTarget?.let { target ->
        androidx.compose.ui.window.Dialog(onDismissRequest = { deletePlaylistTarget = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("删除歌单", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("确定删除歌单「${target.name}」吗？此操作无法撤销。", fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable { deletePlaylistTarget = null }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("取消", fontSize = 12.sp, color = Color.White) }
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .clickable {
                                deletePlaylistTarget = null
                                scope.launch {
                                    val ok = repository.deletePlaylist(target.id)
                                    if (ok) {
                                        playlists = playlists.filterNot { it.id == target.id }
                                        Toast.makeText(dialogCtx, "已删除歌单", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(dialogCtx, "无法删除（仅支持删除自己创建的歌单）", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("删除", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer) }
                }
            }
        }
    }
}


@Composable
private fun NetEaseQuickPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
internal fun NetEaseTrackListPage(
    title: String,
    loader: suspend () -> List<NetEaseTrack>,
    emptyMessage: String,
    repository: NetEaseDirectRepository,
    downloadRepository: NetEaseDownloadRepository,
    lyricsRepository: LyricsRepository,
    activeNetEaseSongId: Long?,
    onPlayTrack: (NetEaseTrack, List<NetEaseTrack>) -> Unit,
    onDownloadsChanged: () -> Unit,
    onPlayNext: ((NetEaseTrack) -> Unit)? = null,
    loadMore: (suspend (Int) -> List<NetEaseTrack>)? = null,
    progressiveLoader: (suspend ((List<NetEaseTrack>, Int) -> Unit) -> List<NetEaseTrack>)? = null,
    playlistId: Long? = null,
    onOpenSimilar: ((NetEaseTrack) -> Unit)? = null,
    headerExtra: (@Composable () -> Unit)? = null,
) {
    val downloadStatuses by downloadRepository.statuses.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val dlQuality = LocalUiCustomization.current.downloadQuality
    val haptics = rememberWatchHaptics()
    val isPhone = LocalIsPhone.current
    var tracks by remember { mutableStateOf<List<NetEaseTrack>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var hasMore by remember(title, loadMore) { mutableStateOf(loadMore != null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var expectedTotal by remember { mutableIntStateOf(0) }
    var addToPlaylistTarget by remember { mutableStateOf<NetEaseTrack?>(null) }
    var watchActionTrack by remember { mutableStateOf<NetEaseTrack?>(null) }
    var userPlaylists by remember { mutableStateOf<List<NetEasePlaylist>>(emptyList()) }
    var playlistSubscribed by remember(playlistId) { mutableStateOf(false) }
    var filterQuery by remember(title) { mutableStateOf("") }
    var sortMode by remember(title) { mutableIntStateOf(0) } // 0=默认, 1=歌名, 2=歌手
    val displayTracks = remember(tracks, filterQuery, sortMode) {
        val q = filterQuery.trim()
        val filtered = if (q.isEmpty()) tracks else tracks.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.artist.contains(q, ignoreCase = true) ||
                it.album.contains(q, ignoreCase = true)
        }
        when (sortMode) {
            1 -> filtered.sortedBy { it.title.lowercase() }
            2 -> filtered.sortedBy { it.artist.lowercase() }
            else -> filtered
        }
    }
    val ctx = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(title) {
        loading = true
        errorMessage = null
        expectedTotal = 0
        try {
            tracks = if (progressiveLoader != null) {
                progressiveLoader { partial, total ->
                    tracks = partial
                    expectedTotal = total
                }
            } else {
                loader()
            }
            if (tracks.isEmpty()) errorMessage = emptyMessage
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (tracks.isEmpty()) errorMessage = "加载失败，请检查网络"
        } finally {
            loading = false
        }
    }

    WatchList(compact = !isPhone) { spec ->
        item { WatchPageHeader(title, SurfaceTransformation(spec)) }
        if (headerExtra != null) { item { headerExtra() } }
        if (tracks.isNotEmpty()) {
            item {
                val countLabel = if (loading && expectedTotal > tracks.size) {
                    "正在加载全部歌曲 ${tracks.size} / $expectedTotal 首…"
                } else {
                    "共 ${tracks.size} 首"
                }
                Text(
                    countLabel,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                )
                if (tracks.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.foundation.text.BasicTextField(
                            value = filterQuery,
                            onValueChange = { filterQuery = it },
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 12.sp,
                            ),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            decorationBox = { inner ->
                                if (filterQuery.isEmpty()) {
                                    Text("歌单内筛选（歌名/歌手）", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                                }
                                inner()
                            },
                        )
                        val sortLabel = when (sortMode) {
                            1 -> "歌名"
                            2 -> "歌手"
                            else -> "默认"
                        }
                        Text(
                            "排序:$sortLabel",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                                .clickable { sortMode = (sortMode + 1) % 3 }
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            item {
                val failedTasks by downloadRepository.failedTasks.collectAsStateWithLifecycle()
                var batchRunning by remember { mutableStateOf(false) }
                var batchProgressText by remember { mutableStateOf("") }
                var retryRunning by remember { mutableStateOf(false) }
                val concurrency = if (isPhone) 3 else 2
                Column(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NetEaseQuickPill(
                            icon = Icons.Rounded.DownloadForOffline,
                            label = if (batchRunning) batchProgressText.ifBlank { "下载中…" } else if (isPhone) "下载全部" else "全部下载",
                            active = batchRunning,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (batchRunning) return@NetEaseQuickPill
                                haptics.tap()
                                val targetList = displayTracks.ifEmpty { tracks }
                                if (targetList.isEmpty()) return@NetEaseQuickPill
                                batchRunning = true
                                batchProgressText = "0/${targetList.size}"
                                scope.launch {
                                    val (ok, fail) = downloadRepository.downloadBatchConcurrently(
                                        tracks = targetList,
                                        directRepo = repository,
                                        lyricsRepo = lyricsRepository,
                                        quality = dlQuality,
                                        concurrency = concurrency,
                                    ) { done, total, _ ->
                                        batchProgressText = "$done/$total"
                                    }
                                    batchRunning = false
                                    batchProgressText = ""
                                    if (ok > 0) onDownloadsChanged()
                                    val msg = when {
                                        ok == 0 && fail == 0 -> "当前列表歌曲均已下载"
                                        fail == 0 -> "多线程下载完成 · 共 $ok 首"
                                        else -> "完成 $ok 首，失败 $fail 首（可一键重试）"
                                    }
                                    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                        )
                        if (playlistId != null && playlistId > 0L) {
                            NetEaseQuickPill(
                                icon = if (playlistSubscribed) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd,
                                label = if (playlistSubscribed) "已收藏" else if (isPhone) "收藏歌单" else "收藏",
                                active = playlistSubscribed,
                                modifier = Modifier.weight(if (isPhone) 0.85f else 0.78f),
                                onClick = {
                                    haptics.tap()
                                    val next = !playlistSubscribed
                                    scope.launch {
                                        val ok = repository.subscribePlaylist(playlistId, next)
                                        if (ok) {
                                            playlistSubscribed = next
                                            Toast.makeText(ctx, if (next) "已收藏歌单" else "已取消收藏", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(ctx, "操作失败，请先登录网易云", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                            )
                        }
                    }
                    if (failedTasks.isNotEmpty()) {
                        NetEaseQuickPill(
                            icon = Icons.Rounded.Refresh,
                            label = if (retryRunning) "重试中…" else if (isPhone) "重试失败下载 (${failedTasks.size} 首)" else "重试失败 (${failedTasks.size})",
                            active = true,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                if (retryRunning) return@NetEaseQuickPill
                                haptics.tap()
                                retryRunning = true
                                scope.launch {
                                    val (ok, fail) = downloadRepository.retryAllFailed(
                                        directRepo = repository,
                                        lyricsRepo = lyricsRepository,
                                        concurrency = concurrency,
                                    )
                                    retryRunning = false
                                    if (ok > 0) onDownloadsChanged()
                                    Toast.makeText(
                                        ctx,
                                        if (fail == 0) "全部重试成功 ($ok 首)" else "重试成功 $ok 首，仍失败 $fail 首",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                        )
                    }
                }
            }
        }
        if (loading && tracks.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 22.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            }
        } else if (errorMessage != null && tracks.isEmpty()) {
            item {
                Text(
                    errorMessage.orEmpty(),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                )
            }
        } else {
            itemsIndexed(displayTracks, key = { idx, t -> "${t.id}_$idx" }) { _, track ->
                val current = activeNetEaseSongId == track.id
                val dlStatus = downloadStatuses[track.id] ?: DownloadStatus.NotDownloaded
                SurfaceButton(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).transformedHeight(this, spec),
                    selected = current,
                    click = { onPlayTrack(track, displayTracks) },
                    songRow = true,
                    transformation = SurfaceTransformation(spec),
                ) {
                    val cover = rememberNetEaseCover(track.coverUrl)
                    NetEaseThumb(cover, track.title, Modifier.size(38.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(
                            track.title,
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (current) MaterialTheme.colorScheme.primary else Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            when (dlStatus) {
                                is DownloadStatus.Downloading -> "下载中 ${(dlStatus.progress * 100).toInt()}%"
                                is DownloadStatus.Downloaded -> "${track.artist} · 已下载"
                                is DownloadStatus.Failed -> dlStatus.reason
                                DownloadStatus.NotDownloaded -> track.artist
                            },
                            fontSize = 10.sp,
                            color = if (dlStatus is DownloadStatus.Failed) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (isPhone) {
                        if (onPlayNext != null && !current) {
                            Box(
                                Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .clickable {
                                        haptics.tap()
                                        onPlayNext(track)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, "下一首播放", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.width(4.dp))
                        }
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable {
                                    haptics.tap()
                                    addToPlaylistTarget = track
                                    if (userPlaylists.isEmpty()) {
                                        scope.launch {
                                            userPlaylists = runCatching { repository.fetchPlaylists() }.getOrDefault(emptyList())
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.LibraryAdd, "添加到歌单", Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(4.dp))
                        TrackDownloadAction(
                            status = dlStatus,
                            playing = current,
                            onDownload = {
                                haptics.tap()
                                scope.launch {
                                    val res = downloadRepository.downloadTrack(track, repository, lyricsRepository, dlQuality)
                                    if (res.isSuccess) onDownloadsChanged()
                                }
                            },
                        )
                    } else {
                        // On Watch: single compact MoreVert button so track titles are never truncated to "……"!
                        Box(
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable {
                                    haptics.tap()
                                    watchActionTrack = track
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (dlStatus is DownloadStatus.Downloading) Icons.Rounded.Downloading else Icons.Rounded.MoreVert,
                                "更多操作",
                                Modifier.size(16.dp),
                                tint = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (loadMore != null && hasMore) {
                item {
                    SurfaceButton(
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        enabled = !loadingMore,
                        click = {
                            scope.launch {
                                loadingMore = true
                                try {
                                    val extra = loadMore(tracks.size)
                                    val existing = tracks.mapTo(HashSet()) { it.id }
                                    val merged = extra.filter { it.id !in existing }
                                    if (merged.isEmpty()) {
                                        hasMore = false
                                    } else {
                                        tracks = tracks + merged
                                    }
                                } finally {
                                    loadingMore = false
                                }
                            }
                        },
                        transformation = SurfaceTransformation(spec),
                    ) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            if (loadingMore) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp))
                            } else {
                                Text("加载更多歌曲", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
    val actionTrack = watchActionTrack
    BackHandler(enabled = actionTrack != null) { watchActionTrack = null }
    if (actionTrack != null) {
        val actionDlStatus = downloadStatuses[actionTrack.id] ?: DownloadStatus.NotDownloaded
        val trackActions = buildList {
            if (onPlayNext != null) {
                add(
                    QuickMenuAction(
                        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        label = "下一首",
                        onClick = {
                            watchActionTrack = null
                            onPlayNext(actionTrack)
                        },
                    ),
                )
            }
            add(
                QuickMenuAction(
                    icon = Icons.Rounded.LibraryAdd,
                    label = "收藏歌单",
                    onClick = {
                        watchActionTrack = null
                        addToPlaylistTarget = actionTrack
                        if (userPlaylists.isEmpty()) {
                            scope.launch {
                                userPlaylists = runCatching { repository.fetchPlaylists() }.getOrDefault(emptyList())
                            }
                        }
                    },
                ),
            )
            val dlDone = actionDlStatus is DownloadStatus.Downloaded
            val dlBusy = actionDlStatus is DownloadStatus.Downloading
            add(
                QuickMenuAction(
                    icon = when (actionDlStatus) {
                        is DownloadStatus.Downloaded -> Icons.Rounded.DownloadDone
                        is DownloadStatus.Downloading -> Icons.Rounded.Downloading
                        else -> Icons.Rounded.Download
                    },
                    label = when (actionDlStatus) {
                        is DownloadStatus.Downloaded -> "已下载"
                        is DownloadStatus.Downloading -> "${(actionDlStatus.progress * 100).toInt()}%"
                        else -> "下载"
                    },
                    active = dlDone,
                    enabled = !dlBusy,
                    onClick = {
                        if (!dlDone && !dlBusy) {
                            watchActionTrack = null
                            scope.launch {
                                val res = downloadRepository.downloadTrack(actionTrack, repository, lyricsRepository, dlQuality)
                                if (res.isSuccess) onDownloadsChanged()
                            }
                        }
                    },
                ),
            )
            if (onOpenSimilar != null) {
                add(
                    QuickMenuAction(
                        icon = Icons.Rounded.AutoAwesome,
                        label = "相似推荐",
                        onClick = {
                            watchActionTrack = null
                            onOpenSimilar(actionTrack)
                        },
                    ),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.92f)),
        ) {
            WatchList(compact = !isPhone) { spec ->
                item { WatchPageHeader("曲目选项", SurfaceTransformation(spec)) }
                item {
                    Text(
                        "${actionTrack.title} · ${actionTrack.artist}",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                item { QuickActionGrid(actions = trackActions, columns = if (isPhone) 3 else 2) }
                item {
                    NetEaseQuickPill(
                        icon = Icons.Rounded.Close,
                        label = "返回列表",
                        active = false,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        onClick = { watchActionTrack = null },
                    )
                }
            }
        }
    }
    val targetTrack = addToPlaylistTarget
    BackHandler(enabled = targetTrack != null) { addToPlaylistTarget = null }
    if (targetTrack != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.78f))
                .clickable { addToPlaylistTarget = null }
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable(enabled = false) {}
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "收藏到歌单",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                Text(
                    targetTrack.title,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (userPlaylists.isEmpty()) {
                    Text(
                        "正在读取歌单…",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        userPlaylists.forEach { pl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .clickable {
                                        addToPlaylistTarget = null
                                        scope.launch {
                                            val ok = repository.addTrackToPlaylist(pl.id, targetTrack.id)
                                            Toast.makeText(
                                                ctx,
                                                if (ok) "已加入「${pl.name}」" else "加入歌单失败，请检查权限",
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    pl.name,
                                    fontSize = 12.sp,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    "${pl.trackCount}首",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
internal fun NetEaseHeartbeatPage(
    repository: NetEaseDirectRepository,
    downloadRepository: NetEaseDownloadRepository,
    lyricsRepository: LyricsRepository,
    activeNetEaseSongId: Long?,
    initialSeedSongId: Long?,
    onPlayTrack: (NetEaseTrack, List<NetEaseTrack>) -> Unit,
    onDownloadsChanged: () -> Unit,
) {
    val downloadStatuses by downloadRepository.statuses.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val dlQuality = LocalUiCustomization.current.downloadQuality
    val haptics = rememberWatchHaptics()
    val isPhone = LocalIsPhone.current

    var tracks by remember { mutableStateOf<List<NetEaseTrack>>(emptyList()) }
    var sourceLabel by remember { mutableStateOf("正在根据喜好生成心动歌单…") }
    var loading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun loadBatch(seedId: Long?) {
        scope.launch {
            loading = true
            errorMessage = null
            try {
                val prevIds = if (seedId == null) tracks.mapTo(HashSet()) { it.id } else emptySet()
                val batch = repository.fetchHeartbeatTracks(seedSongId = seedId, excludeIds = prevIds)
                tracks = batch.tracks
                sourceLabel = batch.sourceLabel
                if (tracks.isEmpty()) {
                    errorMessage = batch.sourceLabel
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (tracks.isEmpty()) errorMessage = "心动模式加载失败，请检查网络"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        loadBatch(initialSeedSongId)
    }

    WatchList(compact = !isPhone) { spec ->
        item { WatchPageHeader("心动模式", SurfaceTransformation(spec), action = { loadBatch(null) }) }
        item {
            Text(
                if (tracks.isNotEmpty()) "$sourceLabel · 共 ${tracks.size} 首" else sourceLabel,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            )
        }
        if (tracks.isNotEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    NetEaseQuickPill(
                        icon = Icons.Rounded.Favorite,
                        label = "立即播放",
                        active = true,
                        modifier = Modifier.weight(1f),
                        onClick = { onPlayTrack(tracks.first(), tracks) },
                    )
                    NetEaseQuickPill(
                        icon = Icons.Rounded.Refresh,
                        label = if (loading) "刷新中…" else "换一批",
                        active = false,
                        modifier = Modifier.weight(1f),
                        onClick = { if (!loading) loadBatch(null) },
                    )
                }
            }
        }
        if (loading && tracks.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 22.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            }
        } else if (errorMessage != null && tracks.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        errorMessage.orEmpty(),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    NetEaseQuickPill(
                        icon = Icons.Rounded.Refresh,
                        label = "重试",
                        active = false,
                        onClick = { loadBatch(null) },
                    )
                }
            }
        } else {
            itemsIndexed(tracks, key = { idx, t -> "hb_${t.id}_$idx" }) { _, track ->
                val current = activeNetEaseSongId == track.id
                val dlStatus = downloadStatuses[track.id] ?: DownloadStatus.NotDownloaded
                SurfaceButton(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).transformedHeight(this, spec),
                    selected = current,
                    click = { onPlayTrack(track, tracks) },
                    songRow = true,
                    transformation = SurfaceTransformation(spec),
                ) {
                    val cover = rememberNetEaseCover(track.coverUrl)
                    NetEaseThumb(cover, track.title, Modifier.size(38.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(
                            track.title,
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (current) MaterialTheme.colorScheme.primary else Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            when (dlStatus) {
                                is DownloadStatus.Downloading -> "下载中 ${(dlStatus.progress * 100).toInt()}%"
                                is DownloadStatus.Downloaded -> "${track.artist} · 已下载"
                                is DownloadStatus.Failed -> dlStatus.reason
                                DownloadStatus.NotDownloaded -> track.artist
                            },
                            fontSize = 10.sp,
                            color = if (dlStatus is DownloadStatus.Failed) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TrackDownloadAction(
                        status = dlStatus,
                        playing = current,
                        onDownload = {
                            haptics.tap()
                            scope.launch {
                                val res = downloadRepository.downloadTrack(track, repository, lyricsRepository, dlQuality)
                                if (res.isSuccess) onDownloadsChanged()
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun NetEaseDownloadsPage(
    downloadRepository: NetEaseDownloadRepository,
    watchNetEaseSongs: List<Song>,
    activeNetEaseSongId: Long?,
    activeLocalMediaId: String?,
    onPlayTrack: (NetEaseTrack, List<NetEaseTrack>) -> Unit,
    onPlayWatchSong: (Song, List<Song>) -> Unit,
    onRescanWatch: () -> Unit,
    onDownloadsChanged: () -> Unit,
    directRepository: NetEaseDirectRepository? = null,
) {
    val downloadedTracks by downloadRepository.tracks.collectAsStateWithLifecycle()
    val failedTasks by downloadRepository.failedTasks.collectAsStateWithLifecycle()
    val autoWifiCache by downloadRepository.autoCacheLikedOnWifi.collectAsStateWithLifecycle()
    val maxCacheMb by downloadRepository.maxCacheSizeMb.collectAsStateWithLifecycle()
    val isPhone = LocalIsPhone.current
    val scope = rememberCoroutineScope()
    val haptics = rememberWatchHaptics()
    val context = LocalContext.current
    var syncingWifi by remember { mutableStateOf(false) }
    var retryingFailed by remember { mutableStateOf(false) }
    var retryProgressText by remember { mutableStateOf("") }

    WatchList(compact = !isPhone) { spec ->
        item { WatchPageHeader("已下载", SurfaceTransformation(spec), action = onRescanWatch) }
        item {
            var cacheRefreshNonce by remember { mutableIntStateOf(0) }
            var offloadOn by remember { mutableStateOf(com.cloudwrist.music.playback.AudioOffloadPrefs.isEnabled(context)) }
            val storageStats = remember(downloadedTracks.size, watchNetEaseSongs.size, cacheRefreshNonce) {
                fun dirSize(f: java.io.File?): Long {
                    if (f == null || !f.exists()) return 0L
                    if (f.isFile) return f.length()
                    return f.listFiles()?.sumOf { dirSize(it) } ?: 0L
                }
                val dlBytes = runCatching {
                    dirSize(java.io.File(context.filesDir, "netease_downloads")) +
                        dirSize(context.getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC))
                }.getOrDefault(0L)
                val cacheBytes = runCatching { dirSize(context.cacheDir) }.getOrDefault(0L)
                val stat = runCatching { android.os.StatFs(context.filesDir.absolutePath) }.getOrNull()
                val freeBytes = stat?.availableBytes ?: 0L
                val totalBytes = stat?.totalBytes?.coerceAtLeast(1L) ?: 1L
                Triple(dlBytes, cacheBytes, freeBytes to totalBytes)
            }
            val dlMb = storageStats.first / (1024.0 * 1024.0)
            val cacheMb = storageStats.second / (1024.0 * 1024.0)
            val freeGb = storageStats.third.first / (1024.0 * 1024.0 * 1024.0)
            val usedRatio = ((storageStats.first + storageStats.second).toDouble() / (storageStats.first + storageStats.second + storageStats.third.first).coerceAtLeast(1L)).toFloat().coerceIn(0.03f, 1f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "音乐存储总览",
                        fontSize = if (isPhone) 13.sp else 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        String.format("可用 %.1f GB", freeGb),
                        fontSize = if (isPhone) 11.sp else 10.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.12f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(usedRatio)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
                Text(
                    String.format("已下载 %.1f MB（%d 首） · 缓存 %.1f MB", dlMb, (downloadedTracks.size + watchNetEaseSongs.size), cacheMb),
                    fontSize = if (isPhone) 11.sp else 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    NetEaseQuickPill(
                        icon = Icons.Rounded.CleaningServices,
                        label = "清理缓存",
                        active = false,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptics.tap()
                            scope.launch(Dispatchers.IO) {
                                runCatching {
                                    context.cacheDir.listFiles()?.forEach { child ->
                                        if (child.name != "posters") child.deleteRecursively()
                                    }
                                }
                                withContext(Dispatchers.Main) {
                                    cacheRefreshNonce++
                                    Toast.makeText(context, "已清理临时音频与图片缓存", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                    )
                    NetEaseQuickPill(
                        icon = Icons.Rounded.BatterySaver,
                        label = if (offloadOn) "省电卸载:开" else "省电卸载:关",
                        active = offloadOn,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptics.tap()
                            offloadOn = !offloadOn
                            com.cloudwrist.music.playback.AudioOffloadPrefs.setEnabled(context, offloadOn)
                            Toast.makeText(
                                context,
                                if (offloadOn) "已开启硬件音频卸载省电（下次切歌生效）" else "已关闭硬件音频卸载",
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                    )
                }
            }
        }
        if (failedTasks.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f))
                        .border(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "下载失败 / 中断（${failedTasks.size} 首）",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error,
                    )
                    failedTasks.take(4).forEach { ft ->
                        Text(
                            "• ${ft.title} · ${ft.reason}",
                            fontSize = 10.sp,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (failedTasks.size > 4) {
                        Text(
                            "… 另有 ${failedTasks.size - 4} 首未完成",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NetEaseQuickPill(
                            icon = Icons.Rounded.Refresh,
                            label = if (retryingFailed) retryProgressText.ifBlank { "重试中…" } else if (isPhone) "重试失败任务" else "重试失败",
                            active = true,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (retryingFailed) return@NetEaseQuickPill
                                haptics.tap()
                                retryingFailed = true
                                retryProgressText = "0/${failedTasks.size}"
                                scope.launch {
                                    val (ok, fail) = downloadRepository.retryAllFailed(
                                        directRepo = directRepository,
                                        concurrency = if (isPhone) 3 else 2,
                                    ) { done, total, _ ->
                                        retryProgressText = "$done/$total"
                                    }
                                    retryingFailed = false
                                    retryProgressText = ""
                                    if (ok > 0) onDownloadsChanged()
                                    Toast.makeText(
                                        context,
                                        if (fail == 0) "全部重试成功 · 共 $ok 首" else "重试成功 $ok 首，仍失败 $fail 首",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                        )
                        NetEaseQuickPill(
                            icon = Icons.Rounded.ClearAll,
                            label = "清空",
                            active = false,
                            modifier = Modifier.weight(0.55f),
                            onClick = {
                                haptics.tap()
                                downloadRepository.clearAllFailures()
                            },
                        )
                    }
                }
            }
        }
        item {
            ToggleRow(
                title = "仅 Wi-Fi 自动缓存红心前 30 首",
                subtitle = if (autoWifiCache) "连上 Wi-Fi 时自动离线红心歌单" else "关闭后仅手动点击下载",
                checked = autoWifiCache,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
                click = {
                    haptics.tap()
                    val next = !autoWifiCache
                    downloadRepository.setAutoCacheLikedOnWifi(next)
                    if (next && directRepository != null) {
                        syncingWifi = true
                        scope.launch {
                            val count = runCatching { downloadRepository.syncLikedTopTracksIfWifi(directRepository, limit = 30) }.getOrDefault(0)
                            syncingWifi = false
                            if (count > 0) {
                                Toast.makeText(context, "Wi-Fi 已同步缓存 $count 首红心曲目", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
            )
        }
        item {
            val totalMb = (downloadRepository.totalDownloadedBytes() / (1024L * 1024L)).toInt()
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    "缓存上限（已用 ${totalMb}MB · 超出自动清理旧歌）",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(0 to "不限", 500 to "500M", 1024 to "1G", 2048 to "2G").forEach { (mb, label) ->
                        val active = maxCacheMb == mb
                        Box(
                            Modifier
                                .weight(1f)
                                .height(28.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (active) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainer,
                                )
                                .clickable {
                                    haptics.tap()
                                    scope.launch { downloadRepository.setMaxCacheSizeMb(mb) }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                fontSize = 10.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        if (syncingWifi) {
            item {
                Text(
                    "正在 Wi-Fi 环境下后台同步红心歌单…",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                )
            }
        }
        if (downloadedTracks.isEmpty() && watchNetEaseSongs.isEmpty() && failedTasks.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 18.dp, horizontal = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Rounded.DownloadForOffline, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(8.dp))
                    Text("还没有离线歌曲", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "可在歌单/榜单/搜索中点击下载，或点击右上角刷新扫描手表端网易云已下载的歌曲。",
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        if (downloadedTracks.isNotEmpty()) {
            item {
                Text(
                    "本应用已下载 (${downloadedTracks.size})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
                    textAlign = TextAlign.Center,
                )
            }
            val queue = downloadedTracks.map { it.toNetEaseTrack() }
            items(downloadedTracks, key = { "app-${it.id}" }) { dl ->
                val track = dl.toNetEaseTrack()
                val current = activeNetEaseSongId == dl.id
                SurfaceButton(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).transformedHeight(this, spec),
                    selected = current,
                    click = { onPlayTrack(track, queue) },
                    songRow = true,
                    transformation = SurfaceTransformation(spec),
                ) {
                    val cover = rememberNetEaseCover(track.coverUrl)
                    NetEaseThumb(cover, dl.title, Modifier.size(38.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(
                            dl.title,
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (current) MaterialTheme.colorScheme.primary else Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val dlQualityTag = when (dl.quality.lowercase()) {
                            "dolby" -> "杜比"
                            "lossless", "hires" -> "FLAC"
                            "exhigh" -> "320k"
                            "standard" -> "128k"
                            else -> dl.quality.uppercase()
                        }
                        Text(
                            "${dl.artist} · $dlQualityTag · ${formatBytes(dl.fileSizeBytes)}",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val targetUpgradeQuality = directRepository?.quality?.collectAsStateWithLifecycle()?.value
                    if (directRepository != null && targetUpgradeQuality != null && !dl.quality.equals(targetUpgradeQuality.level, ignoreCase = true) && dl.id > 0L) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) {
                                    haptics.tap()
                                    Toast.makeText(context, "正在按 ${targetUpgradeQuality.label} 重新下载《${dl.title}》…", Toast.LENGTH_SHORT).show()
                                    scope.launch {
                                        val res = downloadRepository.downloadTrack(
                                            track = track,
                                            directRepo = directRepository,
                                            quality = targetUpgradeQuality,
                                        )
                                        if (res.isSuccess) {
                                            Toast.makeText(context, "已升级《${dl.title}》为 ${targetUpgradeQuality.label}", Toast.LENGTH_SHORT).show()
                                            onDownloadsChanged()
                                        } else {
                                            Toast.makeText(context, res.exceptionOrNull()?.message ?: "升级下载失败", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.HighQuality,
                                "按当前音质重新下载",
                                Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                    if (LocalIsPhone.current) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) {
                                    haptics.tap()
                                    Toast.makeText(context, "正在通过 Wi-Fi 发送《${dl.title}》到手表…", Toast.LENGTH_SHORT).show()
                                    scope.launch {
                                        val (_, msg) = DeviceSyncScheduler.sendTrackToWatch(dl)
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Watch,
                                "传歌到手表",
                                Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                haptics.tap()
                                scope.launch {
                                    downloadRepository.deleteDownload(dl.id)
                                    onDownloadsChanged()
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            "删除下载",
                            Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (watchNetEaseSongs.isNotEmpty()) {
            item {
                Text(
                    "手表网易云已下载 (${watchNetEaseSongs.size})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
                    textAlign = TextAlign.Center,
                )
            }
            items(watchNetEaseSongs, key = { "watch-${it.id}" }) { song ->
                val current = activeLocalMediaId == song.id.toString()
                SurfaceButton(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).transformedHeight(this, spec),
                    selected = current,
                    click = { onPlayWatchSong(song, watchNetEaseSongs) },
                    songRow = true,
                    transformation = SurfaceTransformation(spec),
                ) {
                    Icon(
                        Icons.Rounded.Watch,
                        null,
                        Modifier.size(20.dp),
                        tint = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(
                            song.title,
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (current) MaterialTheme.colorScheme.primary else Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${song.artist} · 手表网易云",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (current) {
                        NowPlayingEqualizer(playing = true, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
internal fun NetEaseToplistPage(
    repository: NetEaseDirectRepository,
    onOpenChart: (NetEaseToplist) -> Unit,
) {
    var charts by remember { mutableStateOf<List<NetEaseToplist>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        loading = true
        charts = runCatching { repository.fetchToplists() }.getOrDefault(emptyList())
        loading = false
    }

    WatchList(compact = true) { spec ->
        item { WatchPageHeader("网易云音乐榜", SurfaceTransformation(spec)) }
        if (loading && charts.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 22.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            }
        } else {
            items(charts, key = { it.id }) { chart ->
                SurfaceButton(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).transformedHeight(this, spec),
                    click = { onOpenChart(chart) },
                    songRow = true,
                    transformation = SurfaceTransformation(spec),
                ) {
                    val cover = rememberNetEaseCover(chart.coverUrl)
                    NetEaseThumb(cover, chart.name, Modifier.size(38.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(
                            chart.name,
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val sub = listOfNotNull(
                            chart.updateFrequency.takeIf { it.isNotBlank() },
                            chart.trackCount.takeIf { it > 0 }?.let { "${it} 首" },
                        ).joinToString(" · ").ifBlank { "官方榜单" }
                        Text(sub, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun NetEaseProfilePage(
    repository: NetEaseDirectRepository,
) {
    var profile by remember { mutableStateOf<NetEaseUserProfile?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshNonce) {
        loading = true
        profile = runCatching { repository.fetchUserProfile() }.getOrNull()
        loading = false
    }

    WatchList(compact = true) { spec ->
        item { WatchPageHeader("网易云主页", SurfaceTransformation(spec), action = { refreshNonce++ }) }
        val p = profile
        if (loading && p == null) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 22.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            }
        } else if (p == null) {
            item {
                Text(
                    "无法获取主页信息，请检查网络或重新登录",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                )
            }
        } else {
            // Hero avatar + nickname + VIP & village-age pill
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val avatar = rememberNetEaseCover(p.avatarUrl)
                    Box(
                        Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.72f), CircleShape)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (avatar != null) {
                            val avatarImage = remember(avatar) { avatar.asImageBitmap() }
                            Image(
                                bitmap = avatarImage,
                                contentDescription = p.nickname,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            )
                        } else {
                            Icon(Icons.Rounded.Person, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            p.nickname,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 126.dp),
                        )
                        if (p.vipType > 0) {
                            Spacer(Modifier.width(5.dp))
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    "VIP",
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    val ageLabel = if (p.createDays >= 365) "${"%.1f".format(p.createDays / 365.0)} 年" else "${p.createDays} 天"
                    Text(
                        "Lv.${p.level} · 村龄 $ageLabel",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            // 2-Column Stat Cards (non-clickable info tiles — zero fake chevrons, real official duration!)
            item {
                val (durationTitle, durationValue, durationNote) = when {
                    p.totalListenSeconds > 0L -> Triple(
                        "总听歌时长",
                        formatListenDuration(p.totalListenSeconds),
                        if (p.weekListenSeconds > 0L) "本周 ${formatListenDuration(p.weekListenSeconds)}" else "官方同步",
                    )
                    p.weekListenSeconds > 0L -> Triple(
                        "本周听歌",
                        formatListenDuration(p.weekListenSeconds),
                        "总时长需VIP",
                    )
                    else -> Triple(
                        "听歌时长",
                        "未公开",
                        "仅支持官方数据",
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ProfileStatCard(
                        icon = Icons.Rounded.Headphones,
                        label = "累计听歌",
                        value = "${p.listenSongs}",
                        sub = "首",
                        modifier = Modifier.weight(1f),
                    )
                    ProfileStatCard(
                        icon = Icons.Rounded.Schedule,
                        label = durationTitle,
                        value = durationValue,
                        sub = durationNote,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item {
                val scrobbleStatus by NetEaseDirectRepository.lastScrobbleStatus.collectAsStateWithLifecycle()
                if (scrobbleStatus.isNotBlank()) {
                    Text(
                        text = "听歌打卡：$scrobbleStatus",
                        fontSize = if (LocalIsPhone.current) 11.sp else 9.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }

            // Visual Level Progress Card
            item {
                val remaining = (p.nextPlayCount - p.nowPlayCount).coerceAtLeast(0)
                val pct = (p.levelProgress * 100f).toInt().coerceIn(0, 100)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.MilitaryTech, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(4.dp))
                            Text("云村等级", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                        Text(
                            if (p.level >= 10) "Lv.10 · 满级" else "Lv.${p.level} · $pct%",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(if (p.level >= 10) 1f else p.levelProgress.coerceIn(0.03f, 1f))
                                .clip(RoundedCornerShape(999.dp))
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                    if (p.nextPlayCount > 0 && p.level < 10) {
                        Spacer(Modifier.height(5.dp))
                        Text(
                            "距 Lv.${p.level + 1} 还需听歌 $remaining 首 (${p.nowPlayCount}/${p.nextPlayCount})",
                            fontSize = 9.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // 3-Column Compact Social & Playlist Metrics
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f))
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ProfileMetricColumn("关注", p.follows.toString(), Modifier.weight(1f))
                    Box(Modifier.width(1.dp).height(20.dp).background(Color.White.copy(alpha = 0.12f)))
                    ProfileMetricColumn("粉丝", p.followeds.toString(), Modifier.weight(1f))
                    Box(Modifier.width(1.dp).height(20.dp).background(Color.White.copy(alpha = 0.12f)))
                    ProfileMetricColumn("歌单", p.playlistCount.toString(), Modifier.weight(1f))
                }
            }

            if (p.signature.isNotBlank()) {
                item {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.84f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text("个人简介", fontSize = 10.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(3.dp))
                        Text(p.signature, fontSize = 11.sp, lineHeight = 15.sp, color = Color.White.copy(alpha = 0.88f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileStatCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(4.dp))
        Text(
            value,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            label,
            fontSize = 9.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        if (sub.isNotBlank()) {
            Text(
                sub,
                fontSize = 8.sp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ProfileMetricColumn(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
        Text(label, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

internal fun formatListenDuration(seconds: Long): String {
    if (seconds <= 0L) return "0 分钟"
    val totalMinutes = seconds / 60L
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return when {
        hours >= 100L -> "${hours} 小时"
        hours >= 10L -> "${"%.1f".format(seconds / 3600.0)} 小时"
        hours > 0L -> if (mins > 0L) "${hours}时${mins}分" else "${hours} 小时"
        else -> "${totalMinutes.coerceAtLeast(1L)} 分钟"
    }
}

@Composable
private fun TrackDownloadAction(
    status: DownloadStatus,
    playing: Boolean,
    onDownload: () -> Unit,
) {
    when (status) {
        is DownloadStatus.Downloading -> {
            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { status.progress.coerceIn(0.05f, 1f) },
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.5.dp,
                )
            }
        }
        is DownloadStatus.Downloaded -> {
            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                if (playing) {
                    NowPlayingEqualizer(playing = true, color = MaterialTheme.colorScheme.primary)
                } else {
                    Icon(
                        Icons.Rounded.DownloadDone,
                        "已下载",
                        Modifier.size(19.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        is DownloadStatus.Failed, DownloadStatus.NotDownloaded -> {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f))
                    .clickable(role = Role.Button, onClick = onDownload),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (status is DownloadStatus.Failed) Icons.Rounded.Refresh else Icons.Rounded.Download,
                    "下载歌曲",
                    Modifier.size(18.dp),
                    tint = if (status is DownloadStatus.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_048_576L -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes > 0L -> "${(bytes / 1024L).coerceAtLeast(1L)} KB"
    else -> "0 KB"
}

@Composable
internal fun NetEaseSearchResultsPage(
    query: String,
    repository: NetEaseDirectRepository,
    downloadRepository: NetEaseDownloadRepository,
    lyricsRepository: LyricsRepository,
    activeNetEaseSongId: Long?,
    onPlayTrack: (NetEaseTrack, List<NetEaseTrack>) -> Unit,
    onOpenPlaylist: (NetEasePlaylist) -> Unit,
    onDownloadsChanged: () -> Unit,
    onPlayNext: ((NetEaseTrack) -> Unit)? = null,
    onOpenSimilar: ((NetEaseTrack) -> Unit)? = null,
) {
    var tab by remember(query) { mutableIntStateOf(0) } // 0 = 单曲, 1 = 歌单
    var playlists by remember(query) { mutableStateOf<List<NetEasePlaylist>>(emptyList()) }
    var loadingPlaylists by remember(query) { mutableStateOf(false) }
    var playlistsLoaded by remember(query) { mutableStateOf(false) }
    val isPhone = LocalIsPhone.current

    LaunchedEffect(query, tab) {
        if (tab == 1 && !playlistsLoaded) {
            loadingPlaylists = true
            try {
                playlists = runCatching { repository.searchPlaylists(query, limit = 30, offset = 0) }.getOrDefault(emptyList())
                playlistsLoaded = true
            } finally {
                loadingPlaylists = false
            }
        }
    }

    val tabSwitcherRow: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NetEaseQuickPill(
                icon = Icons.Rounded.MusicNote,
                label = "单曲",
                active = tab == 0,
                modifier = Modifier.weight(1f),
                onClick = { tab = 0 },
            )
            NetEaseQuickPill(
                icon = Icons.Rounded.LibraryMusic,
                label = "歌单",
                active = tab == 1,
                modifier = Modifier.weight(1f),
                onClick = { tab = 1 },
            )
        }
    }

    if (tab == 0) {
        NetEaseTrackListPage(
            title = "搜索 · $query",
            loader = { repository.searchTracks(query, limit = 50, offset = 0) },
            emptyMessage = "未找到匹配歌曲",
            repository = repository,
            downloadRepository = downloadRepository,
            lyricsRepository = lyricsRepository,
            activeNetEaseSongId = activeNetEaseSongId,
            onPlayTrack = onPlayTrack,
            onDownloadsChanged = onDownloadsChanged,
            onPlayNext = onPlayNext,
            loadMore = { offset -> repository.searchTracks(query, limit = 50, offset = offset) },
            onOpenSimilar = onOpenSimilar,
            headerExtra = tabSwitcherRow,
        )
    } else {
        WatchList(compact = !isPhone) { spec ->
            item { WatchPageHeader("搜索 · $query", SurfaceTransformation(spec)) }
            item { tabSwitcherRow() }
            if (loadingPlaylists && playlists.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }
                }
            } else if (playlists.isEmpty()) {
                item {
                    Text(
                        "未找到匹配歌单",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    )
                }
            } else {
                items(playlists, key = { it.id }) { pl ->
                    SurfaceButton(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp).transformedHeight(this, spec),
                        click = { onOpenPlaylist(pl) },
                        transformation = SurfaceTransformation(spec),
                    ) {
                        val cover = rememberNetEaseCover(pl.coverUrl)
                        NetEaseThumb(cover, pl.name, Modifier.size(40.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                            Text(
                                pl.name,
                                fontSize = 13.sp,
                                lineHeight = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "共 ${pl.trackCount} 首",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberNetEaseCover(url: String): Bitmap? {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val isPhone = LocalIsPhone.current
    val thumbUrl = remember(url, isPhone) {
        val targetParam = if (isPhone) "param=200y200" else "param=112y112"
        url.takeIf { it.isNotBlank() }?.replace("param=1000y1000", targetParam)
    }
    var bitmap by remember(thumbUrl) { mutableStateOf(ArtworkRepository.cached(null, thumbUrl)) }
    LaunchedEffect(thumbUrl) {
        if (thumbUrl != null && bitmap == null) {
            bitmap = ArtworkRepository.load(context, null, thumbUrl, highResCover = false)
        }
    }
    return bitmap
}

@Composable
private fun NetEaseThumb(bitmap: Bitmap?, title: String, modifier: Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            val thumbImage = remember(bitmap) { bitmap.asImageBitmap() }
            Image(
                bitmap = thumbImage,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
        } else {
            Icon(Icons.Rounded.MusicNote, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
