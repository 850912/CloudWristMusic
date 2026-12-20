package com.cloudwrist.music.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.rotary.onPreRotaryScrollEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.wear.compose.foundation.SwipeToDismissBoxState
import androidx.wear.compose.foundation.edgeSwipeToDismiss
import androidx.wear.compose.material3.*
import kotlinx.coroutines.delay

@Composable
internal fun Modifier.rotaryControl(enabled: Boolean, onActivate: (() -> Unit)? = null, onSteps: (Int) -> Unit): Modifier {
    val mode = LocalUiCustomization.current.watchInputMode
    val threshold = with(LocalDensity.current) { mode.rotaryStepDp.dp.toPx() }
    val accumulator = remember(threshold, mode) { RotarySteps(threshold, mode.maxSteps) }
    val callback by rememberUpdatedState(onSteps)
    val activation by rememberUpdatedState(onActivate)
    val haptics = rememberWatchHaptics()
    var activated by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = enabled && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(active, mode) {
        accumulator.reset()
        activated = false
        if (active) { withFrameNanos { }; focus.requestFocus() }
    }
    fun dispatch(steps: Int) {
        val open = activation
        if (open != null) {
            if (!activated) {
                activated = true
                haptics.step()
                open()
            }
        } else if (steps != 0) {
            haptics.step()
            callback(steps)
        }
    }
    return onPreRotaryScrollEvent { event ->
        if (!active) false else {
            val delta = if (event.verticalScrollPixels != 0f) event.verticalScrollPixels else event.horizontalScrollPixels
            if (delta.isFinite() && delta != 0f) {
                if (activation != null) dispatch(0)
                else dispatch(accumulator.consume(delta, event.uptimeMillis))
            }
            true
        }
    }.onPreviewKeyEvent { event ->
        if (!active || mode != WatchInputMode.XIAOMI_WATCH5 || event.type != KeyEventType.KeyDown) false
        else when (event.key) {
            Key.DirectionUp -> { dispatch(1); true }
            Key.DirectionDown -> { dispatch(-1); true }
            else -> false
        }
    }.focusRequester(focus).focusable()
}

internal fun adjustedSeek(position: Long, steps: Int, duration: Long, stepMs: Long = 5_000L): Long {
    if (duration <= 0) return 0L
    val current = position.coerceIn(0, duration)
    val delta = steps.coerceIn(-4, 4) * stepMs.coerceIn(1_000L, 15_000L)
    return if (delta >= 0) current + minOf(delta, duration - current) else current - minOf(-delta, current)
}

internal class SeekAdjustment(private val now: () -> Long = SystemClock::uptimeMillis) {
    var draft by mutableStateOf<Long?>(null)
        private set
    var lastInput by mutableLongStateOf(0L)
        private set
    var sent by mutableStateOf<Long?>(null)
        private set
    var position = 0L
    var duration = 0L

    val display get() = (draft ?: position).coerceIn(0, duration.coerceAtLeast(0))
    fun set(value: Long) {
        if (duration <= 0) return
        draft = value.coerceIn(0, duration)
        lastInput = now()
    }
    fun adjust(steps: Int, stepMs: Long = 5_000L) = set(adjustedSeek(display, steps, duration, stepMs))
    fun commit(seek: (Long) -> Unit) { draft?.takeIf { it != sent }?.let { seek(it); sent = it } }
    fun clear() { draft = null; sent = null }
}

@Composable
internal fun rememberSeekAdjustment(track: String, position: Long, duration: Long, active: Boolean,
                                    seek: (Long) -> Unit): SeekAdjustment {
    val state = remember(track) { SeekAdjustment() }
    state.position = position
    state.duration = duration.coerceAtLeast(0)
    val currentSeek by rememberUpdatedState(seek)
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    LaunchedEffect(state, state.lastInput, active, lifecycleState) {
        if (!active || !lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
        if (state.draft != null) {
            delay(180)
            state.commit(currentSeek)
            delay(1_200)
            state.clear()
        }
    }
    return state
}

@Composable
private fun ControlArc(fraction: Float) {
    if (LocalIsPhone.current) return
    val duration = if (LocalReducedMotion.current) 0 else LocalUiCustomization.current.duration(LocalUiCustomization.current.progressDuration)
    val progress = animateFloatAsState(fraction.coerceIn(0f, 1f), tween(duration), label = "control-arc")
    val activeColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    Canvas(Modifier.fillMaxSize()) {
        val strokePx = 5.dp.toPx()
        val inset = 6.dp.toPx() + strokePx / 2f
        val diameter = minOf(size.width, size.height) - inset * 2f
        if (diameter <= 0f) return@Canvas
        val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
        val arcSize = Size(diameter, diameter)
        val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)
        // Right-side bezel-hugging arc: bottom (+38 deg) sweeping counterclockwise up to top (-38 deg)
        val startAngle = 38f
        val fullSweep = -76f
        drawArc(
            color = trackColor,
            startAngle = startAngle,
            sweepAngle = fullSweep,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke,
        )
        val p = progress.value.coerceIn(0f, 1f)
        if (p > 0.005f) {
            drawArc(
                color = activeColor,
                startAngle = startAngle,
                sweepAngle = fullSweep * p,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = stroke,
            )
        }
    }
}

