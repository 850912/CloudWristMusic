package com.cloudwrist.music.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.material3.*
import androidx.wear.compose.material3.lazy.transformedHeight
import com.cloudwrist.music.data.AppDataBackupManager
import com.cloudwrist.music.data.DeviceSyncScheduler
import com.cloudwrist.music.data.ListeningStatsRepository
import com.cloudwrist.music.data.ListeningStatsSync
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextPaint
import android.widget.Toast
import java.util.Calendar
import com.cloudwrist.music.data.ZodiacYearTheme
import com.cloudwrist.music.data.FestivalThemeSpec
import com.cloudwrist.music.data.FestivalThemeManager
import com.cloudwrist.music.data.FestivalPosterEngine
import com.cloudwrist.music.data.DeveloperModePrefs
import com.cloudwrist.music.data.ListeningStatsSummary
import com.cloudwrist.music.data.Song
import com.cloudwrist.music.data.UnifiedFavoritesRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ListeningStatsPage(
    repository: ListeningStatsRepository,
    favoritesRepository: UnifiedFavoritesRepository? = null,
    localSongs: List<Song> = emptyList(),
) {
    val isPhone = LocalIsPhone.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val summary by repository.summary.collectAsStateWithLifecycle()
    val syncState by DeviceSyncScheduler.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        repository.reload()
        DeviceSyncScheduler.refreshConnectivity()
        DeviceSyncScheduler.ensureHostRunning()
    }
    DisposableEffect(Unit) {
        DeviceSyncScheduler.requestWifiForSyncSession()
        onDispose { DeviceSyncScheduler.releaseWifiForSyncSession() }
    }

    var peerIp by rememberSaveable { mutableStateOf(syncState.savedPeerIp) }
    var localStatus by remember { mutableStateOf<String?>(null) }
    var snapshots by remember { mutableStateOf(AppDataBackupManager.listLocalSnapshots(context)) }
    var exportingCard by remember { mutableStateOf(false) }
    var showWatchTransferPicker by remember { mutableStateOf(false) }
    var selectedTransferIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var transferringSongs by remember { mutableStateOf(false) }
    var transferProgressText by remember { mutableStateOf<String?>(null) }

    // Safe SAF export/import launchers for Phone (Wear OS uses built-in local snapshots — no file picker needed!)
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null && favoritesRepository != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val json = AppDataBackupManager.exportBackupJson(context, repository, favoritesRepository)
                        context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                        true
                    }.getOrDefault(false)
                }
                localStatus = if (ok) "已导出完整备份 JSON 文件" else "导出失败，请重试"
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null && favoritesRepository != null) {
            scope.launch {
                val (_, msg) = withContext(Dispatchers.IO) {
                    val raw = runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    }.getOrNull().orEmpty()
                    if (raw.isBlank()) false to "无法读取所选文件"
                    else AppDataBackupManager.importBackupJson(context, raw, repository, favoritesRepository)
                }
                localStatus = msg
            }
        }
    }

    fun triggerManualSync() {
        if (syncState.syncing) return
        localStatus = null
        DeviceSyncScheduler.manualSync(peerIp.takeIf { it.isNotBlank() })
    }

    WatchList(compact = !isPhone) { spec ->
        item { WatchPageHeader("听歌统计与同步", SurfaceTransformation(spec), action = { repository.reload() }) }

        // Hero summary card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
                    .padding(horizontal = if (isPhone) 18.dp else 12.dp, vertical = if (isPhone) 16.dp else 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "累计听歌时长",
                    fontSize = if (isPhone) 12.sp else 10.sp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    formatDurationZh(summary.totalSeconds),
                    fontSize = if (isPhone) 26.sp else 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    StatMetricCell("${summary.totalPlays}", "播放次数", isPhone)
                    StatMetricCell("${summary.uniqueSongs}", "听过曲目", isPhone)
                    StatMetricCell("${summary.uniqueArtists}", "听过歌手", isPhone)
                }
            }
        }

        // One-tap 2K Listening Report Share Card
        item {
            val festCatalog by FestivalThemeManager.state.collectAsState()
            val todayCal = remember { Calendar.getInstance() }
            val activeFest = remember(festCatalog.themes) {
                FestivalPosterEngine.resolveActiveFestival(
                    festCatalog.themes,
                    todayCal.get(Calendar.YEAR),
                    todayCal.get(Calendar.MONTH) + 1,
                    todayCal.get(Calendar.DAY_OF_MONTH),
                )
            }
            val devMode = remember(context) { DeveloperModePrefs.isDeveloperMode(context) }
            val reportFestival = activeFest ?: if (devMode) festCatalog.themes.firstOrNull { it.id == "spring_festival" } ?: festCatalog.themes.firstOrNull() else null
            val reportZodiac = remember(reportFestival, festCatalog.yearlyOverrides) {
                reportFestival?.let {
                    FestivalPosterEngine.resolveDisplayZodiac(
                        it,
                        todayCal.get(Calendar.YEAR),
                        todayCal.get(Calendar.MONTH) + 1,
                        todayCal.get(Calendar.DAY_OF_MONTH),
                        festCatalog.yearlyOverrides,
                    )
                }
            }
            var useFestivalSkin by remember(reportFestival?.id) { mutableStateOf(activeFest != null) }
            if (reportFestival != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (useFestivalSkin) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f)
                            else Color.White.copy(alpha = 0.06f),
                        )
                        .clickable { useFestivalSkin = !useFestivalSkin }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "战报节日限定皮肤 · ${reportFestival.shortLabel}",
                        fontSize = if (isPhone) 12.sp else 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (useFestivalSkin) MaterialTheme.colorScheme.tertiary else Color.White.copy(alpha = 0.85f),
                    )
                    Text(
                        if (useFestivalSkin) "已开启" else "点击开启",
                        fontSize = if (isPhone) 11.sp else 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (useFestivalSkin) MaterialTheme.colorScheme.tertiary else Color.White.copy(alpha = 0.55f),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = {
                        if (exportingCard) return@FilledTonalButton
                        exportingCard = true
                        scope.launch {
                            val ok = withContext(Dispatchers.Default) {
                                val bmp = renderListeningReportCard(context, summary, festivalTheme = if (useFestivalSkin) reportFestival else null, zodiacYear = if (useFestivalSkin) reportZodiac else null)
                                try {
                                    LyricSharePosterRenderer.saveToGallery(context, bmp, "CloudWrist_Report")
                                } finally {
                                    bmp.recycle()
                                }
                            }
                            exportingCard = false
                            localStatus = if (ok) "已保存 2K 听歌报告图到相册" else "保存战报图失败"
                            Toast.makeText(context, localStatus, Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = !exportingCard,
                    modifier = Modifier.weight(1f).height(if (isPhone) 42.dp else 36.dp),
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Icon(Icons.Rounded.Image, null, Modifier.size(if (isPhone) 16.dp else 14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (exportingCard) "生成中…" else "保存战报图",
                        fontSize = if (isPhone) 12.sp else 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
                if (isPhone) {
                    FilledTonalButton(
                        onClick = {
                            if (exportingCard) return@FilledTonalButton
                            exportingCard = true
                            scope.launch {
                                val ok = withContext(Dispatchers.Default) {
                                    val bmp = renderListeningReportCard(context, summary, festivalTheme = if (useFestivalSkin) reportFestival else null, zodiacYear = if (useFestivalSkin) reportZodiac else null)
                                    try {
                                        LyricSharePosterRenderer.sharePoster(context, bmp, "云腕音乐听歌报告")
                                    } finally {
                                        bmp.recycle()
                                    }
                                }
                                exportingCard = false
                                if (!ok) localStatus = "拉起分享失败"
                            }
                        },
                        enabled = !exportingCard,
                        modifier = Modifier.weight(1f).height(42.dp),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Icon(Icons.Rounded.Share, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("分享战报图", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        }

        // Source breakdown
        if (summary.sourceSeconds.isNotEmpty()) {
            item {
                Text(
                    "音源时长分布",
                    fontSize = if (isPhone) 13.sp else 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 8.dp, bottom = 2.dp),
                )
            }
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((src, sec) in summary.sourceSeconds.entries.sortedByDescending { it.value }) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(src, fontSize = if (isPhone) 14.sp else 11.sp, color = Color.White)
                            Text(formatDurationZh(sec), fontSize = if (isPhone) 13.sp else 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Top Songs
        item {
            Text(
                "听得最多的歌曲",
                fontSize = if (isPhone) 13.sp else 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 8.dp, bottom = 2.dp),
            )
        }
        if (summary.topSongs.isEmpty()) {
            item {
                Text(
                    "暂无播放记录，播放满 15 秒的歌曲会自动计入统计",
                    fontSize = if (isPhone) 13.sp else 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                )
            }
        } else {
            itemsIndexed(summary.topSongs, key = { _, item -> "song:${item.trackKey}" }) { idx, track ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.86f))
                        .padding(horizontal = if (isPhone) 14.dp else 10.dp, vertical = if (isPhone) 10.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${idx + 1}",
                        fontSize = if (isPhone) 15.sp else 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (idx < 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(if (isPhone) 24.dp else 20.dp),
                    )
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            track.title,
                            fontSize = if (isPhone) 14.sp else 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            track.artist,
                            fontSize = if (isPhone) 12.sp else 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${track.playCount} 次", fontSize = if (isPhone) 13.sp else 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text(formatDurationZh(track.totalSeconds), fontSize = if (isPhone) 11.sp else 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Favorite Artists
        if (summary.topArtists.isNotEmpty()) {
            item {
                Text(
                    "最喜欢的歌手",
                    fontSize = if (isPhone) 13.sp else 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 8.dp, bottom = 2.dp),
                )
            }
            itemsIndexed(summary.topArtists, key = { _, item -> "artist:${item.artist}" }) { idx, art ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.86f))
                        .padding(horizontal = if (isPhone) 14.dp else 10.dp, vertical = if (isPhone) 10.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${idx + 1}",
                        fontSize = if (isPhone) 14.sp else 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (idx < 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(if (isPhone) 24.dp else 20.dp),
                    )
                    Text(
                        art.artist,
                        fontSize = if (isPhone) 14.sp else 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${art.playCount} 次 · ${formatDurationZh(art.totalSeconds)}",
                        fontSize = if (isPhone) 12.sp else 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Phone <-> Watch Unified Sync Section (single shared port 18923, zero BindException)
        item {
            Text(
                "手机 ↔ 手表局域网同步",
                fontSize = if (isPhone) 13.sp else 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 10.dp, bottom = 2.dp),
            )
        }
        item {
            val peerLabel = syncState.discoveredPeerName?.let { "已发现：$it" }
                ?: syncState.savedPeerIp.takeIf { it.isNotBlank() }?.let { "记忆 IP：$it" }
                ?: "点击自动发现同 Wi-Fi 对端"
            MenuRow(
                icon = Icons.Rounded.Sync,
                title = if (syncState.syncing) "正在双向同步…" else "一键手动同步",
                subtitle = "$peerLabel · 上次 ${syncState.formattedLastSync()}",
                click = ::triggerManualSync,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        item {
            ToggleRow(
                title = if (syncState.hostRunning) "局域网接收主机已开启" else "开启局域网接收主机",
                subtitle = if (syncState.hostRunning && syncState.localIp != null) {
                    "本机地址：${syncState.localIp}:${ListeningStatsSync.DEFAULT_PORT}（支持同步与传歌）"
                } else {
                    "同 Wi-Fi 下另一台设备可自动发现或输入本机 IP"
                },
                checked = syncState.hostRunning,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
                click = { DeviceSyncScheduler.toggleHost() },
            )
        }
        item {
            ToggleRow(
                title = "自动同步（每小时 · Wi-Fi + 蓝牙）",
                subtitle = "失败每10分钟重试(最多3次)；打开手机端自动同步",
                checked = syncState.autoSyncEnabled,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
                click = { DeviceSyncScheduler.setAutoSyncEnabled(!syncState.autoSyncEnabled) },
            )
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.90f))
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp, vertical = if (isPhone) 10.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (peerIp.isEmpty()) {
                        Text(
                            "对方 IP（选填，如 192.168.1.8）",
                            fontSize = if (isPhone) 13.sp else 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            maxLines = 1,
                        )
                    }
                    BasicTextField(
                        value = peerIp,
                        onValueChange = { peerIp = it.take(32) },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = if (isPhone) 14.sp else 12.sp),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { triggerManualSync() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable(enabled = !syncState.syncing, role = Role.Button) { triggerManualSync() }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        if (syncState.syncing) "同步中…" else "同步",
                        fontSize = if (isPhone) 12.sp else 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
        if (isPhone && localSongs.isNotEmpty()) {
            item {
                MenuRow(
                    icon = Icons.Rounded.Watch,
                    title = if (showWatchTransferPicker) "收起局域网传歌列表" else "局域网传歌到手表（离线歌单）",
                    subtitle = transferProgressText ?: "从手机本地曲库多选音频，经 Wi-Fi 直传手表（共 ${localSongs.size} 首）",
                    click = { showWatchTransferPicker = !showWatchTransferPicker },
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
            if (showWatchTransferPicker) {
                item {
                    val previewSongs = remember(localSongs) { localSongs.take(40) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.90f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    selectedTransferIds = if (selectedTransferIds.size >= previewSongs.take(10).size) {
                                        emptySet()
                                    } else {
                                        previewSongs.take(10).mapTo(HashSet()) { it.id }
                                    }
                                },
                                enabled = !transferringSongs,
                                modifier = Modifier.weight(1f).height(36.dp),
                                shape = RoundedCornerShape(999.dp),
                            ) {
                                Text(
                                    if (selectedTransferIds.isEmpty()) "快选前10首" else "清空选择",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    val targetHost = peerIp.trim().ifBlank { syncState.savedPeerIp.trim() }
                                    val targets = localSongs.filter { it.id in selectedTransferIds }
                                    if (targetHost.isBlank()) {
                                        localStatus = "请先在上方输入手表 IP 或点击一次手动同步以发现手表"
                                        return@FilledTonalButton
                                    }
                                    if (targets.isEmpty() || transferringSongs) return@FilledTonalButton
                                    transferringSongs = true
                                    scope.launch {
                                        var okCount = 0
                                        var lastErr = ""
                                        targets.forEachIndexed { i, song ->
                                            transferProgressText = "正在传输 ${i + 1}/${targets.size}：${song.title}"
                                            val (ok, msg) = ListeningStatsSync.sendLocalSongToHost(context, targetHost, song, socketFactory = DeviceSyncScheduler.activeWifiSocketFactory())
                                            if (ok) okCount++ else lastErr = msg
                                        }
                                        transferringSongs = false
                                        transferProgressText = null
                                        selectedTransferIds = emptySet()
                                        localStatus = if (okCount == targets.size) {
                                            "已完成传歌：成功发送 $okCount 首到手表"
                                        } else {
                                            "传歌完成：成功 $okCount/${targets.size} 首${if (lastErr.isNotBlank()) "（$lastErr）" else ""}"
                                        }
                                    }
                                },
                                enabled = !transferringSongs && selectedTransferIds.isNotEmpty(),
                                modifier = Modifier.weight(1.3f).height(36.dp),
                                shape = RoundedCornerShape(999.dp),
                            ) {
                                Text(
                                    if (transferringSongs) "传输中…" else "传到手表 (${selectedTransferIds.size})",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        previewSongs.forEach { song ->
                            val picked = song.id in selectedTransferIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (picked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                        else Color.White.copy(alpha = 0.04f),
                                    )
                                    .clickable(enabled = !transferringSongs) {
                                        selectedTransferIds = if (picked) selectedTransferIds - song.id else selectedTransferIds + song.id
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    if (picked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    null,
                                    Modifier.size(18.dp),
                                    tint = if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        song.title,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        song.artist,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Text(
                transferProgressText ?: localStatus ?: syncState.statusText,
                fontSize = if (isPhone) 12.sp else 10.sp,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }

        // Built-in Backup & Restore (zero dependency on Wear OS system file manager!)
        if (favoritesRepository != null) {
            item {
                Text(
                    "数据备份与恢复",
                    fontSize = if (isPhone) 13.sp else 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 8.dp, bottom = 2.dp),
                )
            }
            item {
                MenuRow(
                    icon = Icons.Rounded.Save,
                    title = "一键创建备份快照",
                    subtitle = "写入公共目录 Documents/CloudWristMusic（卸载不丢失），无需文件管理器",
                    click = {
                        scope.launch {
                            val snap = withContext(Dispatchers.IO) {
                                AppDataBackupManager.saveLocalSnapshot(context, repository, favoritesRepository)
                            }
                            snapshots = AppDataBackupManager.listLocalSnapshots(context)
                            localStatus = if (snap != null) {
                                if (snap.isPublicStorage) "已保存到公共目录 Documents/CloudWristMusic（卸载保留）"
                                else "已保存备份快照（${snap.formattedTime()}）"
                            } else "保存快照失败"
                        }
                    },
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
            val latestSnap = snapshots.firstOrNull()
            if (latestSnap != null) {
                item {
                    MenuRow(
                        icon = Icons.Rounded.Restore,
                        title = "恢复最近备份快照",
                        subtitle = "${latestSnap.locationBadge()} · ${latestSnap.formattedTime()} · ${(latestSnap.sizeBytes / 1024L).coerceAtLeast(1L)} KB（共 ${snapshots.size} 份）",
                        click = {
                            scope.launch {
                                val (_, msg) = withContext(Dispatchers.IO) {
                                    AppDataBackupManager.restoreLocalSnapshot(context, latestSnap, repository, favoritesRepository)
                                }
                                localStatus = msg
                            }
                        },
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            }
            if (isPhone) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val probe = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                    addCategory(Intent.CATEGORY_OPENABLE)
                                    type = "application/json"
                                }
                                if (probe.resolveActivity(context.packageManager) != null) {
                                    exportLauncher.launch("CloudWristMusic_Backup.json")
                                } else {
                                    val snap = AppDataBackupManager.saveLocalSnapshot(context, repository, favoritesRepository)
                                    snapshots = AppDataBackupManager.listLocalSnapshots(context)
                                    localStatus = if (snap != null) "系统无文件管理器，已改为保存内置快照" else "保存失败"
                                }
                            },
                            modifier = Modifier.weight(1f).height(42.dp),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text("导出 JSON", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        FilledTonalButton(
                            onClick = {
                                val probe = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                                    addCategory(Intent.CATEGORY_OPENABLE)
                                    type = "application/json"
                                }
                                if (probe.resolveActivity(context.packageManager) != null) {
                                    importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                } else {
                                    localStatus = "当前系统无文件管理器，请使用上方「恢复最近本地快照」或「粘贴合并」"
                                }
                            },
                            modifier = Modifier.weight(1f).height(42.dp),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text("导入 JSON", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("CloudWristMusicStats", repository.exportJson()))
                        localStatus = "已复制统计数据到剪贴板"
                    },
                    modifier = Modifier.weight(1f).height(if (isPhone) 42.dp else 36.dp),
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Text("复制数据", fontSize = if (isPhone) 12.sp else 10.sp, fontWeight = FontWeight.SemiBold)
                }
                FilledTonalButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        val added = repository.mergeFromJson(clip)
                        localStatus = if (added > 0) "已从剪贴板合并 $added 条记录" else "剪贴板无新增有效统计记录"
                    },
                    modifier = Modifier.weight(1f).height(if (isPhone) 42.dp else 36.dp),
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Text("粘贴合并", fontSize = if (isPhone) 12.sp else 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun StatMetricCell(value: String, label: String, isPhone: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            fontSize = if (isPhone) 18.sp else 14.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(
            label,
            fontSize = if (isPhone) 11.sp else 9.sp,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.74f),
        )
    }
}

/**
 * Renders an Apple Music Replay-inspired 2K (2160x2880) listening stats report card.
 */
internal fun renderListeningReportCard(
    context: Context,
    summary: ListeningStatsSummary,
    width: Int = 2160,
    festivalTheme: FestivalThemeSpec? = null,
    zodiacYear: ZodiacYearTheme? = null,
): Bitmap {
    val w = width.coerceIn(1080, 2160)
    val h = (w * 4) / 3
    val scale = w.toFloat() / 1080f
    val padH = 84f * scale
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)

    if (festivalTheme != null) {
        FestivalPosterRenderer.drawFestivalBackground(
            canvas = canvas,
            width = w,
            height = h,
            scale = scale,
            theme = festivalTheme,
            lyricsTopY = h * 0.18f,
            lyricsBottomY = h * 0.78f,
            footerTopY = h - 140f * scale,
            zodiac = zodiacYear,
        )
        // Ensure dark legibility veil when festival theme is light-paper so white report text pops cleanly
        if (festivalTheme.isLight) {
            canvas.drawColor(AndroidColor.argb(158, 18, 16, 22))
        }
        FestivalPosterRenderer.drawFestivalFrame(
            canvas = canvas,
            width = w,
            height = h,
            scale = scale,
            theme = festivalTheme,
            hasCardFrame = false,
        )
        if (zodiacYear != null) {
            FestivalPosterRenderer.drawFestivalAndZodiacEmblem(
                canvas = canvas,
                width = w,
                scale = scale,
                theme = festivalTheme,
                zodiac = zodiacYear,
                harmonyBold = LyricSharePosterRenderer.harmonyBoldTypeface(context),
                harmonyBase = LyricSharePosterRenderer.harmonyTypeface(context),
            )
        }
    } else {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(
                    AndroidColor.rgb(16, 18, 30),
                    AndroidColor.rgb(26, 20, 44),
                    AndroidColor.rgb(12, 14, 22),
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.82f, h * 0.16f, w * 0.65f,
                intArrayOf(AndroidColor.argb(95, 250, 74, 110), AndroidColor.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), glowPaint)

        val glow2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.18f, h * 0.82f, w * 0.60f,
                intArrayOf(AndroidColor.argb(80, 92, 128, 255), AndroidColor.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), glow2)
    }

    val boldTf = LyricSharePosterRenderer.harmonyBoldTypeface(context)
    val regTf = LyricSharePosterRenderer.harmonyTypeface(context)
    val crisp = Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG

    val tagPaint = TextPaint(crisp).apply {
        color = AndroidColor.rgb(255, 116, 144)
        textSize = 28f * scale
        typeface = boldTf
    }
    val datePaint = TextPaint(crisp).apply {
        color = AndroidColor.argb(175, 255, 255, 255)
        textSize = 24f * scale
        typeface = regTf
        textAlign = Paint.Align.RIGHT
    }
    val heroPaint = TextPaint(crisp).apply {
        color = AndroidColor.WHITE
        textSize = 78f * scale
        typeface = boldTf
    }
    val subPaint = TextPaint(crisp).apply {
        color = AndroidColor.argb(190, 255, 255, 255)
        textSize = 28f * scale
        typeface = regTf
    }
    val sectionPaint = TextPaint(crisp).apply {
        color = AndroidColor.rgb(255, 134, 158)
        textSize = 30f * scale
        typeface = boldTf
    }
    val rowTitlePaint = TextPaint(crisp).apply {
        color = AndroidColor.WHITE
        textSize = 34f * scale
        typeface = boldTf
    }
    val rowMetaPaint = TextPaint(crisp).apply {
        color = AndroidColor.argb(180, 255, 255, 255)
        textSize = 24f * scale
        typeface = regTf
    }
    val rowRightPaint = TextPaint(crisp).apply {
        color = AndroidColor.rgb(255, 148, 170)
        textSize = 28f * scale
        typeface = boldTf
        textAlign = Paint.Align.RIGHT
    }

    val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(28, 255, 255, 255)
    }
    val cardBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(38, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 2f * scale
    }

    var y = 112f * scale
    canvas.drawText("CLOUDWRIST MUSIC · 听歌战报", padH, y, tagPaint)
    val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.CHINA).format(Date())
    canvas.drawText(dateStr, w - padH, y, datePaint)

    y += 58f * scale
    canvas.drawText("累计沉浸聆听", padH, y, subPaint)
    y += 96f * scale
    canvas.drawText(formatDurationZh(summary.totalSeconds), padH, y, heroPaint)

    y += 56f * scale
    val metricGap = 22f * scale
    val metricW = (w - padH * 2f - metricGap * 2f) / 3f
    val metricH = 144f * scale
    val metrics = listOf(
        "${summary.totalPlays}" to "播放次数",
        "${summary.uniqueSongs}" to "听过曲目",
        "${summary.uniqueArtists}" to "听过歌手",
    )
    val numPaint = TextPaint(crisp).apply {
        color = AndroidColor.WHITE
        textSize = 46f * scale
        typeface = boldTf
        textAlign = Paint.Align.CENTER
    }
    val lblPaint = TextPaint(crisp).apply {
        color = AndroidColor.argb(175, 255, 255, 255)
        textSize = 24f * scale
        typeface = regTf
        textAlign = Paint.Align.CENTER
    }
    metrics.forEachIndexed { idx, (v, l) ->
        val left = padH + idx * (metricW + metricGap)
        val rect = RectF(left, y, left + metricW, y + metricH)
        canvas.drawRoundRect(rect, 26f * scale, 26f * scale, cardBg)
        canvas.drawRoundRect(rect, 26f * scale, 26f * scale, cardBorder)
        canvas.drawText(v, rect.centerX(), y + 68f * scale, numPaint)
        canvas.drawText(l, rect.centerX(), y + 114f * scale, lblPaint)
    }

    y += metricH + 54f * scale
    canvas.drawText("最常循环的歌曲", padH, y, sectionPaint)
    y += 28f * scale

    val topSongs = summary.topSongs.take(5)
    val rowH = 104f * scale
    val listCardH = (if (topSongs.isEmpty()) 120f * scale else topSongs.size * rowH + 32f * scale)
    val listRect = RectF(padH, y, w - padH, y + listCardH)
    canvas.drawRoundRect(listRect, 28f * scale, 28f * scale, cardBg)
    canvas.drawRoundRect(listRect, 28f * scale, 28f * scale, cardBorder)

    if (topSongs.isEmpty()) {
        canvas.drawText("开始播放音乐后将自动生成专属榜单", padH + 32f * scale, y + 72f * scale, subPaint)
    } else {
        var ry = y + 20f * scale
        topSongs.forEachIndexed { idx, track ->
            val rankPaint = TextPaint(crisp).apply {
                color = if (idx < 3) AndroidColor.rgb(255, 128, 152) else AndroidColor.argb(160, 255, 255, 255)
                textSize = 36f * scale
                typeface = boldTf
            }
            canvas.drawText("${idx + 1}", padH + 28f * scale, ry + 56f * scale, rankPaint)
            val safeTitle = if (track.title.length > 18) track.title.take(17) + "…" else track.title
            val safeArtist = if (track.artist.length > 22) track.artist.take(21) + "…" else track.artist
            canvas.drawText(safeTitle, padH + 86f * scale, ry + 46f * scale, rowTitlePaint)
            canvas.drawText(safeArtist, padH + 86f * scale, ry + 82f * scale, rowMetaPaint)
            canvas.drawText("${track.playCount} 次", w - padH - 28f * scale, ry + 56f * scale, rowRightPaint)
            ry += rowH
        }
    }

    val footerY = h - 86f * scale
    val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(40, 255, 255, 255)
        strokeWidth = 2f * scale
    }
    canvas.drawLine(padH, footerY - 46f * scale, w - padH, footerY - 46f * scale, divPaint)
    canvas.drawText("云腕音乐 · CloudWrist Music", padH, footerY, rowTitlePaint)
    canvas.drawText("Listening Report", w - padH, footerY, datePaint)
    return out
}

internal fun formatDurationZh(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val hours = safe / 3600L
    val mins = (safe % 3600L) / 60L
    val secs = safe % 60L
    return when {
        hours > 0L -> "${hours} 小时 ${mins} 分钟"
        mins > 0L -> "${mins} 分钟 ${secs} 秒"
        else -> "${secs} 秒"
    }
}
