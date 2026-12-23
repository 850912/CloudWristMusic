package com.cloudwrist.music.ui

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material3.*
import androidx.wear.compose.material3.lazy.transformedHeight
import com.cloudwrist.music.bluetooth.*

@Composable
internal fun EarbudControllerPage() {
    val context = LocalContext.current
    val isPhone = LocalIsPhone.current
    val manager = remember(context) { EarbudControllerManager(context) }
    val uiState by manager.state.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        manager.refreshPairedDevices(autoConnect = true)
    }

    LaunchedEffect(manager) {
        manager.refreshPairedDevices(autoConnect = true)
    }

    DisposableEffect(manager) {
        onDispose { manager.release() }
    }

    val requestBtPermissions: () -> Unit = {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            arrayOf(Manifest.permission.BLUETOOTH, Manifest.permission.BLUETOOTH_ADMIN)
        }
        permissionLauncher.launch(perms)
    }

    WatchList(compact = !isPhone) { spec ->
        item { WatchPageHeader("耳机控制器", SurfaceTransformation(spec)) }

        // Status banner
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val activeDev = uiState.pairedDevices.firstOrNull { it.address == uiState.selectedAddress }
                Text(
                    activeDev?.name ?: "未选择蓝牙耳机",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    uiState.activeBrand.label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    uiState.statusText,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }

        // Permission prompt if missing
        if (!uiState.hasConnectPermission) {
            item {
                MenuRow(
                    icon = Icons.Rounded.Bluetooth,
                    title = "授予蓝牙权限",
                    subtitle = "识别已连接耳机并启用原生降噪与电量控制",
                    click = requestBtPermissions,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }

        // Live Battery Dashboard
        val bat = uiState.battery
        if (bat.left != null || bat.right != null || bat.caseLevel != null || bat.single != null) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (bat.left != null || bat.right != null) {
                        BatteryPill(
                            label = "左耳",
                            percent = bat.left,
                            charging = bat.leftCharging,
                            inEar = bat.leftInEar,
                            modifier = Modifier.weight(1f),
                        )
                        BatteryPill(
                            label = "右耳",
                            percent = bat.right,
                            charging = bat.rightCharging,
                            inEar = bat.rightInEar,
                            modifier = Modifier.weight(1f),
                        )
                        if (bat.caseLevel != null) {
                            BatteryPill(
                                label = "充电盒",
                                percent = bat.caseLevel,
                                charging = bat.caseCharging,
                                inEar = null,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else if (bat.single != null) {
                        BatteryPill(
                            label = "耳机电量",
                            percent = bat.single,
                            charging = bat.leftCharging,
                            inEar = null,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // ANC / Noise Control (All 9 supported ANC brand families)
        if (uiState.activeBrand.supportsAnc) {
            item {
                Text(
                    if (uiState.protocolConnected) "降噪与环境声控制（通道已就绪）" else "降噪与环境声控制（点击自动握手）",
                    fontSize = 11.sp,
                    color = if (uiState.protocolConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                )
            }
            item {
                val modes = if (uiState.activeBrand.supportsAdaptive) {
                    listOf(EarbudAncMode.ANC, EarbudAncMode.AMBIENT, EarbudAncMode.ADAPTIVE, EarbudAncMode.OFF)
                } else {
                    listOf(EarbudAncMode.ANC, EarbudAncMode.AMBIENT, EarbudAncMode.OFF)
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    modes.forEach { mode ->
                        val selected = uiState.ancMode == mode
                        Box(
                            Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(19.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainer,
                                )
                                .clickable { manager.setAncMode(mode) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                mode.label,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // Brand-specific controls: Sony Ambient Level (0..20) & Voice Focus
        if (uiState.activeBrand == EarbudBrand.SONY_MDR) {
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("环境声等级", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Medium)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable { manager.setSonyAmbient(uiState.sonyAmbientLevel - 2, uiState.sonyVoiceFocus) },
                            contentAlignment = Alignment.Center,
                        ) { Text("-", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White) }
                        Text("${uiState.sonyAmbientLevel}/20", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable { manager.setSonyAmbient(uiState.sonyAmbientLevel + 2, uiState.sonyVoiceFocus) },
                            contentAlignment = Alignment.Center,
                        ) { Text("+", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White) }
                    }
                }
            }
            item {
                ToggleRow(
                    title = "专注语音（人声聚焦）",
                    subtitle = "环境声模式下放大周围人声",
                    checked = uiState.sonyVoiceFocus,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    click = { manager.setSonyAmbient(uiState.sonyAmbientLevel, !uiState.sonyVoiceFocus) },
                )
            }
        }

        // Brand-specific controls: Samsung Native EQ + Hardware Find My Earbuds
        if (uiState.activeBrand == EarbudBrand.SAMSUNG_BUDS) {
            item {
                Text(
                    "三星耳机硬件均衡器",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    SamsungEqPreset.entries.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            row.forEach { eq ->
                                val active = uiState.samsungEq == eq
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(17.dp))
                                        .background(
                                            if (active) MaterialTheme.colorScheme.primaryContainer
                                            else MaterialTheme.colorScheme.surfaceContainer,
                                        )
                                        .clickable { manager.setSamsungEq(eq) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        eq.label,
                                        fontSize = 11.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                ToggleRow(
                    title = "三星原生固件查找响铃",
                    subtitle = "支持 Buds2/3/4 佩戴中响铃 · ${uiState.samsungFamily.label}",
                    checked = uiState.samsungHardwareRing,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    click = { manager.toggleSamsungHardwareRing() },
                )
            }
            if (uiState.samsungFamily == SamsungModelFamily.BUDS3_SERIES ||
                uiState.samsungFamily == SamsungModelFamily.BUDS4_SERIES
            ) {
                item {
                    ToggleRow(
                        title = "360 空间音频与头部追踪",
                        subtitle = if (uiState.samsungFirmware.isNotBlank()) "固件 ${uiState.samsungFirmware}" else "沉浸环绕声场",
                        checked = uiState.samsungSpatialAudio,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        click = { manager.setSamsungSpatialAudio(!uiState.samsungSpatialAudio) },
                    )
                }
                item {
                    ToggleRow(
                        title = "自适应音量调节",
                        subtitle = "根据周围环境噪音自动调整音量",
                        checked = uiState.samsungAdaptiveVolume,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        click = { manager.setSamsungAdaptiveVolume(!uiState.samsungAdaptiveVolume) },
                    )
                }
                item {
                    ToggleRow(
                        title = "警笛 / 紧急声响检测",
                        subtitle = "识别警笛自动切换环境声",
                        checked = uiState.samsungSirenDetect,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        click = { manager.setSamsungSirenDetect(!uiState.samsungSirenDetect) },
                    )
                }
                item {
                    ToggleRow(
                        title = "摘下耳机自动暂停",
                        subtitle = "入耳佩戴状态联动控制",
                        checked = uiState.samsungWearPause,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        click = { manager.setSamsungWearPause(!uiState.samsungWearPause) },
                    )
                }
            }
        }

        // Brand-specific controls: Huawei FreeBuds Wear Detection Auto-Pause
        if (uiState.activeBrand == EarbudBrand.HUAWEI_FREEBUDS) {
            item {
                ToggleRow(
                    title = "摘下耳机自动暂停",
                    subtitle = "华为 FreeBuds 佩戴检测开关",
                    checked = uiState.huaweiAutoPause == true,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    click = { manager.setHuaweiAutoPause(uiState.huaweiAutoPause != true) },
                )
            }
        }

        // Brand-specific controls: Low-Latency Game Mode (OPPO / OnePlus / realme / Nothing / CMF)
        if (uiState.activeBrand.supportsGameMode) {
            item {
                ToggleRow(
                    title = "游戏低延迟模式",
                    subtitle = "${uiState.activeBrand.label} 原生低延迟开关",
                    checked = uiState.gameModeEnabled,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    click = { manager.setGameMode(!uiState.gameModeEnabled) },
                )
            }
        }

        // Smart automation: App-level in-ear wear auto-pause/resume + low-battery vibration alert
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ToggleRow(
                    title = "本机摘下自动暂停 / 戴回续播",
                    subtitle = "App 内实时监听入耳状态，手表独立听歌亦生效",
                    checked = uiState.appAutoWearPause,
                    modifier = Modifier.transformedHeight(this@item, spec),
                    transformation = SurfaceTransformation(spec),
                    click = { manager.setAppAutoWearPause(!uiState.appAutoWearPause) },
                )
                ToggleRow(
                    title = "耳机低电量 (≤15%) 震动提醒",
                    subtitle = "单耳或整机电量过低时震动并弹窗提醒",
                    checked = uiState.lowBatteryAlert,
                    modifier = Modifier.transformedHeight(this@item, spec),
                    transformation = SurfaceTransformation(spec),
                    click = { manager.setLowBatteryAlert(!uiState.lowBatteryAlert) },
                )
            }
        }

        // Universal Stereo Acoustic Find My Earbuds (ALL brands!)
        item {
            Text(
                "通用声波查找耳机（全品牌支持）",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
            )
        }
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                FinderChannel.entries.forEach { ch ->
                    val ringing = uiState.acousticFinderChannel == ch
                    Box(
                        Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                if (ringing) MaterialTheme.colorScheme.errorContainer
                                else MaterialTheme.colorScheme.surfaceContainer,
                            )
                            .clickable { manager.toggleAcousticFinder(ch) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (ringing) "停止${ch.label}" else "${ch.label}响铃",
                            fontSize = 11.sp,
                            fontWeight = if (ringing) FontWeight.Bold else FontWeight.Medium,
                            color = if (ringing) MaterialTheme.colorScheme.onErrorContainer else Color.White,
                        )
                    }
                }
            }
        }

        // Refresh / Reconnect action + Show All Bonded Devices toggle
        if (uiState.hasConnectPermission) {
            item {
                MenuRow(
                    icon = Icons.Rounded.Refresh,
                    title = if (uiState.connecting) "正在握手连接…" else "刷新并重新握手",
                    subtitle = "重新检测已连接蓝牙耳机并同步状态",
                    click = { manager.refreshPairedDevices(autoConnect = true) },
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
            item {
                ToggleRow(
                    title = "显示全部已配对蓝牙设备",
                    subtitle = "若未识别到你的耳机可开启此项",
                    checked = uiState.showAllBonded,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    click = { manager.toggleShowAllBonded() },
                )
            }
        }

        // Paired Bluetooth Headsets
        if (uiState.pairedDevices.isNotEmpty()) {
            item {
                Text(
                    "已配对蓝牙耳机",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                )
            }
            items(uiState.pairedDevices, key = { "bt_${it.address}" }) { dev ->
                val selected = dev.address == uiState.selectedAddress
                val sub = buildString {
                    append(if (dev.connected) "已连接" else "未连接")
                    append(" · ")
                    append(dev.detectedBrand.label)
                    dev.systemBattery?.let { append(" · $it%") }
                }
                MenuRow(
                    icon = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.Headphones,
                    title = dev.name,
                    subtitle = sub,
                    click = { manager.selectDevice(dev.address) },
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }

        // Manual Protocol Override (in case user renamed their earbuds)
        item {
            Text(
                "手动指定协议驱动（改名耳机适用）",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
            )
        }
        items(EarbudBrand.entries, key = { "brand_${it.name}" }) { brand ->
            val selected = brand == uiState.activeBrand
            MenuRow(
                icon = if (selected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.Tune,
                title = brand.label,
                subtitle = brand.subtitle,
                click = { manager.overrideBrand(brand) },
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }

        // Compact protocol log
        if (uiState.recentLogs.isNotEmpty()) {
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.7f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text("协议日志", fontSize = 10.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(3.dp))
                    uiState.recentLogs.forEach { log ->
                        Text(log, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryPill(
    label: String,
    percent: Int?,
    charging: Boolean,
    inEar: Boolean?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(
            if (percent != null) "$percent%${if (charging) " ⚡" else ""}" else "--",
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = when {
                percent == null -> Color.White.copy(alpha = 0.5f)
                percent <= 20 -> MaterialTheme.colorScheme.error
                else -> Color.White
            },
        )
        if (inEar != null) {
            Text(
                if (inEar) "佩戴中" else "未佩戴",
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
