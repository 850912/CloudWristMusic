package com.cloudwrist.music.ui

import android.app.Activity
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.cloudwrist.music.data.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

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

internal fun filterShortLocalSongs(
    songs: List<Song>,
    hideShortAudio: Boolean,
    minDurationMs: Long = 30_000L,
): List<Song> {
    if (!hideShortAudio) return songs
    return songs.filter { it.durationMs <= 0L || it.durationMs >= minDurationMs }
}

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
    hideShortAudio: Boolean = false,
    onToggleHideShortAudio: (() -> Unit)? = null,
) {
    val isPhone = LocalIsPhone.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (isPhone) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LocalLibraryGroupTab.entries.forEach { tab ->
                    val active = tab == selectedTab
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (active) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.78f),
                            )
                            .clickable { onSelectTab(tab) }
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tab.label,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                            maxLines = 1,
                        )
                    }
                }
            }
        } else {
            // Watch: strict 2x2 grid (<= 2 pills per row) so labels never clip
            LocalLibraryGroupTab.entries.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    pair.forEach { tab ->
                        val active = tab == selectedTab
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (active) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.78f),
                                )
                                .clickable { onSelectTab(tab) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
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
            }
        }
        if (onToggleHideShortAudio != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (hideShortAudio) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.50f)
                        else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.65f),
                    )
                    .clickable(onClick = onToggleHideShortAudio)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (hideShortAudio) "已过滤 30 秒以下短音频" else "过滤 30 秒以下短音频（铃声/语音）",
                    fontSize = if (isPhone) 12.sp else 10.sp,
                    fontWeight = if (hideShortAudio) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (hideShortAudio) MaterialTheme.colorScheme.onPrimaryContainer else Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (hideShortAudio) "已开" else "关闭",
                    fontSize = if (isPhone) 11.sp else 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (hideShortAudio) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.55f),
                )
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

