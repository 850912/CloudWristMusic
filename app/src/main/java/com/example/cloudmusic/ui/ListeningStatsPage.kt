package com.cloudwrist.music.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import com.cloudwrist.music.data.ListeningStatsRepository
import com.cloudwrist.music.data.DeviceSyncScheduler
import com.cloudwrist.music.data.ListeningStatsSync
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.net.ServerSocket

@Composable
internal fun ListeningStatsPage(
    repository: ListeningStatsRepository,
) {
    val isPhone = LocalIsPhone.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val summary by repository.summary.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { repository.reload() }

    var hostRunning by remember { mutableStateOf(false) }
    var hostSocket by remember { mutableStateOf<ServerSocket?>(null) }
    var hostJob by remember { mutableStateOf<Job?>(null) }
    var peerIp by rememberSaveable { mutableStateOf("") }
    var syncing by remember { mutableStateOf(false) }
    var syncStatus by remember { mutableStateOf<String?>(null) }
    val localIp = remember(hostRunning) { ListeningStatsSync.localLanIp() }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { hostSocket?.close() }
            hostJob?.cancel()
        }
    }

    fun toggleHost() {
        if (hostRunning) {
            runCatching { hostSocket?.close() }
            hostJob?.cancel()
            hostSocket = null
            hostJob = null
            hostRunning = false
            syncStatus = "已关闭局域网同步主机"
        } else {
            val (sock, job) = ListeningStatsSync.startHost(
                scope = scope,
                repository = repository,
                onSynced = { added ->
                    syncStatus = "收到对方设备同步，新增 $added 条记录"
                },
            )
            if (sock != null && job != null) {
                hostSocket = sock
                hostJob = job
                hostRunning = true
                val ipText = ListeningStatsSync.localLanIp()
                syncStatus = if (ipText != null) "主机已就绪：$ipText:${ListeningStatsSync.DEFAULT_PORT}" else "主机已开启，请连接 Wi-Fi"
            } else {
                syncStatus = "开启主机失败，请重试"
            }
        }
    }

    fun runPeerSync() {
        if (syncing) return
        scope.launch {
            syncing = true
            syncStatus = "正在与对方设备双向同步…"
            val res = ListeningStatsSync.syncWithHost(peerIp, repository)
            syncStatus = res.message
            syncing = false
        }
    }

    WatchList(compact = !isPhone) { spec ->
        item { WatchPageHeader("App 听歌统计", SurfaceTransformation(spec), action = { repository.reload() }) }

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

        // Phone <-> Watch Sync Section
        item {
            Text(
                "手机 ↔ 手表数据同步",
                fontSize = if (isPhone) 13.sp else 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 10.dp, bottom = 2.dp),
            )
        }
        item {
            val autoState by DeviceSyncScheduler.state.collectAsStateWithLifecycle()
            MenuRow(
                icon = Icons.Rounded.Sync,
                title = if (autoState.syncing) "正在双向同步…" else "立即手动同步",
                subtitle = "${autoState.statusText} · 上次 ${autoState.formattedLastSync()}",
                click = {
                    if (!autoState.syncing) DeviceSyncScheduler.manualSync(peerIp.takeIf { it.isNotBlank() })
                },
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        item {
            val autoState by DeviceSyncScheduler.state.collectAsStateWithLifecycle()
            ToggleRow(
                title = "自动同步（每小时 · Wi-Fi + 蓝牙）",
                subtitle = "失败每10分钟重试(最多3次)，打开手机端自动与手表同步一次",
                checked = autoState.autoSyncEnabled,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
                click = { DeviceSyncScheduler.setAutoSyncEnabled(!autoState.autoSyncEnabled) },
            )
        }
        item {
            ToggleRow(
                title = if (hostRunning) "同步主机已开启" else "开启局域网同步主机",
                subtitle = if (hostRunning && localIp != null) "本机地址：$localIp:${ListeningStatsSync.DEFAULT_PORT}" else "同 Wi-Fi 下另一台设备输入本机 IP 即可双向合并",
                checked = hostRunning,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
                click = ::toggleHost,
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
                            "输入对方 IP（如 192.168.1.8）",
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
                        keyboardActions = KeyboardActions(onDone = { runPeerSync() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable(enabled = !syncing, role = Role.Button) { runPeerSync() }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        if (syncing) "同步中…" else "同步",
                        fontSize = if (isPhone) 12.sp else 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
        if (!syncStatus.isNullOrBlank()) {
            item {
                Text(
                    syncStatus.orEmpty(),
                    fontSize = if (isPhone) 12.sp else 10.sp,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                )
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
                        syncStatus = "已复制统计数据到剪贴板"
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
                        syncStatus = if (added > 0) "已从剪贴板合并 $added 条记录" else "剪贴板无新增有效统计记录"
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
