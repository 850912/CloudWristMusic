package com.cloudwrist.music.ui

import android.graphics.Matrix
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.cloudwrist.music.playback.PlaybackExtrasHost
import kotlinx.coroutines.delay
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import kotlinx.coroutines.flow.collectLatest

@Composable
internal fun MediaPlaybackButton(position: State<Long>, duration: Long, playing: Boolean, toggle: () -> Unit, diameter: Dp = 68.dp, active: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val customization = LocalUiCustomization.current
    val reduced = LocalReducedMotion.current || !customization.animationsEnabled
    val morph = remember {
        Morph(
            RoundedPolygon.circle(numVertices = 8).normalized(),
            RoundedPolygon.star(
                numVerticesPerRadius = 8,
                innerRadius = 0.85f,
                rounding = CornerRounding(0.18f, 0.5f),
            ).normalized(),
        )
    }
    // Use MG3E expressive spatial spring for organic scalloped-star <-> circle morphing.
    val shapeProgress = animateFloatAsState(
        targetValue = if (playing) 1f else 0f,
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "media-shape",
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = animateFloatAsState(
        targetValue = if (pressed && !reduced) customization.pressedScale() else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "media-press",
    )
    val auraPulse = animateFloatAsState(
        targetValue = if (playing && !reduced) 0.22f else 0f,
        animationSpec = if (reduced) snap() else tween(320, easing = FastOutSlowInEasing),
        label = "play-aura-alpha",
    )
    val smoothPosMs = rememberSmoothPlaybackPosition(
        reportedPosition = position,
        durationMs = duration,
        playing = playing,
        reduced = reduced,
        active = active,
    )
    val fade = if (reduced) 0 else customization.fadeDuration
    val fillColor = animateColorAsState(colors.primary, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "media-fill")
    val ringColor = animateColorAsState(colors.primaryContainer.copy(alpha = 0.62f), MaterialTheme.motionScheme.defaultEffectsSpec(), label = "media-ring-color")
    val inkColor = animateColorAsState(colors.onPrimary, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "media-ink")

    Box(
        Modifier
            .size(diameter)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .semantics {
                contentDescription = if (playing) "暂停" else "播放"
            }
            .drawWithCache {
                val outline = morph.toPath(shapeProgress.value.coerceIn(0f, 1f))
                val ringInset = 2.dp.toPx()
                val fillInset = (7.2f - 2.2f * shapeProgress.value.coerceIn(0f, 1f)).dp.toPx()
                fun scaledPath(inset: Float): Path {
                    val side = size.minDimension - inset * 2
                    val matrix = Matrix().apply {
                        setScale(side, side)
                        postTranslate((size.width - side) / 2, (size.height - side) / 2)
                        postRotate(-90f, size.width / 2, size.height / 2)
                    }
                    return android.graphics.Path(outline).apply { transform(matrix) }.asComposePath()
                }
                val ring = scaledPath(ringInset)
                val fill = scaledPath(fillInset)
                val measure = PathMeasure().apply { setPath(ring, false) }
                val elapsed = Path()
                var lastDrawnFrac = -1f
                val stroke = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round)
                val auraRadius = size.maxDimension * 0.72f
                val auraBrush = Brush.radialGradient(
                    colors = listOf(colors.primary, Color.Transparent),
                    center = androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.5f),
                    radius = auraRadius,
                )
                onDrawBehind {
                    val aura = auraPulse.value
                    if (aura > 0.01f) {
                        drawCircle(
                            brush = auraBrush,
                            radius = auraRadius,
                            alpha = aura,
                        )
                    }
                    drawPath(fill, fillColor.value)
                    drawPath(ring, ringColor.value, style = stroke)
                    val value = if (duration > 0L) (smoothPosMs.value.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
                    if (value > 0f) {
                        if (kotlin.math.abs(value - lastDrawnFrac) >= 0.0015f || lastDrawnFrac < 0f) {
                            elapsed.reset()
                            measure.getSegment(0f, measure.length * value, elapsed)
                            lastDrawnFrac = value
                        }
                        drawPath(elapsed, fillColor.value, style = stroke)
                    } else if (lastDrawnFrac != 0f) {
                        elapsed.reset()
                        lastDrawnFrac = 0f
                    }
                }
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = toggle,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val iconSpatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
        AnimatedContent(
            targetState = playing,
            transitionSpec = {
                (fadeIn(tween(fade)) + scaleIn(iconSpatial, initialScale = 0.78f)) togetherWith
                    (fadeOut(tween(fade)) + scaleOut(iconSpatial, targetScale = 0.78f))
            },
            modifier = Modifier.size(32.dp),
            label = "media-state",
        ) { active ->
            Icon(
                if (active) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                null,
                Modifier.size(32.dp),
                tint = inkColor.value,
            )
        }
    }
}


/**
 * Silky 60/120fps frame-interpolated playback position shared by MediaPlaybackButton and PhoneSeekBar.
 * Anchors to MediaController's periodic position updates without extra IPC polling, eliminating 1fps stepping.
 */
@Composable
internal fun rememberSmoothPlaybackPosition(
    reportedPosition: State<Long>,
    durationMs: Long,
    playing: Boolean,
    reduced: Boolean,
    active: Boolean = true,
): State<Long> {
    val safeDuration = durationMs.coerceAtLeast(0L)
    val speed by PlaybackExtrasHost.playbackSpeed.collectAsStateWithLifecycle()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val isResumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val smoothMs = remember { mutableLongStateOf(reportedPosition.value.coerceAtLeast(0L)) }
    var anchorPosMs by remember { mutableLongStateOf(reportedPosition.value.coerceAtLeast(0L)) }
    var anchorRealtimeMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    LaunchedEffect(reportedPosition.value, playing, safeDuration, speed, active) {
        val reported = reportedPosition.value.coerceIn(0L, if (safeDuration > 0L) safeDuration else Long.MAX_VALUE)
        val now = SystemClock.elapsedRealtime()
        val elapsedScaled = ((now - anchorRealtimeMs).coerceAtLeast(0L) * speed).toLong()
        val predicted = if (playing) anchorPosMs + elapsedScaled else anchorPosMs
        val drift = kotlin.math.abs(reported - predicted)
        if (!playing || !active || drift > 1_400L || reported == 0L) {
            anchorPosMs = reported
            anchorRealtimeMs = now
            smoothMs.longValue = reported
        } else if (drift > 80L) {
            // Smoothly converge toward player clock without visible jump
            anchorPosMs = ((predicted * 0.80) + (reported * 0.20)).toLong()
            anchorRealtimeMs = now
        }
    }

    val isPhone = LocalIsPhone.current
    LaunchedEffect(playing, reduced, safeDuration, isPhone, speed, active, isResumed) {
        if (!active || !isResumed || !playing || reduced || safeDuration <= 0L) {
            smoothMs.longValue = reportedPosition.value.coerceIn(0L, if (safeDuration > 0L) safeDuration else Long.MAX_VALUE)
            return@LaunchedEffect
        }
        while (true) {
            if (isPhone) {
                withFrameNanos {
                    val elapsedScaled = ((SystemClock.elapsedRealtime() - anchorRealtimeMs).coerceAtLeast(0L) * speed).toLong()
                    smoothMs.longValue = (anchorPosMs + elapsedScaled).coerceIn(0L, safeDuration)
                }
            } else {
                val elapsedScaled = ((SystemClock.elapsedRealtime() - anchorRealtimeMs).coerceAtLeast(0L) * speed).toLong()
                smoothMs.longValue = (anchorPosMs + elapsedScaled).coerceIn(0L, safeDuration)
                delay(33L)
            }
        }
    }
    return smoothMs
}
