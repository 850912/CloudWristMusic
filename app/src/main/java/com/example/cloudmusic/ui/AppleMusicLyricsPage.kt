package com.cloudwrist.music.ui

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.layout.onSizeChanged
import kotlin.math.roundToInt
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.cloudwrist.music.data.LyricLine
import com.cloudwrist.music.data.LyricTimeline
import com.cloudwrist.music.data.LyricsResult
import com.cloudwrist.music.data.LyricsSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@Immutable
internal class LyricBlurCache(
    val enabled: Boolean,
    private val tierLevels: FloatArray,
    private val quantizedEffects: Array<RenderEffect?>,
) {
    fun targetLevel(absDistance: Int): Float {
        if (!enabled) return 0f
        return tierLevels[absDistance.coerceIn(0, tierLevels.lastIndex)]
    }

    fun resolve(level: Float): RenderEffect? {
        if (!enabled || quantizedEffects.size <= 1) return null
        val clamped = level.coerceIn(0f, 1f)
        if (clamped < 0.015f) return null
        val maxIdx = quantizedEffects.lastIndex
        val idx = (clamped * maxIdx + 0.5f).toInt().coerceIn(1, maxIdx)
        return quantizedEffects[idx]
    }
}

/**
 * Low-latency phase-locked monotonic lyric clock:
 * - Tighter snap threshold and smooth PLL convergence eliminate seek/resume lag.
 * - Strictly monotonic during continuous playback so Media3/Bluetooth buffer jitter never bounces backward.
 */
internal class LyricClockAnchor(
    initialMs: Long,
    private val wallClockNs: () -> Long = { SystemClock.elapsedRealtimeNanos() },
) {
    private var clockMs: Double = initialMs.coerceAtLeast(0L).toDouble()
    private var lastWallNs: Long = wallClockNs()
    private var lastSampledMs: Long = initialMs.coerceAtLeast(0L)
    private var residualDriftMs: Double = 0.0

    fun reset(ms: Long) {
        val safe = ms.coerceAtLeast(0L)
        clockMs = safe.toDouble()
        lastWallNs = wallClockNs()
        lastSampledMs = safe
        residualDriftMs = 0.0
    }

    /**
     * Smooth PLL phase sync: absorbs routine Media3/Bluetooth position jitter via gentle playback
     * rate slewing (±7%) instead of jumping [clockMs], preventing word-sweep stutter.
     * Returns true if a large seek/jump occurred that warrants an immediate UI clock push.
     */
    fun sync(reportedMs: Long, playing: Boolean): Boolean {
        val safeReported = reportedMs.coerceAtLeast(0L)
        val nowNs = wallClockNs()
        advanceLocked(playing, nowNs)
        val drift = safeReported.toDouble() - clockMs
        if (!playing || drift > 850.0 || drift < -950.0) {
            clockMs = safeReported.toDouble()
            lastSampledMs = safeReported
            residualDriftMs = 0.0
            return true
        }
        // Store residual drift for smooth rate slewing in sample() without snapping clockMs
        residualDriftMs = drift
        return false
    }

    private fun advanceLocked(playing: Boolean, nowNs: Long) {
        val dtMs = ((nowNs - lastWallNs) / 1_000_000.0).coerceIn(0.0, 250.0)
        lastWallNs = nowNs
        if (!playing || dtMs <= 0.0) return
        // Gentle ±7% slew rate smoothly converges Media3 poll drift over ~350-500ms
        val rate = (1.0 + residualDriftMs * 0.0022).coerceIn(0.93, 1.07)
        val step = dtMs * rate
        clockMs += step
        val correction = step - dtMs
        residualDriftMs = if ((residualDriftMs > 0.0 && correction >= residualDriftMs) ||
            (residualDriftMs < 0.0 && correction <= residualDriftMs)
        ) {
            0.0
        } else {
            residualDriftMs - correction
        }
    }

    fun sample(playing: Boolean): Long {
        advanceLocked(playing, wallClockNs())
        val raw = clockMs.toLong().coerceAtLeast(0L)
        val result = if (playing) maxOf(raw, lastSampledMs) else raw
        lastSampledMs = result
        return result
    }
}

@Composable
internal fun rememberLyricBlurCache(enabled: Boolean, radius: Int, strength: Int): LyricBlurCache {
    val density = LocalDensity.current
    val powerSaver = LocalReducedMotion.current
    val isPhone = LocalIsPhone.current
    val isXiaomiWatch = LocalIsXiaomiWatch.current
    return remember(enabled, radius, strength, density, powerSaver, isPhone, isXiaomiWatch) {
        if (!enabled || powerSaver || isXiaomiWatch || radius <= 0 || strength <= 0) {
            LyricBlurCache(
                enabled = false,
                tierLevels = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f),
                quantizedEffects = arrayOf(null),
            )
        } else {
            with(density) {
                // Strictly monotonic density-independent dp curve quantized into 40 quadratic steps:
                // quadratic spacing gives sub-pixel precision near 0px so entering/leaving the active line
                // fades seamlessly without snapping even at 100% blur strength.
                val factor = ((radius / 6f) * (strength / 60f)).coerceIn(0.30f, 2.60f)
                val tierDp = if (isPhone) {
                    floatArrayOf(0f, 2.6f, 5.0f, 7.8f, 10.8f, 14.0f)
                } else {
                    floatArrayOf(0f, 0.9f, 1.8f, 2.8f, 3.7f, 4.5f)
                }
                val maxDp = tierDp.last()
                val maxPx = (maxDp * factor).dp.toPx().coerceAtLeast(1.6f)
                val tierLevels = FloatArray(tierDp.size) { i ->
                    if (i == 0) 0f else sqrt((tierDp[i] / maxDp).coerceIn(0f, 1f))
                }
                val stepCount = 40
                val effects = Array<RenderEffect?>(stepCount + 1) { i ->
                    if (i == 0) {
                        null
                    } else {
                        val u = i.toFloat() / stepCount.toFloat()
                        val px = (maxPx * u * u).coerceAtLeast(0.5f)
                        BlurEffect(px, px, TileMode.Decal)
                    }
                }
                LyricBlurCache(
                    enabled = true,
                    tierLevels = tierLevels,
                    quantizedEffects = effects,
                )
            }
        }
    }
}

/**
 * AMLL (Apple Music-like Lyrics) inspired Wear OS lyrics page:
 * - Native AMLL TTML support: word-by-word syllables, duets (`ttm:agent="v2"`),
 *   background vocals (`ttm:role="x-bg"`), translations, and exact interlude gaps.
 * - Physics-based spring focal scrolling anchored at 42% viewport height (widest band on round watches).
 * - Draw-phase AMLL syllable float + sustained-note luminous halo with zero per-frame Compose recomposition.
 */

internal data class LyricLoopRange(
    val startIndex: Int,
    val endIndex: Int,
) {
    val isSingleLine: Boolean get() = startIndex == endIndex
    val lineCount: Int get() = (endIndex - startIndex + 1).coerceAtLeast(1)
    operator fun contains(index: Int): Boolean = index in startIndex..endIndex
}