private tailrec fun android.content.Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Wear OS Music Watchface & Always-On OLED Playback Screen.
 *
 * - Normal mode ([powerSaving] = false): A horological music watchface with 60-tick circular bezel,
 *   outer playback progress arc, large tabular timepiece, date capsule, frosted Now-Playing glass
 *   pill with mini circular cover, and either Gaussian-blurred album art ([WatchFaceStyle.COVER_BLUR])
 *   or static Monet fluid color mesh ([WatchFaceStyle.FLUID]).
 * - Power-saving mode ([powerSaving] = true): Pure-black (#000000) Wear OS Always-On minimal screen
 *   following Google Wear OS burn-in guidelines (>85% black pixels, minute-cadence refresh, safe
 *   >= 10px edge padding, thin low-luminance typography, and 8-step pixel shift).
 */
@Composable
internal fun WatchAodPlaybackOverlay(
    title: String,
    artist: String = "",
    activeLyricLine: String,
    isPlaying: Boolean,
    artwork: Bitmap? = null,
    coverTone: Color = Color(0xFF3E4E6E),
    secondaryCoverTone: Color = Color(0xFF1F2A44),
    accent: Color = Color(0xFFA8C7FA),
    progressFraction: Float = 0f,
    powerSaving: Boolean = false,
    burnInProtection: Boolean = true,
    blindGestures: Boolean = true,
    onTogglePlay: () -> Unit = {},
    onPrev: () -> Unit = {},
    onNext: () -> Unit = {},
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val applyDimBrightness = powerSaving && burnInProtection
    DisposableEffect(applyDimBrightness) {
        val window = context.findActivity()?.window
        val prevBrightness = window?.attributes?.screenBrightness ?: -1f
        if (window != null && applyDimBrightness) {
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
    var dateText by remember { mutableStateOf("") }
    var shiftStep by remember { mutableIntStateOf(0) }
    LaunchedEffect(powerSaving, burnInProtection) {
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val dateFmt = SimpleDateFormat("M月d日 E", Locale.getDefault())
        while (true) {
            val now = Date()
            clockText = timeFmt.format(now)
            dateText = dateFmt.format(now)
            if (powerSaving && burnInProtection) {
                shiftStep = (shiftStep + 1) % 8
            }
            // Refresh aligned to minute cadence to avoid waking CPU
            val msIntoMinute = now.time % 60_000L
            delay((60_000L - msIntoMinute).coerceIn(1_000L, 60_000L))
        }
    }

    // Pre-blur album cover off the UI thread when in Cover Blur Watchface mode
    var blurredCover by remember { mutableStateOf<ImageBitmap?>(null) }
    val miniCover = remember(artwork) { artwork?.asImageBitmap() }
    LaunchedEffect(artwork, powerSaving) {
        if (powerSaving || artwork == null) {
            blurredCover = null
        } else {
            blurredCover = withContext(Dispatchers.Default) {
                runCatching { preBlurBackdropBitmap(artwork, radiusDp = 20).asImageBitmap() }.getOrNull()
            }
        }
    }

    androidx.activity.compose.BackHandler(enabled = true) { onExit() }
    val latestToggle by rememberUpdatedState(onTogglePlay)
    val latestPrev by rememberUpdatedState(onPrev)
    val latestNext by rememberUpdatedState(onNext)
    val latestExit by rememberUpdatedState(onExit)

    val gestureModifier = Modifier
        .fillMaxSize()
        .pointerInput(blindGestures) {
            detectTapGestures(
                onTap = { if (blindGestures) latestToggle() },
                onDoubleTap = { latestExit() },
            )
        }
        .pointerInput(blindGestures) {
            if (!blindGestures) return@pointerInput
            var dragSum = 0f
            detectHorizontalDragGestures(
                onDragStart = { dragSum = 0f },
                onHorizontalDrag = { _, dragAmount -> dragSum += dragAmount },
                onDragEnd = {
                    if (dragSum > 60f) latestPrev()
                    else if (dragSum < -60f) latestNext()
                },
            )
        }

    if (powerSaving) {
        // Pure-black Wear OS Always-On minimal mode (OLED power-saving)
        val pixelOffsets = remember {
            listOf(0 to 0, 5 to -4, 6 to 3, 2 to 6, -5 to 4, -6 to -2, -3 to -6, 3 to 5)
        }
        val (shiftX, shiftY) = if (burnInProtection) pixelOffsets[shiftStep] else (0 to 0)
        val clockAlpha = if (burnInProtection) 0.72f else 0.90f
        val titleAlpha = if (burnInProtection) 0.62f else 0.82f
        val lyricAlpha = if (burnInProtection) 0.70f else 0.88f

        Box(
            modifier = gestureModifier
                .background(Color.Black)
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
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-0.5).sp,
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
                            !blindGestures -> if (isPlaying) "省电息屏 · 双击退出" else "已暂停 · 双击退出"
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
        return
    }

    // Rich Music Watchface Mode (Cover Blur or Fluid Monet Mesh + Horological Dial)
    val clampedProgress = progressFraction.coerceIn(0f, 1f)
    Box(
        modifier = gestureModifier.background(Color(0xFF07090F)),
        contentAlignment = Alignment.Center,
    ) {
        // Layer 1: Watchface Backdrop
        if (blurredCover != null) {
            Image(
                bitmap = blurredCover!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // Luxury radial + vertical dark vignette for crisp dial legibility
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Black.copy(alpha = 0.42f),
                                0.45f to Color.Black.copy(alpha = 0.36f),
                                1.0f to Color.Black.copy(alpha = 0.78f),
                            ),
                        ),
                    ),
            )
        } else {
            // Static Monet Fluid Mesh (zero 60fps redraw cost, rich glassy depth)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawRect(Color(0xFF07090F))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(coverTone.copy(alpha = 0.78f), Color.Transparent),
                        center = Offset(w * 0.24f, h * 0.24f),
                        radius = w * 0.72f,
                    ),
                    radius = w * 0.72f,
                    center = Offset(w * 0.24f, h * 0.24f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(secondaryCoverTone.copy(alpha = 0.72f), Color.Transparent),
                        center = Offset(w * 0.78f, h * 0.72f),
                        radius = w * 0.76f,
                    ),
                    radius = w * 0.76f,
                    center = Offset(w * 0.78f, h * 0.72f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.34f), Color.Transparent),
                        center = Offset(w * 0.68f, h * 0.22f),
                        radius = w * 0.52f,
                    ),
                    radius = w * 0.52f,
                    center = Offset(w * 0.68f, h * 0.22f),
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.14f),
                            Color.Black.copy(alpha = 0.30f),
                            Color.Black.copy(alpha = 0.62f),
                        ),
                    ),
                )
            }
        }

        // Layer 2: 60-Tick Horological Bezel + Outer Playback Progress Arc
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = size.minDimension
            val center = Offset(size.width / 2f, size.height / 2f)
            val tickOuterR = minDim * 0.472f
            for (i in 0 until 60) {
                val isHour = i % 5 == 0
                val angleRad = (i * 6.0 - 90.0) * PI / 180.0
                val innerR = tickOuterR - if (isHour) 6.5.dp.toPx() else 3.2.dp.toPx()
                val sx = center.x + (cos(angleRad) * innerR).toFloat()
                val sy = center.y + (sin(angleRad) * innerR).toFloat()
                val ex = center.x + (cos(angleRad) * tickOuterR).toFloat()
                val ey = center.y + (sin(angleRad) * tickOuterR).toFloat()
                drawLine(
                    color = Color.White.copy(alpha = if (isHour) 0.46f else 0.16f),
                    start = Offset(sx, sy),
                    end = Offset(ex, ey),
                    strokeWidth = if (isHour) 1.6.dp.toPx() else 0.9.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // Outer playback progress track + glowing progress arc
            val arcInset = 4.dp.toPx()
            val arcSize = Size(size.width - arcInset * 2f, size.height - arcInset * 2f)
            val topLeft = Offset(arcInset, arcInset)
            drawArc(
                color = Color.White.copy(alpha = 0.12f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
            )
            if (clampedProgress > 0.002f) {
                val sweep = 360f * clampedProgress
                drawArc(
                    color = accent.copy(alpha = 0.92f),
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
                )
                val headAngleRad = (sweep - 90.0) * PI / 180.0
                val arcRadius = arcSize.minDimension / 2f
                val headX = center.x + (cos(headAngleRad) * arcRadius).toFloat()
                val headY = center.y + (sin(headAngleRad) * arcRadius).toFloat()
                drawCircle(
                    color = Color.White,
                    radius = 2.6.dp.toPx(),
                    center = Offset(headX, headY),
                )
            }
        }

        // Layer 3: Dial Face Content
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // Top date & playback indicator capsule
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (isPlaying) accent else Color.White.copy(alpha = 0.4f)),
                )
                Text(
                    text = dateText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.6.sp,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                )
            }

            Spacer(Modifier.height(2.dp))

            // Hero Timepiece
            Text(
                text = clockText,
                fontSize = 44.sp,
                lineHeight = 46.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-1.5).sp,
                color = Color.White,
                maxLines = 1,
            )

            Spacer(Modifier.height(8.dp))

            // Frosted Glass Now-Playing Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.13f))
                    .border(
                        width = 0.6.dp,
                        color = Color.White.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                if (miniCover != null) {
                    Image(
                        bitmap = miniCover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .border(0.6.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.28f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title.ifBlank { "云腕音乐" },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (artist.isNotBlank()) {
                        Text(
                            text = artist,
                            fontSize = 9.5.sp,
                            color = Color.White.copy(alpha = 0.68f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.86f),
                    modifier = Modifier.size(15.dp),
                )
            }

            Spacer(Modifier.height(6.dp))

            // Active lyric line or subtle gesture hint
            Text(
                text = when {
                    activeLyricLine.isNotBlank() -> activeLyricLine
                    blindGestures -> "单击暂停 · 滑动切歌 · 双击退出"
                    else -> "双击屏幕退出表盘"
                },
                fontSize = 10.sp,
                color = Color.White.copy(alpha = if (activeLyricLine.isNotBlank()) 0.80f else 0.48f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(0.86f),
            )
        }
    }
}
