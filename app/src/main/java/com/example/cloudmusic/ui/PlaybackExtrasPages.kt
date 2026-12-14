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
import com.cloudwrist.music.playback.EqPreset
import com.cloudwrist.music.playback.QueueEntry
import com.cloudwrist.music.playback.SleepTimerState
import kotlinx.coroutines.CancellationException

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
) {
    val bandLabels = listOf("60Hz 低音", "230Hz 中低", "910Hz 人声", "3.6kHz 清晰", "14kHz 高音")
    val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    WatchList { spec ->
        item { WatchPageHeader("音效与倍速", SurfaceTransformation(spec)) }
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
                    "自定义 5 段均衡（-6 dB ~ +8 dB）",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                )
            }
            itemsIndexed(bandLabels, key = { idx, _ -> "eq_band_$idx" }) { idx, bandName ->
                val gain = customBands.getOrElse(idx) { 0f }
                val fraction = ((gain + 6f) / 14f).coerceIn(0f, 1f)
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
                                .clickable { onAdjustCustomBand(idx, (gain - 1.0f).coerceAtLeast(-6.0f)) },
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
                                .clickable { onAdjustCustomBand(idx, (gain + 1.0f).coerceAtMost(8.0f)) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Add, "提升频段", Modifier.size(15.dp), tint = Color.White)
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
    var resolvedSongId by remember(songId, songTitle, songArtist) { mutableLongStateOf(songId?.takeIf { it > 0L } ?: 0L) }
    var comments by remember(songId, songTitle, songArtist) { mutableStateOf<List<NetEaseComment>>(emptyList()) }
    var pendingLikeIds by remember(songId, songTitle, songArtist) { mutableStateOf<Set<Long>>(emptySet()) }
    var loading by remember(songId, songTitle, songArtist) { mutableStateOf(true) }
    var error by remember(songId, songTitle, songArtist) { mutableStateOf<String?>(null) }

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
                comments = repository.fetchSongComments(resolvedId, limit = 25)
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

    fun submitComment() {
        val text = draftComment.trim()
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
                draftComment = ""
                comments = listOf(posted) + comments
                error = null
                Toast.makeText(context, "评论已发表", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "发表评论失败，请检查网络或登录状态", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val isPhone = LocalIsPhone.current
    WatchList(compact = !isPhone) { spec ->
        item { WatchPageHeader("热门评论", SurfaceTransformation(spec)) }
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
        if (isPhone && resolvedSongId > 0L) {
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
                            Icons.Rounded.Send,
                            "发表评论",
                            Modifier.size(18.dp),
                            tint = if (draftComment.isNotBlank() && !postingComment) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
            items(comments, key = { it.commentId }) { c ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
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
                            Spacer(Modifier.width(6.dp))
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
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (c.liked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                                if (c.liked) "取消点赞" else "点赞评论",
                                Modifier.size(12.dp),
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
                        lineHeight = 18.sp,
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