@Composable
internal fun VolumePage(volume: MusicVolume, active: Boolean) {
    val customization = LocalUiCustomization.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val activePress = pressed && !LocalReducedMotion.current && customization.animationsEnabled
    val scale = animateFloatAsState(if (activePress) customization.pressedScale() else 1f,
        MaterialTheme.motionScheme.fastSpatialSpec(), label = "volume-press")
    val corner by animateDpAsState(if (activePress) 20.dp else 28.dp,
        MaterialTheme.motionScheme.fastSpatialSpec(), label = "volume-shape")
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    LaunchedEffect(active, lifecycleState) {
        if (active && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) {
            while (true) { volume.refresh(); delay(1_000) }
        }
    }
    val isPhone = LocalIsPhone.current
    val phoneBack = LocalPhoneBack.current
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .then(if (isPhone) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)
            .rotaryControl(active) { volume.adjust(it, showSystemUi = isSamsungWatchDevice(isPhone)) },
    ) {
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
        val compact = maxHeight < 192.dp
        ControlArc(volume.current.toFloat() / volume.maximum)
        val inset = (maxHeight * 0.15f - 24.dp).coerceAtLeast(6.dp)
        Box(Modifier.align(Alignment.TopCenter).padding(top = inset)) {
            IconControl(Icons.AutoMirrored.Rounded.VolumeUp, "提高音量", { volume.adjust(1) }, 
                enabled = !volume.fixed && volume.current < volume.maximum)
        }
        Column(Modifier.align(Alignment.Center).widthIn(max = 320.dp).fillMaxWidth(0.72f), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!compact) {
                Text("音量", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
            }
            FilledTonalButton(onClick = volume::toggleMute, enabled = !volume.fixed,
                modifier = Modifier.fillMaxWidth().height(54.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
                shape = RoundedCornerShape(corner), interactionSource = interaction,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary)) {
                val iconDuration = if (LocalReducedMotion.current) 0 else customization.duration(customization.fadeDuration)
                AnimatedContent(volume.current == 0, transitionSpec = {
                    fadeIn(tween(iconDuration)) togetherWith fadeOut(tween(iconDuration))
                }, label = "mute-icon") { muted ->
                    Icon(if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        if (muted) "取消静音" else "静音", Modifier.size(24.dp))
                }
                Spacer(Modifier.width(8.dp))
                val label = if (volume.fixed) "固定" else "${volume.current * 100 / volume.maximum}%"
                val duration = if (LocalReducedMotion.current) 0 else LocalUiCustomization.current.duration(LocalUiCustomization.current.fadeDuration)
                AnimatedContent(label, transitionSpec = { fadeIn(tween(duration)) togetherWith fadeOut(tween(duration)) }, label = "volume-value") {
                    Text(it, fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = inset)) {
            IconControl(Icons.AutoMirrored.Rounded.VolumeDown, "降低音量", { volume.adjust(-1) }, 
                enabled = !volume.fixed && volume.current > 0)
        }
    }
}

@Composable
internal fun ProgressPage(
    track: String,
    position: Long,
    duration: Long,
    canSeek: Boolean,
    active: Boolean,
    swipeState: SwipeToDismissBoxState,
    seek: (Long) -> Unit,
) {
    val customization = LocalUiCustomization.current
    val enabled = canSeek && duration > 0
    val adjustment = rememberSeekAdjustment(track, position, duration, active && enabled, seek)
    DisposableEffect(enabled, adjustment) {
        onDispose { if (enabled) adjustment.commit(seek) }
    }
    val fraction = if (duration > 0) adjustment.display.toFloat() / duration else 0f
    val isPhone = LocalIsPhone.current
    val phoneBack = LocalPhoneBack.current
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .then(if (isPhone) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)
            .rotaryControl(active) {
                if (enabled) {
                    val stepMs = if (customization.rotaryAction == RotaryAction.FINE_SEEK) 2_000L else 5_000L
                    adjustment.adjust(it, stepMs)
                }
            },
    ) {
        val compact = maxHeight < 192.dp
        ControlArc(fraction)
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
        val inset = (maxHeight * 0.15f - 24.dp).coerceAtLeast(6.dp)
        Box(Modifier.align(Alignment.TopCenter).padding(top = inset)) {
            IconControl(Icons.Rounded.Forward10, "前进 10 秒", { adjustment.adjust(2) }, 
                enabled = enabled && adjustment.display < duration)
        }
        Column(
            Modifier.align(Alignment.Center).widthIn(max = 320.dp).fillMaxWidth(0.72f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                when {
                    !enabled -> "无法调节进度"
                    isPhone -> "点击上下按钮快进/后退 10 秒"
                    else -> "旋转表冠调节进度"
                },
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                controlTime(adjustment.display),
                fontSize = if (compact) 20.sp else 23.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            Box(
                Modifier
                    .fillMaxWidth(0.84f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .semantics { contentDescription = "播放进度" },
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction.coerceIn(0f, 1f))
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
            Text(
                if (duration > 0) "总时长 ${controlTime(duration)}" else "--:--",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = inset)) {
            IconControl(Icons.Rounded.Replay10, "后退 10 秒", { adjustment.adjust(-2) }, 
                enabled = enabled && adjustment.display > 0)
        }
    }
}

private fun controlTime(value: Long): String {
    val seconds = value.coerceAtLeast(0) / 1_000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
