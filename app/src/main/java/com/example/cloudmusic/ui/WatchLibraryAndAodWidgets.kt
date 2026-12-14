package com.cloudwrist.music.ui

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.cloudwrist.music.data.Song
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal enum class LocalLibraryGroupTab(val label: String) {
    ALL("全部"),
    ARTIST("歌手"),
    ALBUM("专辑"),
    FOLDER("文件夹"),
}

internal data class LocalSongGroup(
    val key: String,
    val title: String,
    val songs: List<Song>,
)

internal fun buildLocalSongGroups(
    songs: List<Song>,
    tab: LocalLibraryGroupTab,
): List<LocalSongGroup> {
    if (tab == LocalLibraryGroupTab.ALL) return emptyList()
    val grouped = when (tab) {
        LocalLibraryGroupTab.ARTIST -> songs.groupBy { it.artist.trim().ifBlank { "未知歌手" } }
        LocalLibraryGroupTab.ALBUM -> songs.groupBy { it.album.trim().ifBlank { "未知专辑" } }
        LocalLibraryGroupTab.FOLDER -> songs.groupBy { s ->
            s.filePath?.let { File(it).parentFile?.name }?.takeIf { it.isNotBlank() } ?: "内部存储"
        }
        LocalLibraryGroupTab.ALL -> emptyMap()
    }
    return grouped.entries
        .map { (name, list) -> LocalSongGroup(key = "${tab.name}:$name", title = name, songs = list) }
        .sortedByDescending { it.songs.size }
}

@Composable
internal fun LocalLibraryGroupTabRow(
    selectedTab: LocalLibraryGroupTab,
    selectedGroupName: String?,
    onSelectTab: (LocalLibraryGroupTab) -> Unit,
    onClearGroup: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            LocalLibraryGroupTab.entries.forEach { tab ->
                val active = tab == selectedTab
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (active) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f),
                        )
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tab.label,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                        maxLines = 1,
                    )
                }
            }
        }
        if (selectedGroupName != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f))
                    .clickable(onClick = onClearGroup)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = when (selectedTab) {
                        LocalLibraryGroupTab.ARTIST -> Icons.Rounded.Person
                        LocalLibraryGroupTab.ALBUM -> Icons.Rounded.Album
                        else -> Icons.Rounded.Folder
                    },
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "$selectedGroupName · 点击返回分组",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Pure-black OLED minimal AOD playback screen for Wear OS watches.
 * Displays only current clock time, song title, and current lyric line to minimize
 * pixel burn-in and battery consumption, with double-tap to exit.
 */
private tailrec fun android.content.Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Wear OS Always-On / Ambient-inspired minimal OLED playback screen.
 * Follows Google Wear OS Always-On developer guidelines:
 * - True black (#000000) background (>85% black pixels) with zero animations or high-frequency bars.
 * - Minute-cadence clock refresh to minimize CPU wakeups.
 * - Safe >= 10px edge padding (28dp/26dp) + low-luminance thin typography + outline pill when
 *   [burnInProtection] is enabled.
 * - Optional [blindGestures] (single-tap play/pause, swipe prev/next) controlled by user in Settings.
 */
@Composable
internal fun WatchAodPlaybackOverlay(
    title: String,
    activeLyricLine: String,
    isPlaying: Boolean,
    burnInProtection: Boolean = true,
    blindGestures: Boolean = true,
    onTogglePlay: () -> Unit = {},
    onPrev: () -> Unit = {},
    onNext: () -> Unit = {},
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    DisposableEffect(burnInProtection) {
        val window = context.findActivity()?.window
        val prevBrightness = window?.attributes?.screenBrightness ?: -1f
        if (window != null && burnInProtection) {
            val attrs = window.attributes
            attrs.screenBrightness = 0.08f
            window.attributes = attrs
        }
        onDispose {
            if (window != null) {
                val attrs = window.attributes
                attrs.screenBrightness = prevBrightness
                window.attributes = attrs
            }
        }
    }

    var clockText by remember { mutableStateOf("") }
    var shiftStep by remember { mutableIntStateOf(0) }
    LaunchedEffect(burnInProtection) {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (true) {
            clockText = fmt.format(Date())
            if (burnInProtection) {
                shiftStep = (shiftStep + 1) % 8
            }
            // Minute-level tick matching Wear OS AmbientTickEffect guidance
            delay(60_000L)
        }
    }
    val pixelOffsets = remember {
        listOf(0 to 0, 5 to -4, 6 to 3, 2 to 6, -5 to 4, -6 to -2, -3 to -6, 3 to 5)
    }
    val (shiftX, shiftY) = if (burnInProtection) pixelOffsets[shiftStep] else (0 to 0)

    val clockAlpha = if (burnInProtection) 0.72f else 0.90f
    val titleAlpha = if (burnInProtection) 0.62f else 0.82f
    val lyricAlpha = if (burnInProtection) 0.70f else 0.88f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(blindGestures) {
                detectTapGestures(
                    onTap = { if (blindGestures) onTogglePlay() },
                    onDoubleTap = { onExit() },
                )
            }
            .pointerInput(blindGestures) {
                if (!blindGestures) return@pointerInput
                var dragSum = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dragSum = 0f },
                    onHorizontalDrag = { _, dragAmount -> dragSum += dragAmount },
                    onDragEnd = {
                        if (dragSum > 60f) onPrev()
                        else if (dragSum < -60f) onNext()
                    },
                )
            }
            // >= 10px safe edge padding per Wear OS burn-in protection guidelines
            .padding(horizontal = 28.dp, vertical = 26.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.offset { IntOffset(shiftX, shiftY) },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Text(
                text = clockText,
                fontSize = 26.sp,
                fontWeight = FontWeight.Light,
                color = Color.White.copy(alpha = clockAlpha),
            )
            Text(
                text = title.ifBlank { "云腕音乐" },
                fontSize = 13.sp,
                fontWeight = if (burnInProtection) FontWeight.Normal else FontWeight.Medium,
                color = Color.White.copy(alpha = titleAlpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            if (activeLyricLine.isNotBlank()) {
                Text(
                    text = activeLyricLine,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Light,
                    color = Color.White.copy(alpha = lyricAlpha),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(2.dp))
            // Outlined (non-solid fill) status capsule following Wear OS Always-on outline guidance
            Box(
                modifier = Modifier
                    .border(
                        width = 1.dp,
                        color = Color.White.copy(alpha = if (burnInProtection) 0.24f else 0.36f),
                        shape = RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            ) {
                Text(
                    text = when {
                        !blindGestures -> if (isPlaying) "息屏播放中 · 双击退出" else "已暂停 · 双击退出"
                        isPlaying -> "单击暂停 · 滑动切歌 · 双击退出"
                        else -> "已暂停 · 单击续播 · 双击退出"
                    },
                    fontSize = 9.sp,
                    color = Color.White.copy(alpha = 0.42f),
                    maxLines = 1,
                )
            }
        }
    }
}