internal fun computeLyricLoopBoundsMs(
    lines: List<LyricLine>,
    startIndex: Int,
    endIndex: Int,
    trackDurationMs: Long,
): Pair<Long, Long>? {
    if (lines.isEmpty()) return null
    val safeStart = startIndex.coerceIn(0, lines.lastIndex)
    val safeEnd = endIndex.coerceIn(safeStart, lines.lastIndex)
    val startLine = lines[safeStart]
    val endLine = lines[safeEnd]
    if (startLine.timeMs < 0L || endLine.timeMs < 0L) return null
    val startMs = startLine.timeMs.coerceAtLeast(0L)
    val nextLineMs = lines.getOrNull(safeEnd + 1)?.timeMs?.takeIf { it > endLine.timeMs }
    val explicitEndMs = endLine.endTimeMs.takeIf { it > endLine.timeMs }
        ?: endLine.words.lastOrNull()?.let { it.startMs + it.durationMs }?.takeIf { it > endLine.timeMs }
    val fallbackEnd = if (trackDurationMs > endLine.timeMs + 600L) {
        minOf(trackDurationMs - 200L, endLine.timeMs + 5_000L)
    } else {
        endLine.timeMs + 4_000L
    }
    val endMs = (nextLineMs ?: explicitEndMs ?: fallbackEnd).coerceAtLeast(startMs + 800L)
    return startMs to endMs
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AppleLyricsPage(
    title: String,
    artist: String,
    artwork: Bitmap?,
    result: LyricsResult?,
    loading: Boolean,
    position: State<Long>,
    duration: Long = 0L,
    playing: Boolean,
    fontSize: Int,
    blurLyrics: Boolean,
    radius: Int,
    strength: Int,
    centered: Boolean,
    simplifyTraditional: Boolean = true,
    lyricOffset: Int,
    seek: (Long) -> Unit,
    visible: Boolean = true,
    onRetry: () -> Unit = {},
    onTogglePlay: (() -> Unit)? = null,
    immersive: Boolean = false,
    onImmersiveChange: (Boolean) -> Unit = {},
    onAdjustLyricOffset: ((Int) -> Unit)? = null,
    onToggleTranslation: (() -> Unit)? = null,
    onToggleRomanization: (() -> Unit)? = null,
    onSelectLyricAnimStyle: ((LyricAnimationStyle) -> Unit)? = null,
) {
    val haptics = rememberWatchHaptics()
    var rotaryTickAccum by remember { mutableFloatStateOf(0f) }
    val isPhoneForBars = LocalIsPhone.current
    val hostView = LocalView.current
    DisposableEffect(isPhoneForBars, visible, immersive, hostView) {
        val window = generateSequence(hostView.context) { ctx ->
            (ctx as? android.content.ContextWrapper)?.baseContext
        }.filterIsInstance<android.app.Activity>().firstOrNull()?.window
        val controller = if (window != null) WindowCompat.getInsetsController(window, hostView) else null
        val shouldHideStatusBar = isPhoneForBars && visible && immersive
        if (controller != null) {
            if (shouldHideStatusBar) {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.statusBars())
            } else {
                controller.show(WindowInsetsCompat.Type.statusBars())
            }
        }
        onDispose {
            if (shouldHideStatusBar) {
                controller?.show(WindowInsetsCompat.Type.statusBars())
            }
        }
    }
    val customization = LocalUiCustomization.current
    val preferWordSynced = customization.preferWordSyncedLyrics
    val songKey = remember(title, artist) { "$title|$artist" }
    val trackKey = songKey

    val lines = remember(result, simplifyTraditional, preferWordSynced, title, artist) {
        val raw = result?.let {
            LyricTimeline.parse(it, preferWordSynced = preferWordSynced, songTitle = title, songArtist = artist).ifEmpty {
                LyricTimeline.stripLeadingMetadata(
                    it.text.lines().map(LyricTimeline::plainText).filter(String::isNotBlank).map { text -> LyricLine(-1, text) },
                    songTitle = title,
                    songArtist = artist,
                )
            }
        }.orEmpty()
        if (simplifyTraditional) LyricTimeline.simplifyForDisplay(raw) else raw
    }

    val synced = remember(lines) { lines.any { it.timeMs >= 0 } }
    val hasRealWordTimings = remember(lines) {
        lines.any { it.words.isNotEmpty() && it.words.joinToString("") { w -> w.text } == it.text }
    }
    val reduced = LocalReducedMotion.current
    val animationsOff = reduced || customization.animationMode == AnimationMode.OFF
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()

    val anchor = remember(trackKey) {
        LyricClockAnchor(LyricTimeline.effectiveLyricPosition(position.value, lyricOffset, playing))
    }
    // Dual-clock decoupling: drawClockState drives 60/120fps GPU DrawScope sweep (0 composition work),
    // while lyricClockState updates at ~13Hz for line-index & interlude derivedStateOf (eliminating 60fps main-thread scans!)
    val drawClockState = remember(trackKey) {
        mutableLongStateOf(LyricTimeline.effectiveLyricPosition(position.value, lyricOffset, playing))
    }
    val lyricClockState = remember(trackKey) {
        mutableLongStateOf(LyricTimeline.effectiveLyricPosition(position.value, lyricOffset, playing))
    }
    val clockProvider = remember(drawClockState) { { drawClockState.longValue } }

    LaunchedEffect(trackKey, lyricOffset) {
        val effective = LyricTimeline.effectiveLyricPosition(position.value, lyricOffset, playing)
        anchor.reset(effective)
        drawClockState.longValue = effective
        lyricClockState.longValue = effective
    }

    LaunchedEffect(visible, playing) {
        val effective = LyricTimeline.effectiveLyricPosition(position.value, lyricOffset, playing)
        if (visible) {
            if (!playing) {
                anchor.reset(effective)
                drawClockState.longValue = effective
                lyricClockState.longValue = effective
            } else if (anchor.sync(effective, true)) {
                val sampled = anchor.sample(true)
                drawClockState.longValue = sampled
                lyricClockState.longValue = sampled
            }
        }
    }

    LaunchedEffect(position, trackKey, lyricOffset, playing) {
        snapshotFlow { position.value }.collect { reported ->
            val effective = LyricTimeline.effectiveLyricPosition(reported, lyricOffset, playing)
            val jumped = anchor.sync(effective, playing)
            if (!playing || jumped) {
                val sampled = anchor.sample(playing)
                drawClockState.longValue = sampled
                lyricClockState.longValue = sampled
            }
        }
    }

    // Single atomic derivedStateOf keyed on (lines, synced, lyricClockState, playing) so there is NEVER
    // a stale delegate capture when `playing` flips false -> true, with monotonic 550ms hysteresis on
    // both primary active index and scrollAnchor so ExoPlayer sync jitter never bounces lines backward.
    val stableActiveRef = remember(trackKey) { intArrayOf(-1, -1) }
    val activePair by remember(lines, synced, lyricClockState, playing) {
        derivedStateOf {
            if (!synced) {
                stableActiveRef[0] = -1
                stableActiveRef[1] = -1
                return@derivedStateOf LyricTimeline.packPair(-1, -1)
            }
            val pos = lyricClockState.longValue
            if (!playing && pos <= 0L) {
                stableActiveRef[0] = -1
                stableActiveRef[1] = -1
                return@derivedStateOf LyricTimeline.packPair(-1, -1)
            }
            val rawIdx = LyricTimeline.activeIndex(lines, pos)
            val prevIdx = stableActiveRef[0]
            val resolvedPrimary = if (
                playing &&
                prevIdx in lines.indices &&
                rawIdx == prevIdx - 1 &&
                pos >= lines[prevIdx].timeMs - 550L
            ) {
                prevIdx
            } else {
                rawIdx
            }
            stableActiveRef[0] = resolvedPrimary
            if (resolvedPrimary !in lines.indices) {
                stableActiveRef[1] = -1
                return@derivedStateOf LyricTimeline.packPair(-1, -1)
            }
            val packed = LyricTimeline.activePairPacked(lines, pos, resolvedPrimary)
            val rawAnchor = LyricTimeline.unpackAnchor(packed)
            val rawCo = LyricTimeline.unpackCoActive(packed)
            val prevAnchor = stableActiveRef[1]
            val resolvedAnchor = if (
                playing &&
                prevAnchor in lines.indices &&
                rawAnchor == prevAnchor - 1 &&
                pos >= lines[prevAnchor].timeMs - 550L
            ) {
                prevAnchor
            } else {
                rawAnchor
            }
            stableActiveRef[1] = resolvedAnchor
            val finalCo = if (rawCo == resolvedAnchor) -1 else rawCo
            LyricTimeline.packPair(resolvedAnchor, finalCo)
        }
    }
    val scrollActive = LyricTimeline.unpackAnchor(activePair)
    val coActive = LyricTimeline.unpackCoActive(activePair)
    val active = if (coActive > scrollActive) coActive else scrollActive
    val hasDuet = remember(lines) { lines.any { it.isDuet } }
    val activeHasWords = remember(lines, scrollActive, coActive, hasRealWordTimings, customization.wordHighlight, reduced) {
        hasRealWordTimings &&
            customization.wordHighlight &&
            !reduced &&
            ((scrollActive in lines.indices && lines[scrollActive].words.isNotEmpty()) ||
                (coActive in lines.indices && lines[coActive].words.isNotEmpty()))
    }

    // Use exact AMLL TTML endTimeMs when present for accurate interlude dot placement
    val interludeGaps = remember(lines, synced) {
        if (!synced) emptyMap()
        else buildMap<Int, Pair<Long, Long>> {
            for (i in 0 until lines.lastIndex) {
                val cur = lines[i]
                if (cur.isBg) continue
                val nextMs = lines[i + 1].timeMs
                val endMs = cur.endTimeMs.takeIf { it > cur.timeMs }
                    ?: cur.words.lastOrNull()?.let { it.startMs + it.durationMs }
                    ?: (cur.timeMs + 3_500L)
                if (nextMs - endMs >= 4_200L) {
                    put(i, (endMs + 220L) to (nextMs - 200L))
                }
            }
        }
    }

    val hasIntroGap = remember(lines, synced) {
        synced && lines.isNotEmpty() && lines.first().timeMs > 2_200L
    }
    val introEndMs = remember(lines, hasIntroGap) {
        if (hasIntroGap) lines.first().timeMs.coerceAtLeast(1L) else 1L
    }
    val showIntroDots by remember(hasIntroGap, active, introEndMs, lyricClockState) {
        derivedStateOf {
            if (!hasIntroGap) return@derivedStateOf false
            active < 0 && lyricClockState.longValue < introEndMs - 120L
        }
    }
    val showActiveInterlude by remember(interludeGaps, active, lyricClockState) {
        derivedStateOf {
            val range = interludeGaps[active] ?: return@derivedStateOf false
            lyricClockState.longValue in range.first..range.second
        }
    }

    val isWatchPolling = !LocalIsPhone.current
    val continuousWordSync = hasRealWordTimings && customization.wordHighlight && !reduced
    val needsHighRefreshState = rememberUpdatedState(continuousWordSync || activeHasWords || showIntroDots || showActiveInterlude)
    KeepScreenOn(enabled = visible && playing && lines.isNotEmpty() && customization.keepLyricsScreenOn && !reduced)

    // VSync-locked frame pacing via withFrameNanos eliminates 35fps judder on 60/120Hz displays!
    LaunchedEffect(visible, playing, trackKey, lifecycleState) {
        if (visible && playing && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) {
            while (true) {
                if (!reduced && needsHighRefreshState.value) {
                    withFrameNanos {
                        val sampled = anchor.sample(true)
                        drawClockState.longValue = sampled
                        if (abs(sampled - lyricClockState.longValue) >= 24L) {
                            lyricClockState.longValue = sampled
                        }
                    }
                } else {
                    delay(if (reduced) 240 else if (isWatchPolling) 80 else 60)
                    val sampled = anchor.sample(true)
                    drawClockState.longValue = sampled
                    lyricClockState.longValue = sampled
                }
            }
        }
    }

    val blurCache = rememberLyricBlurCache(blurLyrics, radius, strength)
    val state = rememberLazyListState()
    val virtualScrollPx = remember(trackKey) { mutableFloatStateOf(0f) }
    val targetVirtualScrollPx = remember(trackKey) { mutableFloatStateOf(0f) }
    val lyricPaceFactor = remember(trackKey) { mutableFloatStateOf(1f) }
    var lastAutoSwitchMs by remember(trackKey) { mutableLongStateOf(0L) }
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val dragged by state.interactionSource.collectIsDraggedAsState()
    val userTouchingRef = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    var following by remember(trackKey) { mutableStateOf(true) }
    var lastManualBrowseMs by remember { mutableLongStateOf(0L) }
    var viewportHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val isPhone = LocalIsPhone.current
    val focalFraction = if (isPhone) 0.27f else 0.42f
    var loopRange by remember(trackKey) { mutableStateOf<LyricLoopRange?>(null) }
    var lastLoopSeekUptimeMs by remember(trackKey) { mutableLongStateOf(0L) }

    // Push active line to Phone floating desktop lyrics overlay
    LaunchedEffect(isPhone, active, lines, title, customization.showTranslation, customization.showRomanization) {
        if (!isPhone) return@LaunchedEffect
        val cur = lines.getOrNull(active)
        val mainText = cur?.text.orEmpty()
        val subText = when {
            cur == null -> ""
            customization.showTranslation && cur.translation.isNotBlank() -> cur.translation
            customization.showRomanization && cur.romanization.isNotBlank() -> cur.romanization
            else -> ""
        }
        DesktopLyricsOverlay.updateLine(mainText, subText)
    }

    // Monitor A-B / single-line repeat bounds and loop smoothly without extra timers
    LaunchedEffect(loopRange, playing, trackKey, lines, duration) {
        val activeLoop = loopRange ?: return@LaunchedEffect
        val bounds = computeLyricLoopBoundsMs(lines, activeLoop.startIndex, activeLoop.endIndex, duration) ?: return@LaunchedEffect
        val (loopStartMs, loopEndMs) = bounds
        snapshotFlow { position.value }.collect { reported ->
            if (playing && reported >= loopEndMs - 140L) {
                val now = SystemClock.uptimeMillis()
                if (now - lastLoopSeekUptimeMs >= 450L) {
                    lastLoopSeekUptimeMs = now
                    val target = (loopStartMs + lyricOffset).coerceAtLeast(0L)
                    anchor.reset(target)
                    drawClockState.longValue = target
                    lyricClockState.longValue = target
                    seek(loopStartMs)
                }
            }
        }
    }
    val topPadding = with(density) { (viewportHeight * focalFraction).toDp() }
    val bottomPadding = with(density) { (viewportHeight * if (isPhone) 0.64f else 0.50f).toDp() }

    LaunchedEffect(visible, lines.isNotEmpty()) {
        if (visible && lines.isNotEmpty()) {
            withFrameNanos { }
            runCatching { focus.requestFocus() }
        }
    }
    LaunchedEffect(dragged) {
        if (dragged) {
            following = false
            lastManualBrowseMs = SystemClock.uptimeMillis()
        }
    }
    LaunchedEffect(following, dragged, lastManualBrowseMs, synced, playing) {
        if (!following && !dragged && synced && playing) {
            delay(4_000)
            following = true
        }
    }

    LaunchedEffect(trackKey) {
        following = true
        if (state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0) {
            state.scrollToItem(0)
        }
    }

    // AMLL physics spring auto-scroll anchored smoothly without twitching on line transitions
    LaunchedEffect(
        visible,
        trackKey,
        scrollActive,
        following,
        lines,
        fontSize,
        viewportHeight,
        centered,
        customization.lyricSpacing,
        customization.showTranslation,
        animationsOff,
        hasIntroGap,
    ) {
        if (visible && following && !userTouchingRef.get() && lines.isNotEmpty() && viewportHeight > 0) {
            val itemOffset = if (hasIntroGap) 1 else 0
            val listIndex = if (hasIntroGap && scrollActive < 0) 0 else (scrollActive.coerceAtLeast(0) + itemOffset)
            val visibleItem = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == listIndex }
            if (visibleItem == null) {
                state.scrollToItem(listIndex, -(viewportHeight * (focalFraction - 0.06f)).toInt())
            }
            val item = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == listIndex }
                ?: snapshotFlow { state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == listIndex } }.first { it != null }
            if (item != null) {
                val viewportStart = state.layoutInfo.viewportStartOffset
                val viewportEnd = state.layoutInfo.viewportEndOffset
                val focalY = viewportStart + (viewportEnd - viewportStart) * focalFraction
                val itemCenter = item.offset + item.size / 2f
                val delta = itemCenter - focalY
                if (abs(delta) > 1.5f) {
                    // AMLL-inspired adaptive pace: normal/slow lyrics glide luxuriously;
                    // rapid lyric switches (< 1000ms interval) smoothly tighten spring & compress stagger
                    val nowSwitchMs = SystemClock.uptimeMillis()
                    val intervalMs = if (lastAutoSwitchMs > 0L) (nowSwitchMs - lastAutoSwitchMs).coerceIn(180L, 1800L) else 1400L
                    lastAutoSwitchMs = nowSwitchMs
                    val pace = if (intervalMs >= 1050L) {
                        1.0f
                    } else {
                        val fastFrac = ((1050L - intervalMs) / (1050f - 180f)).coerceIn(0f, 1f)
                        1.0f + fastFrac * fastFrac * 0.95f
                    }
                    lyricPaceFactor.floatValue = pace

                    val animStyle = customization.lyricAnimationStyle
                    val softScale = if (customization.animationMode == AnimationMode.SOFT) 0.85f else 1.0f
                    val speedScale = (customization.lyricSpringSpeed / 100f).coerceIn(0.5f, 2.2f)
                    val scrollStiff = (animStyle.scrollStiffness * pace * softScale * speedScale * speedScale).coerceIn(35f, 540f)
                    val scrollDamp = if (isPhone) animStyle.scrollDamping.coerceAtLeast(0.88f) else maxOf(animStyle.scrollDamping, 1.0f)
                    val animation: FiniteAnimationSpec<Float> = if (animationsOff) {
                        snap()
                    } else {
                        spring(
                            dampingRatio = scrollDamp,
                            stiffness = scrollStiff,
                        )
                    }
                    targetVirtualScrollPx.floatValue = virtualScrollPx.floatValue + delta
                    try {
                        state.scroll {
                            var prev = 0f
                            var carry = 0f
                            androidx.compose.animation.core.animate(
                                initialValue = 0f,
                                targetValue = delta,
                                animationSpec = animation,
                            ) { value, _ ->
                                val step = (value - prev) + carry
                                prev = value
                                if (abs(step) > 0.01f) {
                                    val consumed = scrollBy(step)
                                    carry = step - consumed
                                    virtualScrollPx.floatValue += consumed
                                }
                            }
                        }
                    } finally {
                        targetVirtualScrollPx.floatValue = virtualScrollPx.floatValue
                    }
                }
            }
        }
    }

    // Cached edge vignette mask (zero per-frame Brush allocation!)
    val edgeFadeModifier = if (customization.edgeFade && !reduced) {
        Modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithCache {
                val maskBrush = Brush.verticalGradient(
                    0.00f to Color.Transparent,
                    0.08f to Color.Black.copy(alpha = 0.45f),
                    0.17f to Color.Black,
                    0.81f to Color.Black,
                    0.92f to Color.Black.copy(alpha = 0.45f),
                    1.00f to Color.Transparent,
                )
                onDrawWithContent {
                    drawContent()
                    drawRect(brush = maskBrush, blendMode = BlendMode.DstIn)
                }
            }
    } else {
        Modifier
    }

    var pureMode by remember { mutableStateOf(false) }
    var largeTextMode by remember { mutableStateOf(false) }
    val widgetCtx = LocalContext.current
    LaunchedEffect(scrollActive, lines) {
        val activeLine = lines.getOrNull(scrollActive)?.text.orEmpty()
        if (activeLine.isNotBlank()) {
            com.cloudwrist.music.playback.WidgetStateStore.saveCurrentLyricAndNotify(widgetCtx, activeLine)
        }
    }
    val baseEffectiveFontSize = if (isPhone) (fontSize + 11).coerceIn(24, 36) else fontSize
    val effectiveFontSize = if (largeTextMode) {
        (baseEffectiveFontSize + if (isPhone) 6 else 5).coerceAtMost(if (isPhone) 44 else 28)
    } else {
        baseEffectiveFontSize
    }
    var lastInteractionMs by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    val currentOnImmersiveChange by rememberUpdatedState(onImmersiveChange)

    // Phone-only Lyrics Immersive Mode: hide top bar & Dock after 4.5s of inactivity while playing
    // Note: Keep BoxWithConstraints height CONSTANT so viewportHeight never resizes or twitches LazyColumn!
    LaunchedEffect(isPhone, visible, playing, lines.isNotEmpty(), dragged, lastInteractionMs) {
        if (!isPhone) return@LaunchedEffect
        if (!visible || !playing || lines.isEmpty() || dragged) {
            currentOnImmersiveChange(false)
            return@LaunchedEffect
        }
        delay(4_500L)
        currentOnImmersiveChange(true)
    }
    DisposableEffect(isPhone) {
        onDispose { if (isPhone) currentOnImmersiveChange(false) }
    }

    // Lock status-bar top inset to its max observed value so hiding the status bar in immersive mode
    // NEVER resizes viewportHeight or causes the LazyColumn to jump/twitch.
    val liveStatusTopPx = WindowInsets.statusBars.getTop(density)
    var lockedStatusTopPx by remember { mutableIntStateOf(liveStatusTopPx) }
    if (liveStatusTopPx > lockedStatusTopPx) {
        lockedStatusTopPx = liveStatusTopPx
    }
    val stableStatusTopDp = with(density) { lockedStatusTopPx.toDp() }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .pointerInput(isPhone) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val anyPressed = event.changes.any { it.pressed }
                        userTouchingRef.set(anyPressed)
                        if (isPhone && event.type == PointerEventType.Press) {
                            lastInteractionMs = SystemClock.uptimeMillis()
                            currentOnImmersiveChange(false)
                        }
                    }
                }
            }
            .then(
                if (isPhone) {
                    Modifier
                        .padding(top = stableStatusTopDp)
                        .navigationBarsPadding()
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val horizontalLyricPad = when {
            isPhone && !centered -> 18.dp
            isPhone -> 24.dp
            else -> (maxWidth * 0.11f).coerceIn(20.dp, 28.dp)
        }
        if (lines.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(34.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("正在获取歌词", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Rounded.Lyrics, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(8.dp))
                    Text("暂无歌词", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    title,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!loading) {
                    Spacer(Modifier.height(12.dp))
                    FilledTonalButton(
                        onClick = {
                            haptics.tap()
                            onRetry()
                        },
                        modifier = Modifier.height(38.dp),
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    ) {
                        Icon(Icons.Rounded.Refresh, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("重新获取", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (isPhone) Modifier.widthIn(max = 560.dp) else Modifier)
                    .then(edgeFadeModifier)
                    .onGloballyPositioned { viewportHeight = it.size.height }
                    .onRotaryScrollEvent {
                        val delta = if (it.verticalScrollPixels != 0f) it.verticalScrollPixels else it.horizontalScrollPixels
                        if (delta != 0f) {
                            following = false
                            lastManualBrowseMs = SystemClock.uptimeMillis()
                            rotaryTickAccum += kotlin.math.abs(delta)
                            if (rotaryTickAccum >= 36f) {
                                rotaryTickAccum %= 36f
                                haptics.step()
                            }
                            scope.launch { state.scrollBy(delta) }
                        }
                        true
                    }
                    .focusRequester(focus)
                    .focusable(),
                state = state,
                contentPadding = PaddingValues(
                    start = horizontalLyricPad,
                    end = horizontalLyricPad,
                    top = topPadding,
                    bottom = bottomPadding,
                ),
                verticalArrangement = Arrangement.spacedBy((customization.lyricSpacing + if (isPhone) 18 else 10).dp),
            ) {
                if (hasIntroGap) {
                    item(key = "apple-intro-dots") {
                        AppleInterludeDotsSlot(
                            visible = showIntroDots,
                            animate = playing && !reduced,
                            rangeStartMs = 0L,
                            rangeEndMs = introEndMs,
                            clock = clockProvider,
                            centered = centered,
                        )
                    }
                }
                itemsIndexed(lines, key = { index, line -> "${line.timeMs}:${line.isBg}:$index" }) { index, line ->
                    val isCurrent = index == scrollActive || (coActive >= 0 && index == coActive)
                    val signedDelta = if (scrollActive < 0) index + 1 else index - scrollActive
                    val onSeekLine = remember(line.timeMs, seek, anchor, lyricClockState, lyricOffset) {
                        {
                            haptics.tap()
                            val target = (line.timeMs + lyricOffset).coerceAtLeast(0L)
                            anchor.reset(target)
                            drawClockState.longValue = target
                            lyricClockState.longValue = target
                            seek(line.timeMs)
                            following = true
                        }
                    }
                    val hasInterludeAfter = index in interludeGaps
                    val inLoop = loopRange?.contains(index) == true
                    val onLongPressLine = remember(index, line.timeMs, synced, lines, lyricOffset) {
                        {
                            if (synced && line.timeMs >= 0L) {
                                haptics.tap()
                                val currentLoop = loopRange
                                val nextLoop = when {
                                    currentLoop == null -> LyricLoopRange(index, index)
                                    currentLoop.isSingleLine && currentLoop.startIndex == index -> null
                                    currentLoop.isSingleLine -> LyricLoopRange(
                                        minOf(currentLoop.startIndex, index),
                                        maxOf(currentLoop.startIndex, index),
                                    )
                                    else -> LyricLoopRange(index, index)
                                }
                                loopRange = nextLoop
                                if (nextLoop != null) {
                                    val startMs = lines.getOrNull(nextLoop.startIndex)?.timeMs ?: line.timeMs
                                    val target = (startMs + lyricOffset).coerceAtLeast(0L)
                                    anchor.reset(target)
                                    drawClockState.longValue = target
                                    lyricClockState.longValue = target
                                    seek(startMs)
                                    following = true
                                }
                            }
                        }
                    }
                    Column(Modifier.fillMaxWidth()) {
                        AppleLyricRow(
                            line = line,
                            current = isCurrent,
                            signedDelta = signedDelta,
                            activeWaveKey = scrollActive,
                            virtualScrollPx = virtualScrollPx,
                            targetVirtualScrollPx = targetVirtualScrollPx,
                            paceFactor = lyricPaceFactor,
                            browsing = !following,
                            synced = synced,
                            playing = playing,
                            fontSize = effectiveFontSize,
                            centered = centered,
                            hasDuet = hasDuet,
                            blurCache = blurCache,
                            clock = clockProvider,
                            inLoop = inLoop,
                            seek = onSeekLine,
                            onLongPress = onLongPressLine,
                        )
                        if (hasInterludeAfter) {
                            val gapRange = interludeGaps[index]
                            AppleInterludeDotsSlot(
                                visible = isCurrent && showActiveInterlude,
                                animate = playing && !reduced,
                                rangeStartMs = gapRange?.first ?: 0L,
                                rangeEndMs = gapRange?.second ?: 1L,
                                clock = clockProvider,
                                centered = centered,
                            )
                        }
                    }
                }
            }
        }

        // Phone-only Apple Music compact Now-Playing top bar (auto-hides in immersive mode; zero impact on Wear OS!)
        AnimatedVisibility(
            visible = isPhone && title.isNotBlank() && !immersive && !pureMode,
            enter = fadeIn(tween(220)) + slideInVertically(tween(240, easing = FastOutSlowInEasing)) { -it / 2 },
            exit = fadeOut(tween(220)) + slideOutVertically(tween(260, easing = FastOutSlowInEasing)) { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.28f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (artwork != null) {
                    val coverImg = remember(artwork) { artwork.asImageBitmap() }
                    Image(
                        bitmap = coverImg,
                        contentDescription = title,
                        modifier = Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)),
                        contentScale = ContentScale.Crop,
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (artist.isNotBlank()) {
                        Text(
                            artist,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(if (largeTextMode) MaterialTheme.colorScheme.primary.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.12f))
                        .clickable(role = Role.Button) {
                            haptics.tap()
                            largeTextMode = !largeTextMode
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "大",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (largeTextMode) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.86f),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .clickable(role = Role.Button) {
                            haptics.tap()
                            pureMode = true
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Fullscreen,
                        "纯享模式",
                        Modifier.size(17.dp),
                        tint = Color.White.copy(alpha = 0.86f),
                    )
                }
                if (onTogglePlay != null) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .clickable(role = Role.Button) {
                                haptics.tap()
                                onTogglePlay()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            if (playing) "暂停" else "播放",
                            Modifier.size(22.dp),
                            tint = Color.White,
                        )
                    }
                }
            }
        }

        // AMLL compact frosted track header pill during manual browse (watch-only when phone has persistent top bar)
        AnimatedVisibility(
            visible = !isPhone && !following && lines.isNotEmpty(),
            enter = fadeIn(tween(220)) + slideInVertically(MaterialTheme.motionScheme.fastSpatialSpec()) { -it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(MaterialTheme.motionScheme.fastSpatialSpec()) { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp, start = 28.dp, end = 28.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.Black.copy(alpha = 0.64f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (artwork != null) {
                    val coverImg = remember(artwork) { artwork.asImageBitmap() }
                    Image(
                        bitmap = coverImg,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)),
                        contentScale = ContentScale.Crop,
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Column(Modifier.widthIn(max = 112.dp)) {
                    Text(
                        title,
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitleLine = when {
                        result?.source == LyricsSource.LOCAL && hasRealWordTimings -> "本地 · 逐字"
                        result?.source == LyricsSource.LOCAL -> "本地歌词"
                        hasRealWordTimings && result?.source == LyricsSource.AMLL -> "AMLL 逐字"
                        hasRealWordTimings -> "逐字歌词"
                        else -> artist
                    }
                    if (subtitleLine.isNotBlank()) {
                        Text(
                            subtitleLine,
                            fontSize = 9.sp,
                            lineHeight = 11.sp,
                            color = if (hasRealWordTimings) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.68f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Signature Wear OS + AM touch: razor-thin Monet progress arc hugging the bottom circular bezel
        if (!isPhone && duration > 0L && following && lines.isNotEmpty() && !reduced) {
            val arcColor = MaterialTheme.colorScheme.primary
            Box(
                Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val strokePx = 2.2.dp.toPx()
                        val inset = 4.dp.toPx()
                        val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                        val arcTopLeft = Offset(inset, inset)
                        val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)
                        val trackColor = Color.White.copy(alpha = 0.10f)
                        val activeColor = lerp(Color.White, arcColor, 0.55f).copy(alpha = 0.46f)
                        onDrawBehind {
                            val frac = (clockProvider().toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                            // Bottom 64-degree bezel arc (centered at 90° bottom: 122° -> 58° counterclockwise)
                            drawArc(
                                color = trackColor,
                                startAngle = 58f,
                                sweepAngle = 64f,
                                useCenter = false,
                                topLeft = arcTopLeft,
                                size = arcSize,
                                style = stroke,
                            )
                            if (frac > 0.005f) {
                                drawArc(
                                    color = activeColor,
                                    startAngle = 122f,
                                    sweepAngle = -64f * frac,
                                    useCenter = false,
                                    topLeft = arcTopLeft,
                                    size = arcSize,
                                    style = stroke,
                                )
                            }
                        }
                    },
            )
        }

        // Hidden lyric tuning panel state (accessible via long-press on "回到当前" or PlaybackOptions -> "歌词调校")
        var showLyricTools by remember { mutableStateOf(false) }
        val hasLyricTools = onAdjustLyricOffset != null || onToggleTranslation != null || onToggleRomanization != null

        // Floating bottom bar: active A-B loop cancel pill OR clean single "回到当前" pill (long-press for hidden lyric tuning)
        val activeLoop = loopRange
        AnimatedVisibility(
            visible = activeLoop != null && synced && !showLyricTools,
            enter = fadeIn(tween(180)) +
                scaleIn(if (reduced) snap() else MaterialTheme.motionScheme.fastSpatialSpec(), initialScale = 0.86f),
            exit = fadeOut(tween(160)) +
                scaleOut(if (reduced) snap() else MaterialTheme.motionScheme.fastSpatialSpec(), targetScale = 0.86f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (isPhone) (if (!following) 134.dp else 90.dp) else (if (!following) 54.dp else 12.dp)),
        ) {
            if (activeLoop != null) {
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.94f))
                        .clickable(role = Role.Button) {
                            haptics.tap()
                            loopRange = null
                        }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        Icons.Rounded.RepeatOne,
                        null,
                        Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    Text(
                        if (activeLoop.isSingleLine) "单句循环 · 点此取消" else "A-B 复读 (${activeLoop.lineCount}句) · 取消",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        maxLines = 1,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = pureMode && !showLyricTools,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.TopEnd).padding(top = if (isPhone) 14.dp else 10.dp, end = if (isPhone) 18.dp else 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.Black.copy(alpha = 0.36f))
                    .clickable(role = Role.Button) {
                        haptics.tap()
                        pureMode = false
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(Icons.Rounded.FullscreenExit, "退出纯享", Modifier.size(14.dp), tint = Color.White.copy(alpha = 0.85f))
                Text("退出纯享", fontSize = 10.sp, color = Color.White.copy(alpha = 0.85f))
            }
        }

        val browsedLine by remember(lines, hasIntroGap) {
            derivedStateOf {
                if (following || lines.isEmpty()) return@derivedStateOf null
                val info = state.layoutInfo
                val centerY = (info.viewportStartOffset + info.viewportEndOffset) / 2
                val closest = info.visibleItemsInfo.minByOrNull { item ->
                    kotlin.math.abs((item.offset + item.size / 2) - centerY)
                } ?: return@derivedStateOf null
                val offsetIndex = closest.index - if (hasIntroGap) 1 else 0
                lines.getOrNull(offsetIndex)
            }
        }

        AnimatedVisibility(
            visible = !following && synced && !showLyricTools,
            enter = fadeIn(tween(200)) +
                scaleIn(if (reduced) snap() else MaterialTheme.motionScheme.fastSpatialSpec(), initialScale = 0.84f),
            exit = fadeOut(tween(180)) +
                scaleOut(if (reduced) snap() else MaterialTheme.motionScheme.fastSpatialSpec(), targetScale = 0.84f),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = if (isPhone) 90.dp else 12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val targetBrowse = browsedLine
                if (targetBrowse != null) {
                    val totalSec = (targetBrowse.timeMs / 1000L).coerceAtLeast(0L)
                    val mmss = "%02d:%02d".format(totalSec / 60L, totalSec % 60L)
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.Black.copy(alpha = 0.68f))
                            .clickable(role = Role.Button) {
                                haptics.tap()
                                val target = (targetBrowse.timeMs + lyricOffset).coerceAtLeast(0L)
                                anchor.reset(target)
                                drawClockState.longValue = target
                                lyricClockState.longValue = target
                                seek(targetBrowse.timeMs)
                                following = true
                            }
                            .padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(
                            if (isPhone) "跳至此句 $mmss" else "跳至 $mmss",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f))
                        .combinedClickable(
                            role = Role.Button,
                            onClick = {
                                haptics.tap()
                                following = true
                            },
                            onLongClick = if (hasLyricTools) {
                                {
                                    haptics.tap()
                                    showLyricTools = true
                                }
                            } else null,
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        Icons.Rounded.MyLocation,
                        null,
                        Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        "回到当前",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }

        if (showLyricTools && hasLyricTools) {
            LyricTuningOverlay(
                lyricOffset = lyricOffset,
                onAdjustLyricOffset = onAdjustLyricOffset,
                onToggleTranslation = onToggleTranslation,
                onToggleRomanization = onToggleRomanization,
                onSelectLyricAnimStyle = onSelectLyricAnimStyle,
                onDismiss = { showLyricTools = false },
            )
        }
    }
}

@Composable
internal fun LyricTuningOverlay(
    lyricOffset: Int,
    onAdjustLyricOffset: ((Int) -> Unit)?,
    onToggleTranslation: (() -> Unit)?,
    onToggleRomanization: (() -> Unit)?,
    onSelectLyricAnimStyle: ((LyricAnimationStyle) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val isPhone = LocalIsPhone.current
    val haptics = rememberWatchHaptics()
    val currentCustomization = LocalUiCustomization.current
    BackHandler { onDismiss() }
    val offsetLabel = if (lyricOffset == 0) "原速" else "%+.2fs".format(lyricOffset / 1000f)
    if (isPhone) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.58f))
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .widthIn(max = 380.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(28.dp))
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("歌词调校", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable {
                                haptics.tap()
                                onDismiss()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Close, "关闭", Modifier.size(18.dp), tint = Color.White)
                    }
                }

                if (onAdjustLyricOffset != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("歌词同步微调", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text(
                                offsetLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        // Free-form drag bar (-5.0s ~ +5.0s, 0.05s precision)
                        var trackW by remember { mutableFloatStateOf(1f) }
                        val clampedOff = lyricOffset.coerceIn(-5000, 5000)
                        val frac = ((clampedOff + 5000f) / 10000f).coerceIn(0f, 1f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(32.dp)
                                .onSizeChanged { trackW = it.width.toFloat().coerceAtLeast(1f) }
                                .pointerInput(Unit) {
                                    detectHorizontalDragGestures { change, _ ->
                                        change.consume()
                                        val p = (change.position.x / trackW).coerceIn(0f, 1f)
                                        val ms = (((p * 10000f - 5000f) / 50f).roundToInt() * 50).coerceIn(-5000, 5000)
                                        onAdjustLyricOffset(ms)
                                    }
                                }
                                .pointerInput(Unit) {
                                    detectTapGestures { pos ->
                                        val p = (pos.x / trackW).coerceIn(0f, 1f)
                                        val ms = (((p * 10000f - 5000f) / 50f).roundToInt() * 50).coerceIn(-5000, 5000)
                                        haptics.tap()
                                        onAdjustLyricOffset(ms)
                                    }
                                },
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Color.White.copy(alpha = 0.16f)),
                            )
                            Box(
                                Modifier
                                    .fillMaxWidth(frac)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                            // Center zero tick
                            Box(
                                Modifier
                                    .align(Alignment.Center)
                                    .width(2.dp)
                                    .height(12.dp)
                                    .background(Color.White.copy(alpha = 0.45f)),
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf("-0.5s" to -500, "-0.1s" to -100, "归零" to 0, "+0.1s" to 100, "+0.5s" to 500).forEach { (lbl, delta) ->
                                FilledTonalButton(
                                    onClick = {
                                        haptics.tap()
                                        onAdjustLyricOffset(if (delta == 0) 0 else (lyricOffset + delta).coerceIn(-5000, 5000))
                                    },
                                    modifier = Modifier.weight(1f).height(36.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    contentPadding = PaddingValues(horizontal = 2.dp),
                                ) {
                                    Text(lbl, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                if (onToggleTranslation != null) {
                    ToggleRow(
                        title = "显示翻译",
                        subtitle = if (currentCustomization.showTranslation) "已开启双语译文" else "已关闭译文",
                        checked = currentCustomization.showTranslation,
                        click = { haptics.tap(); onToggleTranslation() },
                    )
                }
                if (onToggleRomanization != null) {
                    ToggleRow(
                        title = "显示音译",
                        subtitle = if (currentCustomization.showRomanization) "已开启罗马音" else "已关闭罗马音",
                        checked = currentCustomization.showRomanization,
                        click = { haptics.tap(); onToggleRomanization() },
                    )
                }
                if (onSelectLyricAnimStyle != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("歌词滚动动效", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text(
                                currentCustomization.lyricAnimationStyle.title,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        val styles = LyricAnimationStyle.entries
                        styles.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                pair.forEach { st ->
                                    val active = currentCustomization.lyricAnimationStyle == st
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.White.copy(alpha = 0.09f))
                                            .clickable {
                                                haptics.tap()
                                                onSelectLyricAnimStyle(st)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 7.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            st.title,
                                            fontSize = 11.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                                Text(
                    "提示：歌词页长按「回到当前」也可快速调出；长按任意歌词行可单句/A-B 区间复读",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 15.sp,
                )
            }
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f)),
        ) {
            WatchList(compact = true) { spec ->
                item { WatchPageHeader("歌词调校", SurfaceTransformation(spec)) }
                if (onAdjustLyricOffset != null) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FilledTonalButton(
                                    onClick = { haptics.tap(); onAdjustLyricOffset((lyricOffset - 100).coerceIn(-5000, 5000)) },
                                    modifier = Modifier.weight(1f).height(36.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                ) {
                                    Text("-0.1s", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                                FilledTonalButton(
                                    onClick = { haptics.tap(); onAdjustLyricOffset(0) },
                                    modifier = Modifier.weight(0.9f).height(36.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                ) {
                                    Text("归零", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                                FilledTonalButton(
                                    onClick = { haptics.tap(); onAdjustLyricOffset((lyricOffset + 100).coerceIn(-5000, 5000)) },
                                    modifier = Modifier.weight(1f).height(36.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                ) {
                                    Text("+0.1s", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FilledTonalButton(
                                    onClick = { haptics.tap(); onAdjustLyricOffset((lyricOffset - 500).coerceIn(-5000, 5000)) },
                                    modifier = Modifier.weight(1f).height(36.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                ) {
                                    Text("减慢 -0.5s", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                                FilledTonalButton(
                                    onClick = { haptics.tap(); onAdjustLyricOffset((lyricOffset + 500).coerceIn(-5000, 5000)) },
                                    modifier = Modifier.weight(1f).height(36.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                ) {
                                    Text("加快 +0.5s", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            }
                        }
                    }
                    item {
                        SurfaceButton(
                            modifier = Modifier.fillMaxWidth(),
                            click = { haptics.tap(); onAdjustLyricOffset(0) },
                        ) {
                            Icon(Icons.Rounded.RestartAlt, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "当前 $offsetLabel · 点此归零",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (onToggleTranslation != null) {
                    item {
                        ToggleRow(
                            title = "显示翻译",
                            subtitle = if (currentCustomization.showTranslation) "已开启双语译文" else "已关闭译文",
                            checked = currentCustomization.showTranslation,
                            click = { haptics.tap(); onToggleTranslation() },
                        )
                    }
                }
                if (onToggleRomanization != null) {
                    item {
                        ToggleRow(
                            title = "显示音译",
                            subtitle = if (currentCustomization.showRomanization) "已开启罗马音" else "已关闭罗马音",
                            checked = currentCustomization.showRomanization,
                            click = { haptics.tap(); onToggleRomanization() },
                        )
                    }
                }
                item {
                    SurfaceButton(
                        modifier = Modifier.fillMaxWidth(),
                        click = { haptics.tap(); onDismiss() },
                    ) {
                        Text("返回", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

/**
 * Constant-height AMLL / Apple Music breathing dot slot:
 * Animates ONLY opacity & scale so LazyColumn layout height NEVER jumps when transitioning to lyrics.
 */
private val AmllLightingEasing = CubicBezierEasing(0.56f, 0.01f, 0.45f, 1f)
private val AmllEnterFadeEasing = CubicBezierEasing(0.59f, 0.02f, 0.07f, 1f)
private val AmllExitPhase1Easing = CubicBezierEasing(0.14f, 0.06f, 0.25f, 1f)
private val AmllExitPhase2Easing = CubicBezierEasing(0.29f, 0.03f, 1f, 0.38f)
private val AmllExitFadeEasing = CubicBezierEasing(0.43f, 0.08f, 0.83f, 0.31f)

private fun amllBreathingProgress(t: Float): Float {
    if (t <= 0f) return 0f
    if (t >= 1f) return 1f
    val angle = 4.0 * PI * t
    val s = sin(angle)
    val c = cos(angle)
    return (t - 0.084 * s + 0.008 * (1.0 - c) + 0.0046 * s * (c - s)).toFloat().coerceIn(0f, 1f)
}

@Composable
private fun AppleInterludeDotsSlot(
    visible: Boolean,
    animate: Boolean,
    rangeStartMs: Long,
    rangeEndMs: Long,
    clock: () -> Long,
    centered: Boolean,
) {
    val reduced = LocalReducedMotion.current
    val visibilityAlpha = animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (reduced) snap() else tween(200, easing = FastOutSlowInEasing),
        label = "dots-alpha",
    )

    val totalMs = (rangeEndMs - rangeStartMs).coerceAtLeast(1L).toFloat()
    val isPhone = LocalIsPhone.current
    val slotH = if (isPhone) 46.dp else 34.dp
    val baseRadiusDp = if (isPhone) 6.2.dp else 4.0.dp
    val dotStepDp = if (isPhone) 24.dp else 15.5.dp

    // Authentic Apple Music / AMLL interlude dots:
    // - All 3 dots ALWAYS share one unified container breathing scale (1.0 -> 1.25 -> 1.0)
    // - Only dot opacity lights up sequentially left-to-right (0.20 -> 0.90) in 3 equal segments
    // - Final 1000ms: unified anticipation swell (750ms) + crisp shrink & fade-out (250ms)
    androidx.compose.foundation.Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(slotH)
            .padding(horizontal = 4.dp),
    ) {
        val outerAlpha = visibilityAlpha.value
        if (outerAlpha <= 0.005f) return@Canvas

        val exitPhase1Ms = 750f
        val exitPhase2Ms = 250f
        val exitTotalMs = exitPhase1Ms + exitPhase2Ms
        val exitFadeMs = 250f
        val dot3TrailingMs = 750f
        val enterFadeMs = 180f
        val dotEnterFadeMs = 750f
        val dotEnterStaggerMs = 80f
        val breatheBasePeriodMs = 6_400f
        val fallbackHoldThresholdMs = 3_000f
        val breatheMaxScale = 1.15f
        val breatheMinScale = 0.40f
        val dotInactiveOpacity = 0.20f
        val dotActiveOpacity = 0.90f

        val elapsedMs = if (animate) (clock() - rangeStartMs).toFloat().coerceIn(0f, totalMs) else 0f
        val bodyMs = (totalMs - exitTotalMs).coerceAtLeast(0f)

        val groupScale: Float
        val groupOpacity: Float
        val f0: Float
        val f1: Float
        val f2: Float

        if (!animate) {
            groupScale = 1f
            groupOpacity = 1f
            f0 = 0.45f
            f1 = 0.45f
            f2 = 0.45f
        } else if (bodyMs < fallbackHoldThresholdMs) {
            val enterOp = AmllEnterFadeEasing.transform((elapsedMs / enterFadeMs).coerceIn(0f, 1f))
            if (elapsedMs >= bodyMs && bodyMs > 0f) {
                val exitElapsed = (elapsedMs - bodyMs).coerceIn(0f, exitTotalMs)
                val fadeT = ((exitElapsed - (exitTotalMs - exitFadeMs)) / exitFadeMs).coerceIn(0f, 1f)
                groupOpacity = enterOp * (1f - AmllExitFadeEasing.transform(fadeT))
                groupScale = if (exitElapsed < exitPhase1Ms) {
                    1f + AmllExitPhase1Easing.transform((exitElapsed / exitPhase1Ms).coerceIn(0f, 1f)) * (breatheMaxScale - 1f)
                } else {
                    val p2 = ((exitElapsed - exitPhase1Ms) / exitPhase2Ms).coerceIn(0f, 1f)
                    breatheMaxScale - AmllExitPhase2Easing.transform(p2) * (breatheMaxScale - breatheMinScale)
                }
            } else {
                groupOpacity = enterOp
                groupScale = 1f
            }
            f0 = 1f
            f1 = 1f
            f2 = 1f
        } else {
            val breatheCycles = kotlin.math.max(1, (bodyMs / breatheBasePeriodMs).toInt())
            val breathePeriodMs = bodyMs / breatheCycles
            val segmentMs = (bodyMs + dot3TrailingMs) / 3f
            val dot3DurationMs = (bodyMs - segmentMs * 2f).coerceAtLeast(1f)
            val dot3Target = (dot3DurationMs / segmentMs).coerceIn(0f, 1f)
            val enterOp = AmllEnterFadeEasing.transform((elapsedMs / enterFadeMs).coerceIn(0f, 1f))

            if (elapsedMs >= bodyMs) {
                val exitElapsed = (elapsedMs - bodyMs).coerceIn(0f, exitTotalMs)
                val fadeT = ((exitElapsed - (exitTotalMs - exitFadeMs)) / exitFadeMs).coerceIn(0f, 1f)
                groupOpacity = enterOp * (1f - AmllExitFadeEasing.transform(fadeT))
                groupScale = if (exitElapsed < exitPhase1Ms) {
                    1f + AmllExitPhase1Easing.transform((exitElapsed / exitPhase1Ms).coerceIn(0f, 1f)) * (breatheMaxScale - 1f)
                } else {
                    val p2 = ((exitElapsed - exitPhase1Ms) / exitPhase2Ms).coerceIn(0f, 1f)
                    breatheMaxScale - AmllExitPhase2Easing.transform(p2) * (breatheMaxScale - breatheMinScale)
                }
                val trailing = (exitElapsed / dot3TrailingMs).coerceIn(0f, 1f)
                f0 = 1f
                f1 = 1f
                f2 = dot3Target + (1f - dot3Target) * trailing
            } else {
                groupOpacity = enterOp
                val cycleT = (elapsedMs % breathePeriodMs) / breathePeriodMs
                val prog = amllBreathingProgress(cycleT)
                groupScale = if (prog <= 0.5f) {
                    1f + (prog / 0.5f) * (breatheMaxScale - 1f)
                } else {
                    breatheMaxScale - ((prog - 0.5f) / 0.5f) * (breatheMaxScale - 1f)
                }
                f0 = AmllLightingEasing.transform((elapsedMs / segmentMs).coerceIn(0f, 1f))
                f1 = if (elapsedMs <= segmentMs) 0f else AmllLightingEasing.transform(((elapsedMs - segmentMs) / segmentMs).coerceIn(0f, 1f))
                f2 = if (elapsedMs <= segmentMs * 2f) 0f else AmllLightingEasing.transform(((elapsedMs - segmentMs * 2f) / dot3DurationMs).coerceIn(0f, 1f)) * dot3Target
            }
        }

        val finalGroupAlpha = (groupOpacity * outerAlpha).coerceIn(0f, 1f)
        if (finalGroupAlpha <= 0.004f) return@Canvas

        // Unified scale across all 3 dots and their inter-dot spacing (matching AMLL container scale)
        val radius = baseRadiusDp.toPx() * groupScale
        val step = dotStepDp.toPx() * groupScale
        val cy = size.height * 0.5f
        val startX = if (centered) {
            size.width * 0.5f - step
        } else {
            baseRadiusDp.toPx() * breatheMaxScale + 6.dp.toPx()
        }

        val fractions = floatArrayOf(f0, f1, f2)
        for (index in 0..2) {
            val enterT = if (animate) {
                ((elapsedMs - index * dotEnterStaggerMs) / dotEnterFadeMs).coerceIn(0f, 1f)
            } else 1f
            val dotEnterAlpha = enterT * enterT
            val dotOp = (dotInactiveOpacity + (dotActiveOpacity - dotInactiveOpacity) * fractions[index].coerceIn(0f, 1f)) * dotEnterAlpha
            val finalAlpha = (dotOp * finalGroupAlpha).coerceIn(0f, 1f)
            if (finalAlpha > 0.004f) {
                drawCircle(
                    color = Color.White.copy(alpha = finalAlpha),
                    radius = radius,
                    center = Offset(startX + index * step, cy),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AppleLyricRow(
    line: LyricLine,
    current: Boolean,
    signedDelta: Int,
    browsing: Boolean,
    synced: Boolean,
    fontSize: Int,
    centered: Boolean,
    blurCache: LyricBlurCache,
    clock: () -> Long,
    playing: Boolean = true,
    activeWaveKey: Int = 0,
    hasDuet: Boolean = false,
    inLoop: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    virtualScrollPx: State<Float> = mutableFloatStateOf(0f),
    targetVirtualScrollPx: State<Float> = mutableFloatStateOf(0f),
    paceFactor: State<Float> = mutableFloatStateOf(1f),
    seek: () -> Unit,
) {
    val customization = LocalUiCustomization.current
    val powerSaver = LocalReducedMotion.current
    val reduced = powerSaver || customization.animationMode == AnimationMode.OFF
    val validWords = remember(line) {
        line.words.isNotEmpty() && line.words.joinToString("") { it.text } == line.text
    }
    val wordSynced = customization.wordHighlight && !reduced && validWords
    val isBg = line.isBg
    val isDuet = line.isDuet

    // AMLL duet alignment (both Phone & Watch): duet songs always separate Singer A (left) vs Singer B (right)
    val textAlign = when {
        hasDuet -> if (isDuet) TextAlign.End else TextAlign.Start
        centered -> TextAlign.Center
        isDuet -> TextAlign.End
        else -> TextAlign.Start
    }
    val pivotX = when {
        hasDuet -> if (isDuet) 1f else 0f
        centered -> 0.5f
        isDuet -> 1f
        else -> 0f
    }
    val isPhoneRow = LocalIsPhone.current
    val duetStartPad = if (hasDuet && isDuet) (if (isPhoneRow) 28.dp else 12.dp) else 0.dp
    val duetEndPad = if (hasDuet && !isDuet) (if (isPhoneRow) 28.dp else 12.dp) else 0.dp

    val bucket = when {
        browsing -> -99
        current -> 0
        signedDelta < 0 -> signedDelta.coerceAtLeast(-3)
        else -> signedDelta.coerceAtMost(5)
    }

    val animStyle = customization.lyricAnimationStyle
    val speedScale = (customization.lyricSpringSpeed / 100f).coerceIn(0.5f, 2.2f)
    val staggerScale = (customization.lyricStaggerScale / 100f).coerceIn(0f, 2.0f)
    val fadeSpeedScale = speedScale.coerceIn(0.70f, 1.80f)
    val transition = updateTransition(bucket, label = "apple-lyric-focus")
    val smoothFadeOutEasing = CubicBezierEasing(0.22f, 0.0f, 0.25f, 1.0f)
    val enterEffectSpec = tween<Float>(if (reduced) 0 else (260f / fadeSpeedScale).toInt().coerceIn(120, 420), easing = FastOutSlowInEasing)
    // Slow AM-style post-sing fade-out scaled with user spring speed so blur/alpha stay in rhythm
    val exitEffectSpec = tween<Float>(if (reduced) 0 else (animStyle.exitFadeMs / fadeSpeedScale).toInt().coerceIn(180, 900), easing = smoothFadeOutEasing)
    val sungExitSpec = tween<Float>(if (reduced) 0 else (animStyle.sungFadeMs / fadeSpeedScale).toInt().coerceIn(160, 820), easing = smoothFadeOutEasing)

    // True C2-continuous AMLL / Apple Music velocity-preserving spring cascade:
    // - Tracks live virtualScrollPx (never overshoots at list boundaries or fights LazyColumn on frame 1).
    // - Rank-0 active/sung rows glide 1:1 with LazyColumn scroll (zero double-spring twitch).
    // - Rank 1..N upcoming rows hold briefly for staggerMs, then spring smoothly into live scroll.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val softScale = if (customization.animationMode == AnimationMode.SOFT) 0.85f else 1.0f
    val rowVirtualPos = remember { mutableFloatStateOf(virtualScrollPx.value) }
    val springState = remember {
        object {
            var pos: Float = virtualScrollPx.value
            var vel: Float = 0f
            var holdPos: Float = virtualScrollPx.value
            var holdUntilNanos: Long = 0L
            var isRankZero: Boolean = true
        }
    }
    val wakeChannel = remember { kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED) }
    val latestDelta = rememberUpdatedState(signedDelta)
    val latestBrowsing = rememberUpdatedState(browsing)
    val latestSoftScale = rememberUpdatedState(softScale)
    val latestSpeedScale = rememberUpdatedState(speedScale)
    val latestStaggerScale = rememberUpdatedState(staggerScale)
    val waveFocusX by animateFloatAsState(
        targetValue = if (!reduced && !browsing && animStyle == LyricAnimationStyle.BETTER_WAVE && current && !centered) {
            with(density) { (if (isDuet) -5f else 5f).dp.toPx() }
        } else 0f,
        animationSpec = spring(dampingRatio = 1.02f, stiffness = (86f * speedScale * speedScale).coerceIn(45f, 360f)),
        label = "better-wave-x",
    )
    LaunchedEffect(browsing, reduced, animStyle) {
        if (browsing || reduced || animStyle == LyricAnimationStyle.MINIMAL_GLIDE) {
            val v = virtualScrollPx.value
            springState.pos = v
            springState.vel = 0f
            springState.holdPos = v
            springState.holdUntilNanos = 0L
            springState.isRankZero = true
            rowVirtualPos.floatValue = v
        }
    }
    // Enqueue stagger cascade when a new auto-scroll begins without resetting in-flight velocity
    LaunchedEffect(targetVirtualScrollPx.value, animStyle, reduced) {
        val target = targetVirtualScrollPx.value
        val live = virtualScrollPx.value
        if (reduced || latestBrowsing.value || animStyle == LyricAnimationStyle.MINIMAL_GLIDE) {
            springState.pos = live
            springState.vel = 0f
            springState.holdPos = live
            springState.holdUntilNanos = 0L
            springState.isRankZero = true
            rowVirtualPos.floatValue = live
            return@LaunchedEffect
        }
        // Post-scroll reconciliation (target == live): wake loop to finish settling without adding stagger
        if (abs(target - live) < 0.5f) {
            wakeChannel.trySend(Unit)
            return@LaunchedEffect
        }
        val delta = latestDelta.value
        if (delta !in -3..6) {
            springState.pos = live
            springState.vel = 0f
            springState.holdPos = live
            springState.holdUntilNanos = 0L
            springState.isRankZero = true
            rowVirtualPos.floatValue = live
            return@LaunchedEffect
        }
        val dir = if (target >= live) 1f else -1f
        val rank = if (dir > 0f) {
            delta.coerceIn(0, 6)
        } else {
            (3 - delta).coerceIn(0, 6)
        }
        val pace = paceFactor.value.coerceIn(1f, 2f)
        val spd = latestSpeedScale.value.coerceAtLeast(0.65f)
        val stg = latestStaggerScale.value
        val effectiveDelayMs = ((rank * animStyle.staggerMs * stg) / (pace * spd)).toLong().coerceIn(0L, 320L)
        if (effectiveDelayMs <= 0L) {
            springState.isRankZero = true
            springState.holdUntilNanos = 0L
        } else {
            springState.isRankZero = false
            val nowNs = System.nanoTime()
            val candidateFireNs = nowNs + effectiveDelayMs * 1_000_000L
            // Keep the EARLIER pending fire time on rapid consecutive switches so rows never freeze
            if (springState.holdUntilNanos == 0L || nowNs >= springState.holdUntilNanos) {
                springState.holdPos = springState.pos
                springState.holdUntilNanos = candidateFireNs
            } else if (candidateFireNs < springState.holdUntilNanos) {
                springState.holdUntilNanos = candidateFireNs
            }
        }
        wakeChannel.trySend(Unit)
    }
    // Frame-driven analytical 2nd-order spring integrator chasing live virtualScrollPx (sleeps at 0% CPU when settled)
    val isPhoneSpring = LocalIsPhone.current
    LaunchedEffect(animStyle, reduced, browsing, isPhoneSpring) {
        if (!isPhoneSpring || reduced || browsing || animStyle == LyricAnimationStyle.MINIMAL_GLIDE) return@LaunchedEffect
        while (true) {
            wakeChannel.receive()
            var lastFrameNs = 0L
            while (true) {
                var settled = false
                withFrameNanos { frameNs ->
                    val live = virtualScrollPx.value
                    val nowNs = System.nanoTime()
                    val holding = springState.holdUntilNanos > 0L && nowNs < springState.holdUntilNanos
                    if (!holding) {
                        springState.holdUntilNanos = 0L
                    }
                    if (lastFrameNs == 0L) {
                        lastFrameNs = frameNs
                        if (springState.isRankZero && !holding && abs(live - springState.pos) < 1.0f && abs(springState.vel) < 4.0f) {
                            springState.pos = live
                            springState.vel = 0f
                            rowVirtualPos.floatValue = live
                        }
                        return@withFrameNanos
                    }
                    val dt = ((frameNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.032f)
                    lastFrameNs = frameNs
                    if (springState.isRankZero && !holding && abs(live - springState.pos) < 1.0f && abs(springState.vel) < 4.0f) {
                        springState.pos = live
                        springState.vel = 0f
                        rowVirtualPos.floatValue = live
                    } else {
                        val tgt = if (holding) springState.holdPos else live
                        val pace = paceFactor.value.coerceIn(1f, 2f)
                        val spd = latestSpeedScale.value
                        val baseK = animStyle.stiffness * pace * latestSoftScale.value * spd * spd
                        val k = (if (springState.isRankZero) baseK * 1.4f else baseK).coerceIn(35f, 640f)
                        val damp = if (springState.isRankZero) maxOf(animStyle.damping, 1.0f) else animStyle.damping
                        val c = 2f * damp * sqrt(k)
                        val subDt = dt * 0.5f
                        var p = springState.pos
                        var v = springState.vel
                        repeat(2) {
                            val acc = k * (tgt - p) - c * v
                            v += acc * subDt
                            p += v * subDt
                        }
                        springState.pos = p
                        springState.vel = v
                        rowVirtualPos.floatValue = p
                    }
                    val scrollDone = abs(targetVirtualScrollPx.value - live) < 0.5f
                    settled = scrollDone && !holding && abs(live - springState.pos) < 0.25f && abs(springState.vel) < 1.2f
                    if (settled) {
                        springState.pos = live
                        springState.vel = 0f
                        rowVirtualPos.floatValue = live
                    }
                }
                if (settled) break
            }
        }
    }

    val bgDim = if (isBg) 0.78f else 1.0f
    val baseAlpha = transition.animateFloat(
        transitionSpec = {
            if (targetState == 0) enterEffectSpec else exitEffectSpec
        },
        label = "base-alpha",
    ) { state ->
        val raw = when (state) {
            -99 -> 0.82f
            0 -> if (wordSynced) 0.36f else 1.0f
            -1 -> 0.24f
            -2 -> 0.14f
            -3 -> 0.09f
            1 -> 0.44f
            2 -> 0.28f
            3 -> 0.18f
            4 -> 0.13f
            else -> 0.10f
        }
        raw * bgDim
    }
    val sungAlpha = transition.animateFloat(
        transitionSpec = {
            // Instant brisk dim when leaving active line so finished lines NEVER stay bright while moving up!
            if (targetState == 0) enterEffectSpec else sungExitSpec
        },
        label = "sung-alpha",
    ) { state ->
        if (wordSynced && state == 0) (if (isBg) 0.86f else 1.0f) else 0.0f
    }
    val translationAlpha = transition.animateFloat(
        transitionSpec = {
            if (targetState == 0) enterEffectSpec else exitEffectSpec
        },
        label = "trans-alpha",
    ) { state ->
        val raw = when (state) {
            -99 -> 0.62f
            0 -> 0.86f
            -1 -> 0.16f
            -2 -> 0.09f
            1 -> 0.26f
            2 -> 0.15f
            else -> 0.08f
        }
        raw * bgDim
    }
    // Smoothly animated depth-of-field blur level synchronized with baseAlpha enter/exit curves;
    // resolved in the graphicsLayer draw phase via O(1) quantized RenderEffect lookup (zero GC / zero snap).
    val blurLevel = transition.animateFloat(
        transitionSpec = {
            if (targetState == 0) enterEffectSpec else exitEffectSpec
        },
        label = "blur-level",
    ) { state ->
        blurCache.targetLevel(if (state == -99) 0 else abs(state))
    }
    // Strictly uniform 1.00f scale across all states (active, next, next-next, browsing):
    // eliminates any sudden mid-scroll scale twitch/pop; focus is driven cleanly by luminance,
    // word-by-word highlight, and smooth depth-of-field blur clearing.
    val scale = remember { mutableFloatStateOf(1.00f) }

    val isPhoneBlur = LocalIsPhone.current
    val rowFontSize = if (isBg) (fontSize - 3).coerceAtLeast(11) else fontSize
    val duetTint = if (isDuet) Color(0xFFE3ECFF) else Color.White

    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = duetStartPad, end = duetEndPad)
            .then(
                if (inLoop) {
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                } else Modifier
            )
            .heightIn(min = if (isBg) 32.dp else 44.dp)
            .then(
                if (synced) {
                    if (onLongPress != null) {
                        Modifier.combinedClickable(
                            role = Role.Button,
                            onClick = seek,
                            onLongClick = onLongPress,
                        )
                    } else {
                        Modifier.clickable(
                            role = Role.Button,
                            onClick = seek,
                        )
                    }
                } else Modifier
            )
            .padding(
                horizontal = if (isBg) 2.dp else 0.dp,
                vertical = 0.dp,
            ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Auto
                    val maxLagPx = (animStyle.dragDp.coerceAtLeast(32f) * 3.0f).dp.toPx()
                    translationY = if (!isPhoneBlur || browsing || reduced || animStyle == LyricAnimationStyle.MINIMAL_GLIDE) {
                        0f
                    } else {
                        (virtualScrollPx.value - rowVirtualPos.value).coerceIn(-maxLagPx, maxLagPx)
                    }
                    translationX = waveFocusX
                    scaleX = scale.value
                    scaleY = scale.value
                    transformOrigin = TransformOrigin(pivotX, 0.5f)
                    clip = false
                    renderEffect = blurCache.resolve(blurLevel.value)
                }
                .padding(
                    vertical = if (isBg) 5.dp else 9.dp,
                    horizontal = if (isBg) 8.dp else if (isPhoneBlur && !centered) 4.dp else 8.dp,
                ),
        ) {
            AppleLyricText(
                line = line,
                wordSynced = wordSynced,
                playing = playing,
                enableSyllableFx = !reduced && customization.animationMode != AnimationMode.OFF,
                baseAlpha = baseAlpha,
                sungAlpha = sungAlpha,
                fontSize = rowFontSize,
                isBg = isBg,
                textColor = duetTint,
                textAlign = textAlign,
                clock = clock,
            )
            val isPhoneRow = LocalIsPhone.current
            val subWeight = FontWeight((customization.lyricFontWeight.weightValue - 200).coerceIn(400, 700))
            if (customization.showRomanization && line.romanization.isNotBlank() && !isBg) {
                val romanSp = (rowFontSize * if (isPhoneRow) 0.42f else 0.48f).coerceAtLeast(if (isPhoneRow) 10f else 8.5f)
                Text(
                    text = line.romanization,
                    fontSize = romanSp.sp,
                    lineHeight = (romanSp * 1.30f).sp,
                    fontWeight = FontWeight((customization.lyricFontWeight.weightValue - 300).coerceIn(400, 600)),
                    color = duetTint,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (isPhoneRow) 3.dp else 2.dp)
                        .graphicsLayer { alpha = translationAlpha.value * 0.68f },
                    textAlign = textAlign,
                )
            }
            if (customization.showTranslation && line.translation.isNotBlank()) {
                // Apple Music & AMLL proportion: compact, refined sub-line (~0.48x on phone, ~0.56x on watch)
                val transSp = (rowFontSize * if (isPhoneRow) 0.48f else 0.56f).coerceAtLeast(if (isPhoneRow) 11.5f else 9f)
                val transTint = lerp(duetTint, MaterialTheme.colorScheme.primary, 0.12f)
                Text(
                    text = line.translation,
                    fontSize = transSp.sp,
                    lineHeight = (transSp * 1.38f).sp,
                    fontWeight = subWeight,
                    color = transTint,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (isPhoneRow) 3.dp else 2.dp)
                        .graphicsLayer { alpha = translationAlpha.value * 0.72f },
                    textAlign = textAlign,
                )
            }
        }
    }
}

private val AmllEmpBezIn = CubicBezierEasing(0.2f, 0.4f, 0.58f, 1.0f)
private val AmllEmpBezOut = CubicBezierEasing(0.3f, 0.0f, 0.58f, 1.0f)

private fun amllEmpEasing(x: Float): Float {
    val cx = x.coerceIn(0f, 1f)
    return if (cx < 0.5f) {
        AmllEmpBezIn.transform(cx * 2f)
    } else {
        1f - AmllEmpBezOut.transform((cx - 0.5f) * 2f)
    }
}

private data class SoloCharLayout(
    val leftPx: Float,
    val rightPx: Float,
    val layout: TextLayoutResult,
)

private data class LineWordSpan(
    val startMs: Long,
    val endMs: Long,
    val leftPx: Float,
    val rightPx: Float,
    val isLongSyllable: Boolean,
    val isLastInLine: Boolean,
    val soloChars: List<SoloCharLayout> = emptyList(),
)

private data class VisualLineTrack(
    val topPx: Float,
    val bottomPx: Float,
    val lineLeftPx: Float,
    val lineRightPx: Float,
    val spans: List<LineWordSpan>,
)

/**
 * Authentic AMLL (`amll-dev/applemusic-like-lyrics`) liquid karaoke wipe + per-character sustained-note emphasize:
 * - Normal words stay crisp and anchored on their editorial baseline with a silky feathered wipe.
 * - Emphasized long-note words (`LyricTimeline.shouldEmphasizeWord`: CJK >= 1000ms; Latin >= 1000ms & len 2..7)
 *   animate ONLY that word (character-by-character staggered delay, asymmetric double-Bezier easing,
 *   adaptive scale/glow/float, and boosted ending emphasis) without ever shaking or glowing the rest of the line.
 */
@Composable
private fun AppleLyricText(
    line: LyricLine,
    wordSynced: Boolean,
    playing: Boolean,
    enableSyllableFx: Boolean,
    baseAlpha: State<Float>,
    sungAlpha: State<Float>,
    fontSize: Int,
    isBg: Boolean,
    textColor: Color,
    textAlign: TextAlign,
    clock: () -> Long,
) {
    var layout by remember(line, fontSize, textAlign) { mutableStateOf<TextLayoutResult?>(null) }
    val textMeasurer = rememberTextMeasurer()

    val customUi = LocalUiCustomization.current
    val customSpacing = customUi.lyricLetterSpacing
    val letterSpacingSp = if (customSpacing == 0) (-0.15f).sp else (customSpacing / 10f).sp
    val mainWeight = customUi.lyricFontWeight.toFontWeight()
    val bgWeight = FontWeight((customUi.lyricFontWeight.weightValue - 100).coerceIn(400, 800))
    val baseStyle = MaterialTheme.typography.titleLarge.copy(
        fontSize = fontSize.sp,
        lineHeight = (fontSize * 1.24f).sp,
        fontWeight = if (isBg) bgWeight else mainWeight,
        letterSpacing = letterSpacingSp,
    )

    if (!wordSynced) {
        Text(
            text = line.text,
            style = baseStyle,
            color = textColor,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = baseAlpha.value },
            textAlign = textAlign,
        )
        return
    }
    Text(
        text = line.text,
        style = baseStyle,
        color = textColor,
        modifier = Modifier
            .fillMaxWidth()
            .drawWithCache {
                val measured = layout
                val fontSizePx = fontSize.sp.toPx()
                val visualLines = if (wordSynced && measured != null) {
                    val perLineSpans = Array(measured.lineCount) { mutableListOf<LineWordSpan>() }
                    var offset = 0
                    val lastWordIndex = line.words.indexOfLast { it.text.isNotBlank() }.coerceAtLeast(0)
                    for ((wordIdx, word) in line.words.withIndex()) {
                        val start = offset
                        offset += word.text.length
                        val safeEnd = offset.coerceAtMost(line.text.length)
                        if (start >= safeEnd || word.text.isBlank()) continue
                        val wordStartMs = word.startMs
                        val wordDurMs = word.durationMs.coerceAtLeast(1L)
                        val isLast = wordIdx == lastWordIndex
                        val isLong = LyricTimeline.shouldEmphasizeWord(word.text, wordDurMs)
                        val groups = (start until safeEnd).groupBy { measured.getLineForOffset(it) }
                        val totalChars = (safeEnd - start).toFloat().coerceAtLeast(1f)
                        var accChars = 0
                        for ((lineIdx, chars) in groups) {
                            if (lineIdx !in perLineSpans.indices) continue
                            var minL = Float.MAX_VALUE
                            var maxR = -Float.MAX_VALUE
                            val soloList = if (isLong) ArrayList<SoloCharLayout>(chars.size) else emptyList()
                            for (c in chars) {
                                if (line.text[c].isWhitespace()) continue
                                val box = measured.getBoundingBox(c)
                                if (box.right <= box.left + 0.5f) continue
                                if (box.left < minL) minL = box.left
                                if (box.right > maxR) maxR = box.right
                                if (isLong) {
                                    val chLayout = runCatching {
                                        textMeasurer.measure(text = line.text[c].toString(), style = baseStyle, maxLines = 1)
                                    }.getOrNull()
                                    if (chLayout != null) {
                                        (soloList as ArrayList<SoloCharLayout>).add(SoloCharLayout(box.left, box.right, chLayout))
                                    }
                                }
                            }
                            val segStart = wordStartMs + (wordDurMs * (accChars / totalChars)).toLong()
                            accChars += chars.size
                            val segEnd = (wordStartMs + (wordDurMs * (accChars / totalChars)).toLong()).coerceAtLeast(segStart + 1L)
                            if (minL < maxR && minL != Float.MAX_VALUE) {
                                perLineSpans[lineIdx] += LineWordSpan(
                                    startMs = segStart,
                                    endMs = segEnd,
                                    leftPx = minL,
                                    rightPx = maxR,
                                    isLongSyllable = isLong && soloList.isNotEmpty(),
                                    isLastInLine = isLast,
                                    soloChars = soloList,
                                )
                            }
                        }
                    }
                    (0 until measured.lineCount).map { idx ->
                        VisualLineTrack(
                            topPx = measured.getLineTop(idx),
                            bottomPx = measured.getLineBottom(idx),
                            lineLeftPx = measured.getLineLeft(idx),
                            lineRightPx = measured.getLineRight(idx),
                            spans = perLineSpans[idx].sortedWith(compareBy<LineWordSpan> { it.startMs }.thenBy { it.leftPx }),
                        )
                    }
                } else emptyList()

                val featherPx = 20.dp.toPx()
                val fullArgb = textColor.toArgb()
                val highArgb = textColor.copy(alpha = 0.84f).toArgb()
                val lowArgb = textColor.copy(alpha = 0.34f).toArgb()
                val sweepShader = android.graphics.LinearGradient(
                    0f, 0f, 1f, 0f,
                    intArrayOf(fullArgb, highArgb, lowArgb, android.graphics.Color.TRANSPARENT),
                    floatArrayOf(0f, 0.38f, 0.72f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
                val sweepMatrix = android.graphics.Matrix()
                val sweepBrush = ShaderBrush(sweepShader)
                val padPx = 8.dp.toPx()

                fun DrawScope.drawSweptGlyph(
                    clipLeft: Float,
                    clipTop: Float,
                    clipRight: Float,
                    clipBottom: Float,
                    gradStart: Float,
                    gradEnd: Float,
                    sungColor: Color,
                    overlayA: Float,
                    shadow: Shadow = Shadow.None,
                ) {
                    if (clipRight <= clipLeft) return
                    clipRect(clipLeft, clipTop, clipRight, clipBottom) {
                        if (gradStart >= clipRight) {
                            drawText(textLayoutResult = measured!!, color = sungColor, shadow = shadow)
                        } else {
                            val safeW = (gradEnd - gradStart).coerceAtLeast(1f)
                            sweepMatrix.setScale(safeW, 1f)
                            sweepMatrix.postTranslate(gradStart, 0f)
                            sweepShader.setLocalMatrix(sweepMatrix)
                            drawText(textLayoutResult = measured!!, brush = sweepBrush, alpha = overlayA, shadow = shadow)
                        }
                    }
                }

                onDrawWithContent {
                    if (measured != null) {
                        val overlayA = sungAlpha.value
                        val position = if (wordSynced && overlayA > 0.005f) clock() else -1L
                        val canDrawSweep = wordSynced &&
                            overlayA > 0.005f &&
                            visualLines.isNotEmpty() &&
                            (playing || position > 0L)

                        val baseColor = textColor.copy(alpha = baseAlpha.value)

                        fun spanAnimDurationMs(span: LineWordSpan): Long {
                            val base = (span.endMs - span.startMs).coerceAtLeast(1_000L)
                            return if (span.isLastInLine) (base * 1.12f).toLong() else base
                        }

                        // Precompute active long-note spans per visual line so we can exclude them from the unscaled
                        // base pass (eliminating any double-vision ghosting behind scaled characters!).
                        val activeLongsByTrack: List<List<LineWordSpan>> = if (canDrawSweep && enableSyllableFx) {
                            visualLines.map { track ->
                                track.spans.filter { s ->
                                    if (!s.isLongSyllable) return@filter false
                                    val animEnd = s.startMs + spanAnimDurationMs(s)
                                    position in s.startMs..animEnd
                                }
                            }
                        } else emptyList()
                        val hasAnyActiveLong = activeLongsByTrack.any { it.isNotEmpty() }

                        // 1. Steady frosted unsung base text (always Shadow.None; skips active scaled long-note boxes)
                        if (!hasAnyActiveLong) {
                            drawText(
                                textLayoutResult = measured,
                                color = baseColor,
                                shadow = Shadow.None,
                            )
                        } else {
                            for (tIdx in visualLines.indices) {
                                val track = visualLines[tIdx]
                                val tLongs = activeLongsByTrack[tIdx]
                                val tLeft = track.lineLeftPx - 2f
                                val tRight = track.lineRightPx + 4f
                                if (tLongs.isEmpty()) {
                                    clipRect(tLeft, track.topPx - 2f, tRight, track.bottomPx + 2f) {
                                        drawText(textLayoutResult = measured, color = baseColor, shadow = Shadow.None)
                                    }
                                } else {
                                    var bCursor = tLeft
                                    for (ls in tLongs) {
                                        val segR = ls.leftPx.coerceAtMost(tRight)
                                        if (segR > bCursor + 0.5f) {
                                            clipRect(bCursor, track.topPx - 2f, segR, track.bottomPx + 2f) {
                                                drawText(textLayoutResult = measured, color = baseColor, shadow = Shadow.None)
                                            }
                                        }
                                        bCursor = maxOf(bCursor, ls.rightPx)
                                    }
                                    if (tRight > bCursor + 0.5f) {
                                        clipRect(bCursor, track.topPx - 2f, tRight, track.bottomPx + 2f) {
                                            drawText(textLayoutResult = measured, color = baseColor, shadow = Shadow.None)
                                        }
                                    }
                                }
                            }
                        }

                        // 2. VSync-locked Apple Music liquid karaoke wipe + sweep-coupled pure font-stroke glow
                        if (canDrawSweep) {
                            val sungColor = textColor.copy(alpha = overlayA)
                            for (tIdx in visualLines.indices) {
                                val track = visualLines[tIdx]
                                val spans = track.spans
                                if (spans.isEmpty()) continue
                                val firstSpan = spans.first()
                                val lastSpan = spans.last()
                                if (position <= firstSpan.startMs) continue

                                val backwardFeather = featherPx * 0.56f
                                var inInterSpanGap = false
                                var gapPrevRightPx = track.lineLeftPx
                                var gapNextLeftPx = Float.POSITIVE_INFINITY
                                var activeSpanAfterGapIdx = -1
                                // Monotonic floor across the entire visual line: once any span before a space or pause
                                // has finished, its glyphs smoothly finish lighting and can NEVER dim back down again!
                                var completedBeforeGapFloorPx = track.lineLeftPx

                                val sweepX: Float = when {
                                    position >= lastSpan.endMs -> {
                                        // Smoothly finish the trailing feather past the last glyph over 140ms
                                        // so the final character NEVER snaps/twitches bright right before line end!
                                        val tailFrac = ((position - lastSpan.endMs).coerceAtLeast(0L) / 140f).coerceIn(0f, 1f)
                                        val smoothTail = tailFrac * tailFrac * (3f - 2f * tailFrac)
                                        lastSpan.rightPx + (backwardFeather + 6f) * smoothTail
                                    }
                                    else -> {
                                        var maxX = track.lineLeftPx
                                        for (idx in spans.indices) {
                                            val s = spans[idx]
                                            if (position >= s.endMs) {
                                                if (s.rightPx > maxX) maxX = s.rightPx
                                                val next = spans.getOrNull(idx + 1)
                                                if (next != null) {
                                                    val hasSpaceOrPauseAfter = (next.leftPx > s.rightPx + 2f) || (next.startMs > s.endMs + 25L)
                                                    if (hasSpaceOrPauseAfter) {
                                                        val sinceEndMs = (position - s.endMs).coerceAtLeast(0L)
                                                        val settleFrac = (sinceEndMs / 90f).coerceIn(0f, 1f)
                                                        val settledFloor = (s.rightPx - backwardFeather) + backwardFeather * settleFrac
                                                        completedBeforeGapFloorPx = maxOf(completedBeforeGapFloorPx, settledFloor)
                                                    }
                                                    if (position < next.startMs) {
                                                        inInterSpanGap = true
                                                        gapPrevRightPx = maxOf(gapPrevRightPx, s.rightPx)
                                                        gapNextLeftPx = minOf(gapNextLeftPx, next.leftPx)
                                                    }
                                                }
                                            } else if (position > s.startMs) {
                                                val raw = ((position - s.startMs).toFloat() / (s.endMs - s.startMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
                                                val curX = s.leftPx + (s.rightPx - s.leftPx) * raw
                                                if (curX > maxX) maxX = curX
                                                val prev = spans.getOrNull(idx - 1)
                                                if (prev != null && (s.startMs > prev.endMs + 25L || s.leftPx > prev.rightPx + 2f)) {
                                                    activeSpanAfterGapIdx = idx
                                                }
                                                val next = spans.getOrNull(idx + 1)
                                                if (next != null && (next.startMs > s.endMs + 25L || next.leftPx > s.rightPx + 2f) && position < next.startMs) {
                                                    gapNextLeftPx = minOf(gapNextLeftPx, next.leftPx)
                                                }
                                            }
                                        }
                                        maxX
                                    }
                                }

                                val rampSpan = if (activeSpanAfterGapIdx >= 0) spans[activeSpanAfterGapIdx] else firstSpan
                                val rampDur = (rampSpan.endMs - rampSpan.startMs).coerceAtLeast(1L)
                                val rampWindow = minOf(120L, rampDur).toFloat()
                                val entryRamp = ((position - rampSpan.startMs).toFloat() / rampWindow).coerceIn(0f, 1f)
                                val forwardFeather = featherPx * 0.48f * (if (inInterSpanGap) 1f else entryRamp)

                                // Never let forward feather spill across a space into the next unstarted word
                                val maxAllowedRight = if (gapNextLeftPx.isFinite()) {
                                    minOf(track.lineRightPx + 4f, gapNextLeftPx - 0.5f)
                                } else {
                                    track.lineRightPx + 4f
                                }
                                val rawGradStart = if (inInterSpanGap) {
                                    // Smoothly glide from (prev.rightPx - backwardFeather) to prev.rightPx without snapping or dimming
                                    maxOf(gapPrevRightPx - backwardFeather, completedBeforeGapFloorPx)
                                } else {
                                    maxOf(sweepX - backwardFeather, completedBeforeGapFloorPx)
                                }
                                val rawGradEnd = if (inInterSpanGap) {
                                    // Keep gradEnd stable inside the empty space gap so the pre-space edge never darkens
                                    maxOf(gapPrevRightPx + forwardFeather, rawGradStart + 0.5f)
                                } else {
                                    maxOf(sweepX + forwardFeather, rawGradStart + 0.5f)
                                }
                                val gradStart = rawGradStart.coerceAtMost(maxAllowedRight)
                                val gradEnd = rawGradEnd.coerceAtMost(maxAllowedRight).coerceAtLeast(gradStart + 0.5f)
                                val clipLeft = track.lineLeftPx - 2f
                                if (gradEnd <= clipLeft) continue
                                val effectiveRight = gradEnd
                                if (effectiveRight <= clipLeft) continue

                                val activeLongs = activeLongsByTrack.getOrNull(tIdx).orEmpty()

                                if (activeLongs.isEmpty()) {
                                    drawSweptGlyph(
                                        clipLeft = clipLeft,
                                        clipTop = track.topPx - 2f,
                                        clipRight = effectiveRight,
                                        clipBottom = track.bottomPx + 2f,
                                        gradStart = gradStart,
                                        gradEnd = gradEnd,
                                        sungColor = sungColor,
                                        overlayA = overlayA,
                                        shadow = Shadow.None,
                                    )
                                } else {
                                    // Draw non-emphasized segments outside active long-note boxes with Shadow.None
                                    var cursor = clipLeft
                                    for (longSpan in activeLongs) {
                                        val segR = longSpan.leftPx.coerceAtMost(effectiveRight)
                                        if (segR > cursor + 0.5f) {
                                            drawSweptGlyph(
                                                clipLeft = cursor,
                                                clipTop = track.topPx - 2f,
                                                clipRight = segR,
                                                clipBottom = track.bottomPx + 2f,
                                                gradStart = gradStart,
                                                gradEnd = gradEnd,
                                                sungColor = sungColor,
                                                overlayA = overlayA,
                                                shadow = Shadow.None,
                                            )
                                        }
                                        cursor = maxOf(cursor, longSpan.rightPx)
                                    }
                                    if (effectiveRight > cursor + 0.5f) {
                                        drawSweptGlyph(
                                            clipLeft = cursor,
                                            clipTop = track.topPx - 2f,
                                            clipRight = effectiveRight,
                                            clipBottom = track.bottomPx + 2f,
                                            gradStart = gradStart,
                                            gradEnd = gradEnd,
                                            sungColor = sungColor,
                                            overlayA = overlayA,
                                            shadow = Shadow.None,
                                        )
                                    }

                                    // Sweep-coupled Apple Music / Spicy-Player per-character font-stroke glow + gentle scale
                                    // (Phone & Watch unified): driven strictly by this span's OWN local sweep front
                                    // (`localSweepX`) so overlapping/malformed neighbor timestamps in YRC/KRC/TTML can
                                    // NEVER cause the whole word to flash/pop all at once!
                                    val pivotY = (track.topPx + track.bottomPx) * 0.5f
                                    for (longSpan in activeLongs) {
                                        if (longSpan.soloChars.isEmpty()) continue
                                        val spanDur = (longSpan.endMs - longSpan.startMs).coerceAtLeast(1_200L)
                                        val rawDur = spanDur.toFloat()
                                        val animEndMs = longSpan.startMs + spanAnimDurationMs(longSpan)
                                        val wordWidth = (longSpan.rightPx - longSpan.leftPx).coerceAtLeast(1f)
                                        val maxScaleDelta = if (longSpan.isLastInLine) 0.068f else 0.048f

                                        val localFrac = ((position - longSpan.startMs).toFloat() / rawDur).coerceIn(0f, 1f)
                                        val localSweepX = longSpan.leftPx + wordWidth * localFrac
                                        val localGradStart = localSweepX - backwardFeather
                                        val localGradEnd = localSweepX + forwardFeather

                                        for (soloChar in longSpan.soloChars) {
                                            val charWidth = (soloChar.rightPx - soloChar.leftPx).coerceAtLeast(1f)
                                            val sweepFill = ((localSweepX - soloChar.leftPx) / charWidth).coerceIn(0f, 1f)
                                            val charStartFrac = ((soloChar.leftPx - longSpan.leftPx) / wordWidth).coerceIn(0f, 0.85f)
                                            val charStartMs = longSpan.startMs + (rawDur * charStartFrac).toLong()
                                            val charDurMs = (animEndMs - charStartMs).coerceAtLeast(500L).toFloat()
                                            val charProgress = ((position - charStartMs).toFloat() / charDurMs).coerceIn(0f, 1f)
                                            val env = (amllEmpEasing(charProgress) * sweepFill).coerceIn(0f, 1f)

                                            val charScale = 1f + maxScaleDelta * env
                                            val charPivotX = (soloChar.leftPx + soloChar.rightPx) * 0.5f
                                            val glowAlpha = (0.58f * env * overlayA).coerceIn(0f, 0.68f)
                                            val glowBlurPx = ((0.16f + 0.18f * env) * fontSizePx).coerceIn(3f, 20f)
                                            val charTopLeft = Offset(soloChar.leftPx, track.topPx)

                                            withTransform({
                                                if (env > 0.001f) {
                                                    scale(charScale, charScale, pivot = Offset(charPivotX, pivotY))
                                                }
                                            }) {
                                                // Pass 0: Unsung base glyph scaled together (zero unscaled ghosting!)
                                                drawText(
                                                    textLayoutResult = soloChar.layout,
                                                    color = baseColor,
                                                    shadow = Shadow.None,
                                                    topLeft = charTopLeft,
                                                )
                                                // Pass 1: Unclipped pure font-stroke glow halo on this character
                                                if (glowAlpha > 0.015f) {
                                                    val glyphShadow = Shadow(
                                                        color = Color.White.copy(alpha = glowAlpha),
                                                        offset = Offset.Zero,
                                                        blurRadius = glowBlurPx,
                                                    )
                                                    drawText(
                                                        textLayoutResult = soloChar.layout,
                                                        color = Color.Transparent,
                                                        shadow = glyphShadow,
                                                        topLeft = charTopLeft,
                                                    )
                                                }
                                                // Pass 2: Crisp swept character on top with explicit Shadow.None
                                                if (localGradEnd > soloChar.leftPx) {
                                                    if (localGradStart >= soloChar.rightPx) {
                                                        drawText(
                                                            textLayoutResult = soloChar.layout,
                                                            color = sungColor,
                                                            shadow = Shadow.None,
                                                            topLeft = charTopLeft,
                                                        )
                                                    } else {
                                                        val safeW = (localGradEnd - localGradStart).coerceAtLeast(1f)
                                                        sweepMatrix.setScale(safeW, 1f)
                                                        sweepMatrix.postTranslate(localGradStart - soloChar.leftPx, 0f)
                                                        sweepShader.setLocalMatrix(sweepMatrix)
                                                        drawText(
                                                            textLayoutResult = soloChar.layout,
                                                            brush = sweepBrush,
                                                            alpha = overlayA,
                                                            shadow = Shadow.None,
                                                            topLeft = charTopLeft,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
        onTextLayout = { layout = it },
        textAlign = textAlign,
    )
}
