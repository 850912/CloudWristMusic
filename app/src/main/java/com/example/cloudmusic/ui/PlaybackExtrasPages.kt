package com.cloudwrist.music.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.material3.*
import androidx.wear.compose.material3.lazy.transformedHeight
import com.cloudwrist.music.data.NetEaseComment
import com.cloudwrist.music.data.NetEaseDirectRepository
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cloudwrist.music.playback.EqPreset
import com.cloudwrist.music.playback.PlaybackExtrasHost
import com.cloudwrist.music.playback.QueueEntry
import com.cloudwrist.music.playback.SleepTimerState
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.delay

@Composable
internal fun SleepTimerPage(
    state: SleepTimerState,
    onSetMinutes: (Int) -> Unit,
    onSetEndOfTrack: () -> Unit,
    onCancel: () -> Unit,
) {
    WatchList { spec ->
        item { WatchPageHeader("睡眠定时", SurfaceTransformation(spec)) }
        item {
            Text(
                state.summaryLabel(),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (state.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            )
        }
        if (state.active) {
            item {
                MenuRow(
                    icon = Icons.Rounded.TimerOff,
                    title = "关闭定时",
                    subtitle = "取消当前睡眠倒计时",
                    click = onCancel,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
        item {
            MenuRow(
                icon = Icons.Rounded.MusicOff,
                title = "播完本首后停止",
                subtitle = "当前曲目结束时自动暂停",
                click = onSetEndOfTrack,
                selected = state.active && state.endOfTrack,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        val presets = listOf(15, 30, 45, 60)
        items(presets, key = { it }) { mins ->
            MenuRow(
                icon = Icons.Rounded.Bedtime,
                title = "$mins 分钟后停止",
                subtitle = "最后 4 秒平滑淡出暂停",
                click = { onSetMinutes(mins) },
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
    }
}

@Composable
internal fun PlayQueuePage(
    entries: List<QueueEntry>,
    isHeartbeatMode: Boolean,
    onJump: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onMoveNext: ((Int) -> Unit)? = null,
    onClearQueue: (() -> Unit)? = null,
) {
    WatchList(compact = !LocalIsPhone.current) { spec ->
        item { WatchPageHeader("播放队列", SurfaceTransformation(spec)) }
        item {
            val subtitle = when {
                entries.isEmpty() -> "当前队列为空"
                isHeartbeatMode -> "心动无限续播 · 共 ${entries.size} 首"
                else -> "共 ${entries.size} 首 · 点击可直接切歌"
            }
            Text(
                subtitle,
                fontSize = 11.sp,
                color = if (isHeartbeatMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            )
        }
        if (entries.isEmpty()) {
            item {
                Text(
                    "请先从本地音乐或网易云选择一首歌曲开始播放",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                )
            }
        } else {
            if (onClearQueue != null && entries.size > 1) {
                item {
                    MenuRow(
                        icon = Icons.Rounded.ClearAll,
                        title = "清空待播队列",
                        subtitle = "仅保留当前正在播放的曲目",
                        click = onClearQueue,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            }
            itemsIndexed(entries, key = { _, e -> e.id }) { idx, entry ->
                SurfaceButton(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).transformedHeight(this, spec),
                    selected = entry.isCurrent,
                    click = { onJump(idx) },
                    songRow = true,
                    transformation = SurfaceTransformation(spec),
                ) {
                    Text(
                        "${idx + 1}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (entry.isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(24.dp),
                        textAlign = TextAlign.Center,
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(
                            entry.title,
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (entry.isCurrent) MaterialTheme.colorScheme.primary else Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (entry.isCurrent) "${entry.artist} · 正在播放" else entry.artist,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!entry.isCurrent && entries.size > 1) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (onMoveNext != null) {
                                Box(
                                    Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                                        .clickable { onMoveNext(idx) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.VerticalAlignTop, "顶到下一首", Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            Box(
                                Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .clickable { onRemove(idx) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Close, "移出队列", Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    } else if (entry.isCurrent) {
                        Icon(Icons.Rounded.GraphicEq, "正在播放", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
internal fun AudioEffectsPage(
    currentPreset: EqPreset,
    customBands: List<Float>,
    currentSpeed: Float,
    onSelectPreset: (EqPreset) -> Unit,
    onAdjustCustomBand: (Int, Float) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    btAutoResume: Boolean = false,
    onToggleBtAutoResume: ((Boolean) -> Unit)? = null,
    loudnessNorm: Boolean = false,
    onToggleLoudnessNorm: ((Boolean) -> Unit)? = null,
    smoothFade: Boolean = true,
    onToggleSmoothFade: ((Boolean) -> Unit)? = null,
    crossfadeSeconds: Int = 0,
    onSelectCrossfadeSeconds: ((Int) -> Unit)? = null,
    carLyricBroadcast: Boolean = false,
    onToggleCarLyricBroadcast: ((Boolean) -> Unit)? = null,
) {
    val bandLabels10 = listOf(
        "31Hz 极低", "62Hz 低音", "125Hz 浑厚", "250Hz 温暖", "500Hz 中低",
        "1kHz 人声", "2kHz 清晰", "4kHz 明亮", "8kHz 齿音", "16kHz 空气",
    )
    val custom10Bands by com.cloudwrist.music.playback.PlaybackExtrasHost.customEq10Bands.collectAsStateWithLifecycle()
    val vocalAttenuation by com.cloudwrist.music.playback.PlaybackExtrasHost.vocalAttenuation.collectAsStateWithLifecycle()
    val crossfeedLevel by com.cloudwrist.music.playback.PlaybackExtrasHost.crossfeedLevel.collectAsStateWithLifecycle()
    val tubeWarmth by com.cloudwrist.music.playback.PlaybackExtrasHost.tubeWarmth.collectAsStateWithLifecycle()
    val monoDownmix by com.cloudwrist.music.playback.PlaybackExtrasHost.monoDownmix.collectAsStateWithLifecycle()
    val lrBalance by com.cloudwrist.music.playback.PlaybackExtrasHost.lrBalance.collectAsStateWithLifecycle()
    val skipSilence by com.cloudwrist.music.playback.PlaybackExtrasHost.skipSilence.collectAsStateWithLifecycle()
    val audioPathInfo by com.cloudwrist.music.playback.PlaybackExtrasHost.audioPathInfo.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptics = rememberWatchHaptics()
    val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    WatchList { spec ->
        item { WatchPageHeader("音效与音质", SurfaceTransformation(spec)) }
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.34f))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text("Hi-Res 音频引擎", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text(audioPathInfo, fontSize = 11.sp, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("64-bit 双精度滤波 · 24-bit 超清母带优先 · 自然醇厚耐听直驱", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            val pct = (vocalAttenuation * 100f).toInt().coerceIn(0, 100)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.90f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("伴唱模式 · 人声减弱", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.weight(1f))
                    Text(
                        if (pct == 0) "原声" else "-${pct}%",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable {
                                com.cloudwrist.music.playback.PlaybackExtrasHost.setVocalAttenuation((vocalAttenuation - 0.1f).coerceAtLeast(0f))
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Remove, "减少人声减弱", Modifier.size(15.dp), tint = Color.White)
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color.White.copy(alpha = 0.14f)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(vocalAttenuation.coerceIn(0f, 1f))
                                .clip(RoundedCornerShape(3.dp))
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                    Box(
                        Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable {
                                com.cloudwrist.music.playback.PlaybackExtrasHost.setVocalAttenuation((vocalAttenuation + 0.1f).coerceAtMost(1f))
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Add, "增强人声减弱", Modifier.size(15.dp), tint = Color.White)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("原声" to 0f, "伴唱 50%" to 0.5f, "纯伴奏" to 1.0f).forEach { (lbl, v) ->
                        val active = kotlin.math.abs(vocalAttenuation - v) < 0.05f
                        Box(
                            Modifier
                                .weight(1f)
                                .height(28.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.White.copy(alpha = 0.08f))
                                .clickable { com.cloudwrist.music.playback.PlaybackExtrasHost.setVocalAttenuation(v) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                lbl,
                                fontSize = 10.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                            )
                        }
                    }
                }
            }
        }
        item {
            Text(
                "播放倍速 · ${formatSpeedLabel(currentSpeed)}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
            )
        }
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                speeds.forEach { spd ->
                    val active = kotlin.math.abs(currentSpeed - spd) < 0.02f
                    Box(
                        Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                if (active) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer,
                            )
                            .clickable { onSelectSpeed(spd) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            formatSpeedLabel(spd),
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        item {
            Text(
                "均衡器预设（EQ）",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
            )
        }
        items(EqPreset.entries, key = { it.name }) { preset ->
            MenuRow(
                icon = Icons.Rounded.Equalizer,
                title = preset.label,
                subtitle = preset.subtitle,
                click = { onSelectPreset(preset) },
                selected = preset == currentPreset,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
        if (currentPreset == EqPreset.CUSTOM) {
            item {
                Text(
                    "自定义 10 段母带均衡（-8 dB ~ +8 dB）",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                )
            }
            itemsIndexed(bandLabels10, key = { idx, _ -> "eq10_band_$idx" }) { idx, bandName ->
                val gain = custom10Bands.getOrElse(idx) { 0f }
                val fraction = ((gain + 8f) / 16f).coerceIn(0f, 1f)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(bandName, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.weight(1f))
                        Text(
                            if (gain >= 0f) "+%.1f dB".format(gain) else "%.1f dB".format(gain),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f))
                                .clickable { com.cloudwrist.music.playback.PlaybackExtrasHost.setCustomEq10Band(idx, (gain - 1.0f).coerceAtLeast(-8.0f)) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Remove, "降低频段", Modifier.size(15.dp), tint = Color.White)
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.14f)),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(fraction)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                        Box(
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f))
                                .clickable { com.cloudwrist.music.playback.PlaybackExtrasHost.setCustomEq10Band(idx, (gain + 1.0f).coerceAtMost(8.0f)) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Add, "提升频段", Modifier.size(15.dp), tint = Color.White)
                        }
                    }
                }
            }
        }
        if (onToggleLoudnessNorm != null) {
            item {
                ToggleRow(
                    title = "跨平台响度均衡",
                    subtitle = "64-bit RMS 温和动态补偿 + 软拐点防削波限幅",
                    checked = loudnessNorm,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    click = { onToggleLoudnessNorm(!loudnessNorm) },
                )
            }
        }
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("BS2B 自然头外声场 (Crossfeed)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        Text("模拟监听音箱交叉馈送，久听不累、缓解头中效应", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        if (crossfeedLevel <= 0.01f) "关闭" else "${(crossfeedLevel * 100f).toInt()}%",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("关闭" to 0f, "柔和" to 0.35f, "自然" to 0.65f, "浓郁" to 1.0f).forEach { (lbl, v) ->
                        val active = kotlin.math.abs(crossfeedLevel - v) < 0.08f
                        Box(
                            Modifier
                                .weight(1f)
                                .height(28.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.White.copy(alpha = 0.08f))
                                .clickable { com.cloudwrist.music.playback.PlaybackExtrasHost.setCrossfeedLevel(v) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(lbl, fontSize = 10.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White)
                        }
                    }
                }
            }
        }
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("模拟胆机暖声 (偶次谐波)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        Text("柔化数码冷硬感，增添人声与原声乐器温润厚度", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        if (tubeWarmth <= 0.01f) "关闭" else "${(tubeWarmth * 100f).toInt()}%",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("关闭" to 0f, "轻暖" to 0.35f, "温润" to 0.70f, "醇厚" to 1.0f).forEach { (lbl, v) ->
                        val active = kotlin.math.abs(tubeWarmth - v) < 0.08f
                        Box(
                            Modifier
                                .weight(1f)
                                .height(28.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.White.copy(alpha = 0.08f))
                                .clickable { com.cloudwrist.music.playback.PlaybackExtrasHost.setTubeWarmth(v) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(lbl, fontSize = 10.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White)
                        }
                    }
                }
            }
        }
        item {
            ToggleRow(
                title = "单声道合并 (单耳聆听)",
                subtitle = "左右声道无损融合，仅戴单只耳机不丢乐器声部",
                checked = monoDownmix,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
                click = { com.cloudwrist.music.playback.PlaybackExtrasHost.setMonoDownmix(!monoDownmix) },
            )
        }
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val balLabel = when {
                    kotlin.math.abs(lrBalance) < 0.05f -> "居中"
                    lrBalance < 0f -> "偏左 ${(-lrBalance * 100f).toInt()}%"
                    else -> "偏右 ${(lrBalance * 100f).toInt()}%"
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("左右声道平衡", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.weight(1f))
                    Text(balLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(28.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable { com.cloudwrist.music.playback.PlaybackExtrasHost.setLrBalance((lrBalance - 0.1f).coerceAtLeast(-1f)) },
                        contentAlignment = Alignment.Center,
                    ) { Text("偏左", fontSize = 10.sp, color = Color.White) }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(28.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (kotlin.math.abs(lrBalance) < 0.05f) MaterialTheme.colorScheme.primaryContainer else Color.White.copy(alpha = 0.08f))
                            .clickable { com.cloudwrist.music.playback.PlaybackExtrasHost.setLrBalance(0f) },
                        contentAlignment = Alignment.Center,
                    ) { Text("居中", fontSize = 10.sp, color = if (kotlin.math.abs(lrBalance) < 0.05f) MaterialTheme.colorScheme.onPrimaryContainer else Color.White) }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(28.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable { com.cloudwrist.music.playback.PlaybackExtrasHost.setLrBalance((lrBalance + 0.1f).coerceAtMost(1f)) },
                        contentAlignment = Alignment.Center,
                    ) { Text("偏右", fontSize = 10.sp, color = Color.White) }
                }
            }
        }
        item {
            ToggleRow(
                title = "跳过静音片段",
                subtitle = "自动略过播客与现场曲目中的长段静音空白",
                checked = skipSilence,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
                click = { com.cloudwrist.music.playback.PlaybackExtrasHost.setSkipSilence(!skipSilence) },
            )
        }
        if (onToggleSmoothFade != null) {
            item {
                ToggleRow(
                    title = "柔和淡入淡出",
                    subtitle = "续播平顺渐入，睡眠定时最后 10 秒渐弱停播",
                    checked = smoothFade,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    click = { onToggleSmoothFade(!smoothFade) },
                )
            }
        }
        if (onSelectCrossfadeSeconds != null) {
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("切歌淡入淡出", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text(
                                if (crossfadeSeconds <= 0) "已关闭 · 曲目衔接原样播放" else "尾声渐弱 + 新歌渐入（${crossfadeSeconds} 秒）",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            if (crossfadeSeconds <= 0) "关闭" else "${crossfadeSeconds}s",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .weight(1f)
                                .height(32.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White.copy(alpha = if (crossfadeSeconds > 0) 0.14f else 0.06f))
                                .clickable(enabled = crossfadeSeconds > 0) {
                                    onSelectCrossfadeSeconds((crossfadeSeconds - 1).coerceAtLeast(0))
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("-1s", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .height(32.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White.copy(alpha = if (crossfadeSeconds < 5) 0.14f else 0.06f))
                                .clickable(enabled = crossfadeSeconds < 5) {
                                    onSelectCrossfadeSeconds((crossfadeSeconds + 1).coerceAtMost(5))
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("+1s", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                }
            }
        }
        if (onToggleCarLyricBroadcast != null) {
            item {
                ToggleRow(
                    title = "蓝牙车机 / 外设实时歌词",
                    subtitle = "通过 AVRCP 媒体元数据推送当前歌词句",
                    checked = carLyricBroadcast,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    click = { onToggleCarLyricBroadcast(!carLyricBroadcast) },
                )
            }
        }
        if (onToggleBtAutoResume != null) {
            item {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable { onToggleBtAutoResume(!btAutoResume) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("连上蓝牙耳机自动续播", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color.White)
                        Text("A2DP 音频通道连接后自动恢复播放", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (btAutoResume) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.14f))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            if (btAutoResume) "已开启" else "已关闭",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (btAutoResume) MaterialTheme.colorScheme.onPrimary else Color.White.copy(alpha = 0.78f),
                        )
                    }
                }
            }
        }
        item {
            val autoEqAuto by PlaybackExtrasHost.autoEqAutoMatch.collectAsStateWithLifecycle()
            val manualAutoEqId by PlaybackExtrasHost.autoEqProfileId.collectAsStateWithLifecycle()
            val detectedBt by PlaybackExtrasHost.detectedBtDeviceName.collectAsStateWithLifecycle()
            val activeAutoEq = com.cloudwrist.music.playback.AutoEqDatabase.findById(manualAutoEqId)
                ?: if (autoEqAuto) com.cloudwrist.music.playback.AutoEqDatabase.matchByDeviceName(detectedBt) else null
            var showAutoEqList by remember { mutableStateOf(false) }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            haptics.tap()
                            PlaybackExtrasHost.setAutoEqAutoMatch(!autoEqAuto)
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("AutoEQ 耳机频响校准", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        Text(
                            activeAutoEq?.let { "当前生效：${it.name}" }
                                ?: if (autoEqAuto) "连上蓝牙耳机自动匹配温润音乐校准曲线" else "默认关闭自动校准以保留饱满低频，可按需开启或手动选择",
                            fontSize = 11.sp,
                            color = if (activeAutoEq != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (autoEqAuto) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.14f))
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Text(
                            if (autoEqAuto) "自动匹配" else "仅手动",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (autoEqAuto) MaterialTheme.colorScheme.onPrimary else Color.White,
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable {
                            haptics.tap()
                            showAutoEqList = !showAutoEqList
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        if (showAutoEqList) "收起耳机校准库" else "选择耳机型号（内置 ${com.cloudwrist.music.playback.AutoEqDatabase.profiles.size} 款）",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                    )
                    Icon(
                        if (showAutoEqList) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        null,
                        Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                if (showAutoEqList) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (manualAutoEqId == null) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.06f))
                                .clickable {
                                    haptics.tap()
                                    PlaybackExtrasHost.setAutoEqProfileId(null)
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "关闭手动指定（按蓝牙自动匹配/平直）",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (manualAutoEqId == null) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                            )
                        }
                        com.cloudwrist.music.playback.AutoEqDatabase.profiles.forEach { profile ->
                            val selected = manualAutoEqId == profile.id
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f) else Color.White.copy(alpha = 0.06f))
                                    .clickable {
                                        haptics.tap()
                                        PlaybackExtrasHost.setAutoEqProfileId(if (selected) null else profile.id)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    profile.name,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                )
                                Text(
                                    profile.note,
                                    fontSize = 10.sp,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
        item {
            val bitPerfect by PlaybackExtrasHost.bitPerfectHiRes.collectAsStateWithLifecycle()
            val autoplaySimilar by PlaybackExtrasHost.autoplaySimilar.collectAsStateWithLifecycle()
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SurfaceButton(
                    modifier = Modifier.fillMaxWidth().transformedHeight(this@item, spec),
                    selected = bitPerfect,
                    click = {
                        haptics.tap()
                        val next = !bitPerfect
                        PlaybackExtrasHost.setBitPerfectHiRes(next)
                        Toast.makeText(
                            context,
                            if (next) "已开启 24-bit Hi-Res 浮点直出（24-bit FLAC 绕过 DSP 直连 DAC）" else "已切回全格式 64-bit DSP + 360° 模式",
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                    transformation = SurfaceTransformation(spec),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("USB DAC 24-bit Hi-Res 独占直出", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color.White)
                            Text("24-bit 无损绕过 EQ/360 直出 32-bit 浮点（16-bit 仍兼容）", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (bitPerfect) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                if (bitPerfect) "已开启" else "已关闭",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (bitPerfect) MaterialTheme.colorScheme.onPrimary else Color.White.copy(alpha = 0.78f),
                            )
                        }
                    }
                }
                SurfaceButton(
                    modifier = Modifier.fillMaxWidth().transformedHeight(this@item, spec),
                    selected = autoplaySimilar,
                    click = {
                        haptics.tap()
                        PlaybackExtrasHost.setAutoplaySimilar(!autoplaySimilar)
                    },
                    transformation = SurfaceTransformation(spec),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("播完自动无限续播（Autoplay）", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color.White)
                            Text("歌单播完最后一首后自动追加相似推荐曲目", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (autoplaySimilar) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                if (autoplaySimilar) "已开启" else "已关闭",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (autoplaySimilar) MaterialTheme.colorScheme.onPrimary else Color.White.copy(alpha = 0.78f),
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun formatSpeedLabel(speed: Float): String = when {
    kotlin.math.abs(speed - 1.0f) < 0.02f -> "1.0x"
    kotlin.math.abs(speed - 1.5f) < 0.02f -> "1.5x"
    kotlin.math.abs(speed - 2.0f) < 0.02f -> "2.0x"
    else -> "%.2fx".format(speed)
}

private enum class CommentTab(val label: String) {
    ALL("全部"),
    HOT("热评"),
    RECENT("最新"),
}

private val WATCH_QUICK_COMMENTS = listOf("好听", "单曲循环中", "太有感觉了", "前奏绝了")

@Composable
internal fun NetEaseCommentsPage(
    songId: Long?,
    songTitle: String,
    songArtist: String,
    repository: NetEaseDirectRepository,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberWatchHaptics()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val isPhone = LocalIsPhone.current

    var resolvedSongId by remember(songId, songTitle, songArtist) { mutableLongStateOf(songId?.takeIf { it > 0L } ?: 0L) }
    var comments by remember(songId, songTitle, songArtist) { mutableStateOf<List<NetEaseComment>>(emptyList()) }
    var pendingLikeIds by remember(songId, songTitle, songArtist) { mutableStateOf<Set<Long>>(emptySet()) }
    var loading by remember(songId, songTitle, songArtist) { mutableStateOf(true) }
    var error by remember(songId, songTitle, songArtist) { mutableStateOf<String?>(null) }
    var selectedTab by remember(songId, songTitle, songArtist) { mutableStateOf(CommentTab.ALL) }
    var composingOnWatch by remember(songId, songTitle) { mutableStateOf(false) }
    var composeFocusNonce by remember { mutableIntStateOf(0) }
    val watchInputFocus = remember { FocusRequester() }

    LaunchedEffect(composeFocusNonce) {
        if (!isPhone && composingOnWatch && composeFocusNonce > 0) {
            delay(220)
            runCatching { watchInputFocus.requestFocus() }
            keyboardController?.show()
        }
    }

    LaunchedEffect(songId, songTitle, songArtist) {
        loading = true
        error = null
        try {
            val resolvedId = songId?.takeIf { it > 0L } ?: run {
                val query = listOf(songTitle.trim(), songArtist.trim())
                    .filter { it.isNotBlank() && it != "本地音乐" && it != "选择一首歌" && it != "未知音乐人" }
                    .joinToString(" ")
                if (query.isBlank()) 0L else repository.searchTracks(query, limit = 5).firstOrNull()?.id ?: 0L
            }
            resolvedSongId = resolvedId
            if (resolvedId <= 0L) {
                error = "未在网易云匹配到该歌曲的评论"
            } else {
                comments = repository.fetchSongComments(resolvedId, limit = 30)
                if (comments.isEmpty()) error = "暂无歌曲评论"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = "加载评论失败，请检查网络"
        } finally {
            loading = false
        }
    }

    var draftComment by remember(songId, songTitle) { mutableStateOf("") }
    var postingComment by remember(songId, songTitle) { mutableStateOf(false) }

    fun submitComment(overrideText: String? = null) {
        val text = (overrideText ?: draftComment).trim()
        if (text.isBlank() || postingComment || resolvedSongId <= 0L) return
        if (!repository.isLoggedIn) {
            Toast.makeText(context, "请先登录网易云账号后再发表评论", Toast.LENGTH_SHORT).show()
            return
        }
        postingComment = true
        scope.launch {
            val posted = repository.postSongComment(resolvedSongId, text)
            postingComment = false
            if (posted != null) {
                if (overrideText == null) draftComment = ""
                comments = listOf(posted) + comments
                error = null
                if (!isPhone) {
                    composingOnWatch = false
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                }
                Toast.makeText(context, "评论已发表", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "发表评论失败，请检查网络或登录状态", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val displayedComments = remember(comments, selectedTab) {
        when (selectedTab) {
            CommentTab.ALL -> comments
            CommentTab.HOT -> comments.filter { it.isHot }.ifEmpty { comments }
            CommentTab.RECENT -> comments.filter { !it.isHot }.ifEmpty { comments }
        }
    }

    WatchList(
        compact = !isPhone,
        rotaryActive = isPhone || !composingOnWatch,
    ) { spec ->
        item { WatchPageHeader("网易云评论", SurfaceTransformation(spec)) }
        item {
            Text(
                songTitle,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            )
        }
        if (resolvedSongId > 0L) {
            if (isPhone) {
                item {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(21.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(21.dp))
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            BasicTextField(
                                value = draftComment,
                                onValueChange = { if (it.length <= 140) draftComment = it },
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 13.sp),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { submitComment() }),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                decorationBox = { field ->
                                    if (draftComment.isBlank()) {
                                        Text("写一条云村评论…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    field()
                                },
                            )
                        }
                        Box(
                            Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(
                                    if (draftComment.isNotBlank() && !postingComment) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                )
                                .clickable(enabled = draftComment.isNotBlank() && !postingComment) { submitComment() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Send,
                                "发表评论",
                                Modifier.size(18.dp),
                                tint = if (draftComment.isNotBlank() && !postingComment) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                // Watch-friendly composer: 1-tap toggle input (IME-safe) + quick comment chips
                item {
                    if (composingOnWatch) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    BasicTextField(
                                        value = draftComment,
                                        onValueChange = { if (it.length <= 140) draftComment = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(watchInputFocus),
                                        textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 12.sp),
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                        keyboardActions = KeyboardActions(onSend = { submitComment() }),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        decorationBox = { field ->
                                            if (draftComment.isBlank()) {
                                                Text("输入评论…", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            field()
                                        },
                                    )
                                }
                                Box(
                                    Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (draftComment.isNotBlank() && !postingComment) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        )
                                        .clickable(enabled = draftComment.isNotBlank() && !postingComment) {
                                            haptics.tap()
                                            submitComment()
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.Send,
                                        "发送",
                                        Modifier.size(16.dp),
                                        tint = if (draftComment.isNotBlank() && !postingComment) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Box(
                                    Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .clickable {
                                            haptics.tap()
                                            composingOnWatch = false
                                            focusManager.clearFocus(force = true)
                                            keyboardController?.hide()
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.Close, "收起", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    } else {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable {
                                    haptics.tap()
                                    if (!repository.isLoggedIn) {
                                        Toast.makeText(context, "请先登录网易云账号后再发表评论", Toast.LENGTH_SHORT).show()
                                        return@clickable
                                    }
                                    composingOnWatch = true
                                    composeFocusNonce++
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(Icons.Rounded.Edit, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(6.dp))
                            Text("写一条云村评论…", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                item {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        WATCH_QUICK_COMMENTS.forEach { preset ->
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f))
                                    .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(999.dp))
                                    .clickable(enabled = !postingComment) {
                                        haptics.tap()
                                        submitComment(overrideText = preset)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Text(preset, fontSize = 10.sp, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        if (!loading && error == null && comments.isNotEmpty()) {
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    CommentTab.entries.forEach { tab ->
                        val active = tab == selectedTab
                        Box(
                            Modifier
                                .weight(1f)
                                .height(if (isPhone) 32.dp else 28.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (active) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainer,
                                )
                                .clickable {
                                    haptics.tap()
                                    selectedTab = tab
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                tab.label,
                                fontSize = if (isPhone) 12.sp else 10.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        if (loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 22.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            }
        } else if (error != null) {
            item {
                Text(
                    error.orEmpty(),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                )
            }
        } else {
            items(displayedComments, key = { it.commentId }) { c ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f))
                        .padding(horizontal = if (isPhone) 12.dp else 10.dp, vertical = if (isPhone) 10.dp else 8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (c.isHot) {
                            Text(
                                "热评",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                        }
                        Text(
                            c.userName,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        val busy = c.commentId in pendingLikeIds
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (c.liked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                                    else Color.White.copy(alpha = 0.08f),
                                )
                                .clickable(enabled = !busy && resolvedSongId > 0L) {
                                    haptics.tap()
                                    if (!repository.isLoggedIn) {
                                        Toast.makeText(context, "请先登录网易云账号后再点赞", Toast.LENGTH_SHORT).show()
                                        return@clickable
                                    }
                                    val nextLiked = !c.liked
                                    val delta = if (nextLiked) 1 else -1
                                    pendingLikeIds = pendingLikeIds + c.commentId
                                    comments = comments.map { item ->
                                        if (item.commentId == c.commentId) {
                                            item.copy(
                                                liked = nextLiked,
                                                likedCount = (item.likedCount + delta).coerceAtLeast(0),
                                            )
                                        } else item
                                    }
                                    scope.launch {
                                        val ok = repository.toggleLikeComment(resolvedSongId, c.commentId, nextLiked)
                                        pendingLikeIds = pendingLikeIds - c.commentId
                                        if (!ok) {
                                            comments = comments.map { item ->
                                                if (item.commentId == c.commentId) {
                                                    item.copy(
                                                        liked = !nextLiked,
                                                        likedCount = (item.likedCount - delta).coerceAtLeast(0),
                                                    )
                                                } else item
                                            }
                                            Toast.makeText(context, "点赞失败，请检查网络或登录状态", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                                .padding(horizontal = if (isPhone) 7.dp else 9.dp, vertical = if (isPhone) 3.dp else 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (c.liked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                                if (c.liked) "取消点赞" else "点赞评论",
                                Modifier.size(if (isPhone) 12.dp else 13.dp),
                                tint = if (c.liked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (c.likedCount > 0) {
                                Spacer(Modifier.width(3.dp))
                                Text(
                                    formatLikeCount(c.likedCount),
                                    fontSize = 10.sp,
                                    fontWeight = if (c.liked) FontWeight.Bold else FontWeight.Normal,
                                    color = if (c.liked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Text(
                        c.content,
                        fontSize = 12.sp,
                        lineHeight = if (isPhone) 18.sp else 16.sp,
                        color = Color.White.copy(alpha = 0.94f),
                    )
                    if (c.timeStr.isNotBlank()) {
                        Text(
                            c.timeStr,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private fun formatLikeCount(count: Int): String = when {
    count >= 100_000 -> "${count / 10_000}万"
    count >= 10_000 -> "%.1f万".format(count / 10_000f)
    else -> count.toString()
}
