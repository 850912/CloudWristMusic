package com.cloudwrist.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.*
import com.cloudwrist.music.R
import com.cloudwrist.music.data.LyricsResult
import com.cloudwrist.music.data.LyricsSource
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Live word-synced demo lyrics shown on the Lyrics page during onboarding when no song is playing,
 * so the user immediately sees the real AMLL spring scroll & word-by-word glowing sweep.
 */
internal val OnboardingDemoLyrics: LyricsResult by lazy {
    val lrc = """
        [00:00.40]微风拂过指尖与表盘
        [00:04.00]光影流转随旋律轻轻呼吸
        [00:08.00]每一句逐字扫光都在发光
        [00:12.00]轻点任意歌词即可丝滑跳转
        [00:16.00]长按可调同步偏移与弹簧动效
        [00:20.00]欢迎来到云腕音乐的世界
    """.trimIndent()

    val yrc = """
        [400,3400](400,420,0)微(820,420,0)风(1240,380,0)拂(1620,380,0)过(2000,450,0)指(2450,450,0)尖(2900,320,0)与(3220,320,0)表(3540,260,0)盘
        [4000,3800](4000,400,0)光(4400,400,0)影(4800,380,0)流(5180,380,0)转(5560,360,0)随(5920,420,0)旋(6340,420,0)律(6760,320,0)轻(7080,320,0)轻(7400,200,0)呼(7600,200,0)吸
        [8000,3800](8000,360,0)每(8360,360,0)一(8720,380,0)句(9100,420,0)逐(9520,420,0)字(9940,420,0)扫(10360,420,0)光(10780,320,0)都(11100,320,0)在(11420,190,0)发(11610,190,0)光
        [12000,3800](12000,380,0)轻(12380,380,0)点(12760,360,0)任(13120,360,0)意(13480,400,0)歌(13880,400,0)词(14280,340,0)即(14620,340,0)可(14960,420,0)丝(15380,220,0)滑(15600,200,0)跳(15800,200,0)转
        [16000,3800](16000,360,0)长(16360,360,0)按(16720,340,0)可(17060,340,0)调(17400,380,0)同(17780,380,0)步(18160,360,0)偏(18520,360,0)移(18880,300,0)与(19180,300,0)弹(19480,180,0)簧(19660,170,0)动(19830,170,0)效
        [20000,3600](20000,380,0)欢(20380,380,0)迎(20760,360,0)来(21120,360,0)到(21480,420,0)云(21900,420,0)腕(22320,380,0)音(22700,380,0)乐(23080,260,0)的(23340,130,0)世(23470,130,0)界
    """.trimIndent()

    val trans = """
        [00:00.40]A gentle breeze brushes across your fingertips and watch dial
        [00:04.00]Fluid light breathes softly with every melody
        [00:08.00]Every word glows with smooth syllable-by-syllable sweep
        [00:12.00]Tap any line to seek seamlessly to that moment
        [00:16.00]Long-press to fine-tune offset and AMLL spring physics
        [00:20.00]Welcome to CloudWrist Music
    """.trimIndent()

    LyricsResult(
        text = lrc,
        synced = true,
        source = LyricsSource.AMLL,
        translatedText = trans,
        wordSyncedText = yrc,
    )
}

internal const val ONBOARDING_DEMO_DURATION_MS = 24_000L

internal class OnboardingTargetRegistry {
    var active by mutableStateOf(false)
    val targets = mutableStateMapOf<String, Rect>()

    fun register(id: String, rect: Rect) {
        if (!active) return
        if (rect.width > 1f && rect.height > 1f) {
            val prev = targets[id]
            if (prev == null ||
                abs(prev.left - rect.left) > 1f ||
                abs(prev.top - rect.top) > 1f ||
                abs(prev.width - rect.width) > 1f ||
                abs(prev.height - rect.height) > 1f
            ) {
                targets[id] = rect
            }
        }
    }
}

internal val LocalOnboardingTargets = staticCompositionLocalOf<OnboardingTargetRegistry?> { null }

internal fun Modifier.onboardingTarget(id: String): Modifier = composed {
    val registry = LocalOnboardingTargets.current
    if (registry == null || !registry.active) {
        this
    } else {
        this.onGloballyPositioned { coords ->
            registry.register(id, coords.boundsInRoot())
        }
    }
}

private enum class OnboardingAct {
    WELCOME,
    SHOWCASE,
    TUTORIAL,
    FINALE,
}

private data class FeatureHighlight(
    val icon: ImageVector,
    val tint: Color,
    val title: String,
    val subtitle: String,
    val watchSubtitle: String,
)

private val AppHighlights = listOf(
    FeatureHighlight(
        icon = Icons.Rounded.Lyrics,
        tint = Color(0xFF7EA8FF),
        title = "AMLL 逐字物理歌词",
        subtitle = "5 款弹簧滚动动效、0.05s 精度逐曲偏移、双语翻译与音译显示。",
        watchSubtitle = "逐字扫光 · 长按调校偏移",
    ),
    FeatureHighlight(
        icon = Icons.Rounded.AutoAwesome,
        tint = Color(0xFFC77DFF),
        title = "莫奈流光与液态玻璃",
        subtitle = "空载自动同步壁纸/表盘主题色，播放实时提取专辑封面动态流光。",
        watchSubtitle = "壁纸/封面莫奈流光背景",
    ),
    FeatureHighlight(
        icon = Icons.Rounded.GraphicEq,
        tint = Color(0xFF4DE0B2),
        title = "10 段 DSP 音效与耳机控制",
        subtitle = "内置 AutoEQ 预设、Sing 人声消音伴唱与三星/vivo/华为/索尼耳机控制。",
        watchSubtitle = "10 段均衡器与耳机直控",
    ),
    FeatureHighlight(
        icon = Icons.Rounded.Sync,
        tint = Color(0xFFFFB74D),
        title = "手机 ↔ 手表无线互联",
        subtitle = "同 Wi-Fi 自动同步听歌统计、红心收藏与离线曲库，支持一键接力播放。",
        watchSubtitle = "同 Wi-Fi 同步曲库与统计",
    ),
)

internal enum class OnboardingInteractiveGoal {
    NONE,
    TOGGLE_SOURCE,
    SWITCH_TO_LYRICS,
    WATCH_SWIPE_PAGE,
    WATCH_ROTARY_VOLUME,
}

internal data class OnboardingStep(
    val targetPage: Int,
    val targetId: String? = null,
    val goal: OnboardingInteractiveGoal = OnboardingInteractiveGoal.NONE,
    val badge: String,
    val title: String,
    val description: String,
    val actionHint: String? = null,
    val praiseText: String = "",
    val icon: ImageVector,
    val alignBottom: Boolean = true,
)

private val PhoneTutorialSteps = listOf(
    OnboardingStep(
        targetPage = 0,
        targetId = "source_toggle",
        goal = OnboardingInteractiveGoal.TOGGLE_SOURCE,
        badge = "实操 1/3 · 曲库切换",
        title = "一键切换本地与网易云",
        description = "上方高亮区域是音源切换栏，点按即可在本地曲库与网易云歌单间无缝切换。",
        actionHint = "直接点击上方高亮的切换栏试试",
        praiseText = "太棒了！曲库切换成功 🎉",
        icon = Icons.Rounded.LibraryMusic,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 1,
        targetId = "phone_dock",
        goal = OnboardingInteractiveGoal.SWITCH_TO_LYRICS,
        badge = "实操 2/3 · 液态玻璃底栏",
        title = "点击底栏进入歌词页",
        description = "下方高亮的是液态玻璃底部导航栏，集成了资料库、播放页与歌词页三个高频入口。",
        actionHint = "点击下方底栏最右侧的「歌词」",
        praiseText = "干得漂亮！丝滑切换到了歌词页 ✨",
        icon = Icons.Rounded.TouchApp,
        alignBottom = false,
    ),
    OnboardingStep(
        targetPage = 2,
        badge = "实操 3/3 · 逐字歌词演示",
        title = "轻点跳转 · 长按调校",
        description = "上方正在实时演示逐字扫光与 AMLL 弹簧滚动。轻点任意句即可跳转播放进度；长按歌词可拖动偏移（-5.0s ~ +5.0s）并切换动效。",
        icon = Icons.Rounded.Lyrics,
        alignBottom = true,
    ),
)

private val WatchTutorialSteps = listOf(
    OnboardingStep(
        targetPage = 1,
        goal = OnboardingInteractiveGoal.WATCH_SWIPE_PAGE,
        badge = "1/4",
        title = "左右滑动切页",
        description = "向左看歌词 · 向右看曲库",
        actionHint = "左右滑一下屏幕试试",
        praiseText = "很顺手 ✨",
        icon = Icons.Rounded.Swipe,
    ),
    OnboardingStep(
        targetPage = 1,
        goal = OnboardingInteractiveGoal.WATCH_ROTARY_VOLUME,
        badge = "2/4",
        title = "沿表圈调音量",
        description = "滑动表盘边缘或转动表冠",
        actionHint = "滑一下表盘边缘试试",
        praiseText = "表圈控音已就绪 ✓",
        icon = Icons.AutoMirrored.Rounded.VolumeUp,
    ),
    OnboardingStep(
        targetPage = 0,
        targetId = "source_toggle",
        goal = OnboardingInteractiveGoal.TOGGLE_SOURCE,
        badge = "3/4",
        title = "点上方切曲库",
        description = "本地音乐 ↔ 网易云一键切换",
        actionHint = "点一下上方高亮按钮",
        praiseText = "切换成功 🎉",
        icon = Icons.Rounded.LibraryMusic,
    ),
    OnboardingStep(
        targetPage = 2,
        badge = "4/4",
        title = "逐字扫光歌词",
        description = "轻点跳转 · 长按调校偏移",
        icon = Icons.Rounded.Lyrics,
    ),
)

// =================================================================================================
// SHARED VISUALS: Aurora Background, Confetti Burst, 4-Region Touch Guard, Watch Gesture Canvas
// =================================================================================================

@Composable
private fun OobeAuroraBackdrop(
    accent: Color,
    reduced: Boolean,
    dimAlpha: Float = 0.90f,
) {
    val inf = rememberInfiniteTransition(label = "oobe-aurora")
    val orbit by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(11_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "oobe-orbit",
    )
    val breath by inf.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(4_200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "oobe-breath",
    )

    Canvas(Modifier.fillMaxSize()) {
        drawRect(Color(0xFF0A0D14).copy(alpha = dimAlpha))
        val angle = if (reduced) 0.5f else orbit
        val scale = if (reduced) 1f else breath
        val r = size.minDimension * 0.62f * scale
        val c1 = Offset(
            x = size.width * 0.5f + cos(angle) * size.width * 0.22f,
            y = size.height * 0.28f + sin(angle) * size.height * 0.08f,
        )
        val c2 = Offset(
            x = size.width * 0.5f - cos(angle * 0.8f) * size.width * 0.24f,
            y = size.height * 0.72f - sin(angle * 0.8f) * size.height * 0.08f,
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.34f), Color.Transparent),
                center = c1,
                radius = r,
            ),
            radius = r,
            center = c1,
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF4DE0B2).copy(alpha = 0.20f), Color.Transparent),
                center = c2,
                radius = r * 0.9f,
            ),
            radius = r * 0.9f,
            center = c2,
        )
    }
}

private data class ConfettiParticle(
    val vx: Float,
    val vy: Float,
    val size: Float,
    val color: Color,
    val spin: Float,
    val isCircle: Boolean,
)

@Composable
private fun ConfettiBurstOverlay(
    burstKey: Int,
    origin: Offset?,
) {
    if (burstKey <= 0) return
    val particles = remember(burstKey) {
        val palette = listOf(
            Color(0xFFFFD166),
            Color(0xFF06D6A0),
            Color(0xFF4CC9F0),
            Color(0xFFFF6B6B),
            Color(0xFFC77DFF),
            Color(0xFFFFFFFF),
        )
        val rng = Random(burstKey * 9973 + 17)
        List(30) {
            val angle = rng.nextDouble(-PI * 0.95, -PI * 0.05) + rng.nextDouble(-0.35, 0.35)
            val speed = rng.nextFloat() * 420f + 200f
            ConfettiParticle(
                vx = (cos(angle) * speed).toFloat(),
                vy = (sin(angle) * speed - 110f).toFloat(),
                size = rng.nextFloat() * 6.5f + 4.5f,
                color = palette[it % palette.size],
                spin = rng.nextFloat() * 420f - 210f,
                isCircle = it % 3 == 0,
            )
        }
    }
    var elapsedSec by remember(burstKey) { mutableFloatStateOf(0f) }
    var active by remember(burstKey) { mutableStateOf(true) }
    LaunchedEffect(burstKey) {
        active = true
        elapsedSec = 0f
        var startNs = 0L
        while (active) {
            withFrameNanos { frameNs ->
                if (startNs == 0L) startNs = frameNs
                val t = (frameNs - startNs) / 1_000_000_000f
                elapsedSec = t
                if (t >= 1.10f) active = false
            }
        }
    }
    if (!active) return
    Canvas(Modifier.fillMaxSize()) {
        val cx = origin?.x ?: (size.width * 0.5f)
        val cy = origin?.y ?: (size.height * 0.45f)
        val t = elapsedSec
        val alpha = (1f - ((t - 0.62f) / 0.48f).coerceIn(0f, 1f)).coerceIn(0f, 1f)
        val gravity = 800f
        for (p in particles) {
            val x = cx + p.vx * t
            val y = cy + p.vy * t + 0.5f * gravity * t * t
            val c = p.color.copy(alpha = alpha)
            if (p.isCircle) {
                drawCircle(c, radius = p.size * 0.52f, center = Offset(x, y))
            } else {
                rotate(degrees = p.spin * t, pivot = Offset(x, y)) {
                    drawRoundRect(
                        color = c,
                        topLeft = Offset(x - p.size * 0.65f, y - p.size * 0.35f),
                        size = Size(p.size * 1.3f, p.size * 0.7f),
                        cornerRadius = CornerRadius(2f, 2f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SpotlightTouchGuard(
    holeRect: Rect?,
    totalWidthPx: Float,
    totalHeightPx: Float,
) {
    val density = LocalDensity.current
    val noOpClick: () -> Unit = {}

    if (holeRect == null || holeRect.width <= 1f || holeRect.height <= 1f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = noOpClick,
                ),
        )
        return
    }

    val left = holeRect.left.coerceIn(0f, totalWidthPx)
    val top = holeRect.top.coerceIn(0f, totalHeightPx)
    val right = holeRect.right.coerceIn(left, totalWidthPx)
    val bottom = holeRect.bottom.coerceIn(top, totalHeightPx)

    if (top > 0.5f) {
        Box(
            modifier = Modifier
                .offset { IntOffset(0, 0) }
                .size(with(density) { totalWidthPx.toDp() }, with(density) { top.toDp() })
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = noOpClick),
        )
    }
    val bottomH = (totalHeightPx - bottom).coerceAtLeast(0f)
    if (bottomH > 0.5f) {
        Box(
            modifier = Modifier
                .offset { IntOffset(0, bottom.roundToInt()) }
                .size(with(density) { totalWidthPx.toDp() }, with(density) { bottomH.toDp() })
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = noOpClick),
        )
    }
    val holeH = (bottom - top).coerceAtLeast(0f)
    if (left > 0.5f && holeH > 0.5f) {
        Box(
            modifier = Modifier
                .offset { IntOffset(0, top.roundToInt()) }
                .size(with(density) { left.toDp() }, with(density) { holeH.toDp() })
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = noOpClick),
        )
    }
    val rightW = (totalWidthPx - right).coerceAtLeast(0f)
    if (rightW > 0.5f && holeH > 0.5f) {
        Box(
            modifier = Modifier
                .offset { IntOffset(right.roundToInt(), top.roundToInt()) }
                .size(with(density) { rightW.toDp() }, with(density) { holeH.toDp() })
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = noOpClick),
        )
    }
}

@Composable
private fun WatchGestureVisualCanvas(
    goal: OnboardingInteractiveGoal,
    accent: Color,
    goalDone: Boolean,
    reduced: Boolean,
) {
    val inf = rememberInfiniteTransition(label = "watch-gesture-vis")
    val swipePhase by inf.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1_250, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "watch-swipe-phase",
    )
    val bezelSweep by inf.animateFloat(
        initialValue = -48f,
        targetValue = 48f,
        animationSpec = infiniteRepeatable(
            animation = tween(1_350, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "watch-bezel-sweep",
    )
    val ringFlash by animateFloatAsState(
        targetValue = if (goalDone) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 220f),
        label = "watch-ring-flash",
    )

    Canvas(Modifier.fillMaxSize()) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val rimRadius = size.minDimension * 0.5f - 5.dp.toPx()

        if (ringFlash > 0.02f) {
            drawCircle(
                color = accent.copy(alpha = 0.82f * ringFlash),
                radius = rimRadius,
                center = Offset(cx, cy),
                style = Stroke(width = 4.dp.toPx()),
            )
        }

        when (goal) {
            OnboardingInteractiveGoal.WATCH_SWIPE_PAGE -> {
                if (!goalDone) {
                    val trackY = size.height * 0.44f
                    val halfSpan = size.width * 0.24f
                    val phase = if (reduced) 0f else swipePhase
                    val dotX = cx + halfSpan * phase

                    drawLine(
                        color = Color.White.copy(alpha = 0.20f),
                        start = Offset(cx - halfSpan, trackY),
                        end = Offset(cx + halfSpan, trackY),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        brush = Brush.horizontalGradient(
                            colors = listOf(accent.copy(alpha = 0.15f), accent.copy(alpha = 0.92f)),
                            startX = cx - halfSpan * 0.6f,
                            endX = dotX,
                        ),
                        start = Offset(cx, trackY),
                        end = Offset(dotX, trackY),
                        strokeWidth = 4.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawCircle(accent.copy(alpha = 0.30f), radius = 14.dp.toPx(), center = Offset(dotX, trackY))
                    drawCircle(Color.White, radius = 6.5.dp.toPx(), center = Offset(dotX, trackY))
                }
            }
            OnboardingInteractiveGoal.WATCH_ROTARY_VOLUME -> {
                if (!goalDone) {
                    val arcInset = 6.dp.toPx()
                    val arcTopLeft = Offset(arcInset, arcInset)
                    val arcSize = Size(size.width - arcInset * 2f, size.height - arcInset * 2f)
                    val centerAngle = if (reduced) 0f else bezelSweep

                    drawArc(
                        color = Color.White.copy(alpha = 0.14f),
                        startAngle = -68f,
                        sweepAngle = 136f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = accent.copy(alpha = 0.95f),
                        startAngle = centerAngle - 24f,
                        sweepAngle = 48f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 6.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                    val rad = Math.toRadians(centerAngle.toDouble())
                    val r = size.minDimension * 0.5f - arcInset
                    val bx = cx + (cos(rad) * r).toFloat()
                    val by = cy + (sin(rad) * r).toFloat()
                    drawCircle(Color.White, radius = 4.5.dp.toPx(), center = Offset(bx, by))
                }
            }
            else -> Unit
        }
    }
}

// =================================================================================================
// ACT 1: WELCOME (iOS / One UI Signature Animated Opening)
// =================================================================================================

@Composable
private fun OobeWelcomeAct(
    isPhone: Boolean,
    accent: Color,
    reduced: Boolean,
    onContinue: () -> Unit,
) {
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }

    val inf = rememberInfiniteTransition(label = "welcome-rings")
    val ringPulse by inf.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(2_400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "welcome-ring-pulse",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (revealed) 1f else 0.72f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 240f),
        label = "welcome-icon-scale",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
    ) {
        OobeAuroraBackdrop(accent = accent, reduced = reduced, dimAlpha = 0.94f)

        if (isPhone) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 28.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Spacer(Modifier.height(12.dp))

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Box(
                        modifier = Modifier.size(154.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            val s = if (reduced) 1f else ringPulse
                            drawCircle(
                                color = accent.copy(alpha = 0.14f),
                                radius = size.minDimension * 0.48f * s,
                            )
                            drawCircle(
                                color = accent.copy(alpha = 0.28f),
                                radius = size.minDimension * 0.39f * s,
                                style = Stroke(width = 1.6.dp.toPx()),
                            )
                        }
                        Image(
                            painter = painterResource(id = R.drawable.ic_about_app_icon),
                            contentDescription = "云腕音乐",
                            modifier = Modifier
                                .size(94.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                }
                                .clip(CircleShape)
                                .border(1.5.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    }

                    AnimatedVisibility(
                        visible = revealed,
                        enter = fadeIn(tween(420, delayMillis = 120)) + scaleIn(tween(420, delayMillis = 120), initialScale = 0.94f),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "CLOUDWRIST MUSIC",
                                fontSize = 11.5.sp,
                                letterSpacing = 2.4.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = accent,
                            )
                            Text(
                                text = "欢迎使用云腕音乐",
                                fontSize = 30.sp,
                                lineHeight = 36.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "融合逐字物理歌词、莫奈流光与双端互联的\n全新流体音乐体验",
                                fontSize = 14.5.sp,
                                lineHeight = 22.sp,
                                color = Color.White.copy(alpha = 0.72f),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = revealed,
                    enter = fadeIn(tween(420, delayMillis = 260)),
                ) {
                    Button(
                        onClick = onContinue,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 360.dp)
                            .height(52.dp),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text("开始了解", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            // Native Circular Wear OS Welcome Screen (One UI Watch / Apple Watch Hello style)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Spacer(Modifier.height(2.dp))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(modifier = Modifier.size(66.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val s = if (reduced) 1f else ringPulse
                            drawCircle(accent.copy(alpha = 0.18f), radius = size.minDimension * 0.48f * s)
                            drawCircle(
                                accent.copy(alpha = 0.42f),
                                radius = size.minDimension * 0.41f * s,
                                style = Stroke(width = 1.4.dp.toPx()),
                            )
                        }
                        Image(
                            painter = painterResource(id = R.drawable.ic_about_app_icon),
                            contentDescription = "云腕音乐",
                            modifier = Modifier
                                .size(46.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                }
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    Text(
                        text = "欢迎使用云腕音乐",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "腕间流光与逐字歌词体验",
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                    )
                }
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(accent)
                        .clickable { onContinue() }
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "开始了解",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}

// =================================================================================================
// ACT 2: APP SHOWCASE ("What's New" — iOS Staggered Cascade / Watch Native Carousel)
// =================================================================================================

@Composable
private fun OobeShowcaseAct(
    isPhone: Boolean,
    accent: Color,
    reduced: Boolean,
    onStartTutorial: () -> Unit,
    onSkipToFinale: () -> Unit,
) {
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
    ) {
        OobeAuroraBackdrop(accent = accent, reduced = reduced, dimAlpha = 0.94f)

        if (isPhone) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp)
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "认识云腕音乐",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = "每一处细节，都为沉浸聆听与跨端默契而打磨",
                        fontSize = 13.5.sp,
                        color = Color.White.copy(alpha = 0.68f),
                    )
                    Spacer(Modifier.height(4.dp))

                    AppHighlights.forEachIndexed { idx, item ->
                        AnimatedVisibility(
                            visible = revealed,
                            enter = fadeIn(tween(340, delayMillis = 90 + idx * 90)) +
                                slideInHorizontally(spring(dampingRatio = 0.84f, stiffness = 280f)) { it / 8 },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(22.dp))
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(item.tint.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(item.icon, null, Modifier.size(23.dp), tint = item.tint)
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = item.title,
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                    )
                                    Text(
                                        text = item.subtitle,
                                        fontSize = 12.5.sp,
                                        lineHeight = 18.sp,
                                        color = Color.White.copy(alpha = 0.74f),
                                    )
                                }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp).padding(top = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onStartTutorial,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text("进入 3 步实操教程", fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "跳过实操，直接前往完成页",
                        fontSize = 12.5.sp,
                        color = Color.White.copy(alpha = 0.62f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { onSkipToFinale() }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
        } else {
            // Native Wear OS Circular Auto-Stepping Feature Showcase (1 spotlight highlight at a time!)
            var featIdx by remember { mutableIntStateOf(0) }
            val currentFeat = AppHighlights[featIdx.coerceIn(0, AppHighlights.lastIndex)]
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    AppHighlights.indices.forEach { i ->
                        val active = i == featIdx
                        val w by animateDpAsState(if (active) 14.dp else 5.dp, spring(0.8f, 340f), label = "wf-$i")
                        Box(
                            modifier = Modifier
                                .height(4.dp)
                                .width(w)
                                .clip(CircleShape)
                                .background(if (active) currentFeat.tint else Color.White.copy(alpha = 0.28f)),
                        )
                    }
                }

                AnimatedContent(
                    targetState = featIdx,
                    transitionSpec = {
                        if (reduced) {
                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        } else {
                            (slideInHorizontally(spring(0.84f, 300f)) { it / 3 } + fadeIn(tween(240))) togetherWith
                                (slideOutHorizontally(tween(180)) { -it / 3 } + fadeOut(tween(150)))
                        }
                    },
                    label = "watch-showcase-card",
                ) { idx ->
                    val f = AppHighlights[idx.coerceIn(0, AppHighlights.lastIndex)]
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(f.tint.copy(alpha = 0.22f))
                                .border(1.2.dp, f.tint.copy(alpha = 0.55f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(f.icon, null, Modifier.size(25.dp), tint = f.tint)
                        }
                        Text(
                            text = f.title,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                        Text(
                            text = f.watchSubtitle,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                            color = Color.White.copy(alpha = 0.78f),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable { onSkipToFinale() }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("跳过", fontSize = 11.sp, color = Color.White.copy(alpha = 0.86f))
                    }
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(accent)
                            .clickable {
                                if (featIdx < AppHighlights.lastIndex) {
                                    featIdx++
                                } else {
                                    onStartTutorial()
                                }
                            }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (featIdx < AppHighlights.lastIndex) "下一个" else "手势教程",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
            }
        }
    }
}

// =================================================================================================
// ACT 4: GRAND FINALE + DISCLAIMER (One UI / iOS "You're All Set" + Fused First-Launch Disclaimer)
// =================================================================================================

@Composable
private fun OobeFinaleAct(
    isPhone: Boolean,
    accent: Color,
    reduced: Boolean,
    includeDisclaimer: Boolean,
    onComplete: (dontShowDisclaimerAgain: Boolean) -> Unit,
) {
    var ringProgressTarget by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { ringProgressTarget = 1f }
    val ringSweep by animateFloatAsState(
        targetValue = ringProgressTarget * 360f,
        animationSpec = tween(durationMillis = if (reduced) 0 else 720, easing = FastOutSlowInEasing),
        label = "finale-ring-sweep",
    )
    var dontShowAgain by remember { mutableStateOf(true) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
    ) {
        OobeAuroraBackdrop(accent = accent, reduced = reduced, dimAlpha = 0.95f)

        if (isPhone) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp)
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Spacer(Modifier.height(6.dp))
                    Box(modifier = Modifier.size(78.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            drawCircle(accent.copy(alpha = 0.14f))
                            drawArc(
                                color = accent,
                                startAngle = -90f,
                                sweepAngle = ringSweep,
                                useCenter = false,
                                style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                    Text(
                        text = "一切就绪",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = if (includeDisclaimer) {
                            "你已掌握核心操作。开启前请确认下方免责声明，之后随时可在「设置 → 关于与反馈」独立查看。"
                        } else {
                            "教程已全部完成！随时可在「设置 → 关于与反馈」重新体验本引导。"
                        },
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = Color.White.copy(alpha = 0.74f),
                        textAlign = TextAlign.Center,
                    )

                    if (includeDisclaimer) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(Color.White.copy(alpha = 0.06f))
                                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(22.dp))
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.Gavel, null, Modifier.size(17.dp), tint = accent)
                                Text("免责声明", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                            DisclaimerSections.forEach { sec ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(sec.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.94f))
                                    Text(sec.body, fontSize = 12.sp, lineHeight = 17.5.sp, color = Color.White.copy(alpha = 0.70f))
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { dontShowAgain = !dontShowAgain }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(19.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (dontShowAgain) accent else Color.Transparent)
                                        .border(
                                            1.5.dp,
                                            if (dontShowAgain) accent else Color.White.copy(alpha = 0.45f),
                                            RoundedCornerShape(6.dp),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (dontShowAgain) {
                                        Icon(Icons.Rounded.Check, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onPrimary)
                                    }
                                }
                                Spacer(Modifier.width(9.dp))
                                Text("以后启动不再显示免责声明", fontSize = 12.5.sp, color = Color.White.copy(alpha = 0.86f))
                            }
                        }
                    }
                }

                Button(
                    onClick = { onComplete(dontShowAgain) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp)
                        .padding(top = 12.dp)
                        .height(52.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text(
                        text = if (includeDisclaimer) "我已知晓，开启云腕音乐" else "开始听歌",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        } else {
            // Native Wear OS Circular Finale + Scrollable Disclaimer
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawCircle(accent.copy(alpha = 0.16f))
                        drawArc(
                            color = accent,
                            startAngle = -90f,
                            sweepAngle = ringSweep,
                            useCenter = false,
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                    Icon(Icons.Rounded.Check, null, Modifier.size(23.dp), tint = accent)
                }
                Text(
                    text = "一切就绪",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = if (includeDisclaimer) "下滑阅读免责声明后开启" else "设置中可随时重看教程",
                    fontSize = 10.5.sp,
                    color = accent,
                    textAlign = TextAlign.Center,
                )

                if (includeDisclaimer) {
                    DisclaimerSections.forEach { sec ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(sec.title, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text(sec.body, fontSize = 10.sp, lineHeight = 14.sp, color = Color.White.copy(alpha = 0.74f))
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable { dontShowAgain = !dontShowAgain }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = if (dontShowAgain) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (dontShowAgain) accent else Color.White.copy(alpha = 0.55f),
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("以后启动不再显示", fontSize = 10.5.sp, color = Color.White.copy(alpha = 0.88f))
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(accent)
                        .clickable { onComplete(dontShowAgain) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (includeDisclaimer) "同意并开始听歌" else "开始听歌",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

// =================================================================================================
// MAIN 4-ACT OOBE ORCHESTRATOR: Welcome -> Showcase -> Live Tutorial -> Finale (+ Disclaimer)
// =================================================================================================

@Composable
internal fun OnboardingGuideOverlay(
    isPhone: Boolean,
    includeDisclaimer: Boolean,
    currentHomePage: Int,
    currentVolume: Float,
    libraryNetEaseMode: Boolean,
    onNavigateHomePage: (Int) -> Unit,
    onDisclaimerConfirmed: (dontShowAgain: Boolean) -> Unit,
    onFinish: () -> Unit,
) {
    val steps = if (isPhone) PhoneTutorialSteps else WatchTutorialSteps
    var act by remember { mutableStateOf(OnboardingAct.WELCOME) }
    var stepIndex by remember { mutableIntStateOf(0) }
    var direction by remember { mutableIntStateOf(1) }
    var goalCompletedForStep by remember { mutableIntStateOf(-1) }
    var confettiBurstKey by remember { mutableIntStateOf(0) }
    var confettiOrigin by remember { mutableStateOf<Offset?>(null) }
    var finishing by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf(false) }

    val haptics = rememberWatchHaptics()
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val registry = LocalOnboardingTargets.current
    val currentStep = steps[stepIndex.coerceIn(0, steps.lastIndex)]
    val accent = MaterialTheme.colorScheme.primary
    val goalDone = goalCompletedForStep == stepIndex

    LaunchedEffect(Unit) { entered = true }

    DisposableEffect(registry) {
        registry?.active = true
        onDispose {
            registry?.active = false
            registry?.targets?.clear()
        }
    }

    // Drive HomePager only during Act 3 (TUTORIAL), and return to Player (page 1) on FINALE
    LaunchedEffect(act, stepIndex) {
        when (act) {
            OnboardingAct.TUTORIAL -> onNavigateHomePage(currentStep.targetPage)
            OnboardingAct.FINALE -> onNavigateHomePage(1)
            else -> Unit
        }
    }

    val rawSpotlight = if (act == OnboardingAct.TUTORIAL) currentStep.targetId?.let { registry?.targets?.get(it) } else null
    val padPx = with(density) { (if (isPhone) 8.dp else 5.dp).toPx() }
    val spotlightRect = rawSpotlight?.let {
        Rect(
            left = (it.left - padPx).coerceAtLeast(0f),
            top = (it.top - padPx).coerceAtLeast(0f),
            right = it.right + padPx,
            bottom = it.bottom + padPx,
        )
    }

    var lastValidSpotlight by remember { mutableStateOf<Rect?>(null) }
    if (spotlightRect != null) lastValidSpotlight = spotlightRect
    val apertureTarget = spotlightRect ?: lastValidSpotlight
    val morphSpring = remember { spring<Float>(dampingRatio = 0.86f, stiffness = 240f) }
    val animLeft by animateFloatAsState(apertureTarget?.left ?: 0f, morphSpring, label = "hole-l")
    val animTop by animateFloatAsState(apertureTarget?.top ?: 0f, morphSpring, label = "hole-t")
    val animRight by animateFloatAsState(apertureTarget?.right ?: 0f, morphSpring, label = "hole-r")
    val animBottom by animateFloatAsState(apertureTarget?.bottom ?: 0f, morphSpring, label = "hole-b")
    val holeVis by animateFloatAsState(
        targetValue = if (spotlightRect != null) 1f else 0f,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "hole-vis",
    )
    val scrimTargetAlpha = when {
        finishing || !entered -> 0f
        spotlightRect != null -> if (isPhone) 0.70f else 0.68f
        !isPhone && (currentStep.goal == OnboardingInteractiveGoal.WATCH_SWIPE_PAGE ||
            currentStep.goal == OnboardingInteractiveGoal.WATCH_ROTARY_VOLUME) -> 0.54f
        currentStep.targetPage == 2 -> if (isPhone) 0.34f else 0.24f
        else -> 0.52f
    }
    val scrimAlpha by animateFloatAsState(
        targetValue = scrimTargetAlpha,
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "scrim-alpha",
    )
    val overlayAlpha by animateFloatAsState(
        targetValue = if (entered && !finishing) 1f else 0f,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "overlay-alpha",
    )

    // Real hands-on completion detectors during TUTORIAL + silky auto-advance
    var baselineNetEase by remember(act, stepIndex) { mutableStateOf(libraryNetEaseMode) }
    var baselineWatchPage by remember(act, stepIndex) { mutableIntStateOf(currentStep.targetPage) }
    var baselineVolume by remember(act, stepIndex) { mutableFloatStateOf(currentVolume) }
    var watchStepReady by remember(act, stepIndex) { mutableStateOf(false) }

    LaunchedEffect(act, stepIndex) {
        if (act == OnboardingAct.TUTORIAL) {
            watchStepReady = false
            delay(360L)
            baselineWatchPage = currentHomePage
            baselineVolume = currentVolume
            watchStepReady = true
        }
    }

    fun advanceTutorialStep() {
        if (stepIndex < steps.lastIndex) {
            direction = 1
            stepIndex++
        } else {
            act = OnboardingAct.FINALE
        }
    }

    LaunchedEffect(libraryNetEaseMode, act, stepIndex) {
        if (act == OnboardingAct.TUTORIAL &&
            currentStep.goal == OnboardingInteractiveGoal.TOGGLE_SOURCE &&
            !goalDone &&
            libraryNetEaseMode != baselineNetEase
        ) {
            goalCompletedForStep = stepIndex
            confettiOrigin = spotlightRect?.center
            confettiBurstKey++
            haptics.confirm()
            val doneIdx = stepIndex
            delay(1_050L)
            if (act == OnboardingAct.TUTORIAL && stepIndex == doneIdx && !finishing) {
                advanceTutorialStep()
            }
        }
    }
    LaunchedEffect(currentHomePage, act, stepIndex, watchStepReady) {
        if (act != OnboardingAct.TUTORIAL || goalDone) return@LaunchedEffect
        if (currentStep.goal == OnboardingInteractiveGoal.SWITCH_TO_LYRICS && currentHomePage == 2) {
            goalCompletedForStep = stepIndex
            confettiOrigin = spotlightRect?.center
            confettiBurstKey++
            haptics.confirm()
            val doneIdx = stepIndex
            delay(1_000L)
            if (act == OnboardingAct.TUTORIAL && stepIndex == doneIdx && !finishing) {
                advanceTutorialStep()
            }
        } else if (currentStep.goal == OnboardingInteractiveGoal.WATCH_SWIPE_PAGE &&
            watchStepReady &&
            currentHomePage != baselineWatchPage
        ) {
            goalCompletedForStep = stepIndex
            confettiOrigin = null
            confettiBurstKey++
            haptics.confirm()
            val doneIdx = stepIndex
            delay(950L)
            if (act == OnboardingAct.TUTORIAL && stepIndex == doneIdx && !finishing) {
                advanceTutorialStep()
            }
        }
    }
    LaunchedEffect(currentVolume, act, stepIndex, watchStepReady) {
        if (act == OnboardingAct.TUTORIAL &&
            currentStep.goal == OnboardingInteractiveGoal.WATCH_ROTARY_VOLUME &&
            watchStepReady &&
            !goalDone &&
            abs(currentVolume - baselineVolume) >= 0.01f
        ) {
            goalCompletedForStep = stepIndex
            confettiOrigin = null
            confettiBurstKey++
            haptics.confirm()
            val doneIdx = stepIndex
            delay(950L)
            if (act == OnboardingAct.TUTORIAL && stepIndex == doneIdx && !finishing) {
                advanceTutorialStep()
            }
        }
    }

    val pulseAlpha = if (!reduced && spotlightRect != null) {
        rememberInfiniteTransition(label = "spotlight-pulse").animateFloat(
            initialValue = 0.50f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(1_050, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "spotlight-ring-alpha",
        ).value
    } else 0.85f

    LaunchedEffect(finishing) {
        if (finishing) {
            delay(460L)
            onFinish()
        }
    }

    BackHandler {
        when (act) {
            OnboardingAct.WELCOME -> if (!includeDisclaimer) {
                haptics.tap()
                finishing = true
            }
            OnboardingAct.SHOWCASE -> {
                haptics.tap()
                act = OnboardingAct.WELCOME
            }
            OnboardingAct.TUTORIAL -> {
                haptics.tap()
                if (stepIndex > 0) {
                    direction = -1
                    stepIndex--
                } else {
                    act = OnboardingAct.SHOWCASE
                }
            }
            OnboardingAct.FINALE -> {
                haptics.tap()
                act = OnboardingAct.TUTORIAL
                stepIndex = steps.lastIndex
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha },
    ) {
        val totalW = with(density) { maxWidth.toPx() }
        val totalH = with(density) { maxHeight.toPx() }

        AnimatedContent(
            targetState = act,
            transitionSpec = {
                if (reduced) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    (fadeIn(tween(340, easing = FastOutSlowInEasing)) +
                        scaleIn(tween(340, easing = FastOutSlowInEasing), initialScale = 0.96f)) togetherWith
                        (fadeOut(tween(220)) + scaleOut(tween(220), targetScale = 1.03f))
                }
            },
            label = "oobe-act-transition",
        ) { currentAct ->
            when (currentAct) {
                OnboardingAct.WELCOME -> {
                    OobeWelcomeAct(
                        isPhone = isPhone,
                        accent = accent,
                        reduced = reduced,
                        onContinue = {
                            haptics.tap()
                            act = OnboardingAct.SHOWCASE
                        },
                    )
                }

                OnboardingAct.SHOWCASE -> {
                    OobeShowcaseAct(
                        isPhone = isPhone,
                        accent = accent,
                        reduced = reduced,
                        onStartTutorial = {
                            haptics.tap()
                            stepIndex = 0
                            goalCompletedForStep = -1
                            act = OnboardingAct.TUTORIAL
                        },
                        onSkipToFinale = {
                            haptics.tap()
                            act = OnboardingAct.FINALE
                        },
                    )
                }

                OnboardingAct.TUTORIAL -> {
                    Box(Modifier.fillMaxSize()) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
                        ) {
                            if (!isPhone && currentStep.targetPage == 2) {
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to Color.Black.copy(alpha = 0.14f),
                                            0.48f to Color.Black.copy(alpha = 0.18f),
                                            0.74f to Color.Black.copy(alpha = 0.72f),
                                            1.0f to Color.Black.copy(alpha = 0.90f),
                                        ),
                                    ),
                                )
                            } else {
                                drawRect(Color.Black.copy(alpha = scrimAlpha))
                            }
                            if (holeVis > 0.02f && animRight - animLeft > 2f && animBottom - animTop > 2f) {
                                val w = animRight - animLeft
                                val h = animBottom - animTop
                                val radius = (h * 0.46f).coerceIn(18.dp.toPx(), 28.dp.toPx())
                                drawRoundRect(
                                    color = Color.Black.copy(alpha = holeVis),
                                    topLeft = Offset(animLeft, animTop),
                                    size = Size(w, h),
                                    cornerRadius = CornerRadius(radius, radius),
                                    blendMode = BlendMode.DstOut,
                                )
                                drawRoundRect(
                                    color = accent.copy(alpha = pulseAlpha * holeVis * 0.32f),
                                    topLeft = Offset(animLeft - 3.dp.toPx(), animTop - 3.dp.toPx()),
                                    size = Size(w + 6.dp.toPx(), h + 6.dp.toPx()),
                                    cornerRadius = CornerRadius(radius + 3.dp.toPx(), radius + 3.dp.toPx()),
                                    style = Stroke(width = (if (isPhone) 5.dp else 3.5.dp).toPx()),
                                )
                                drawRoundRect(
                                    color = accent.copy(alpha = pulseAlpha * holeVis),
                                    topLeft = Offset(animLeft, animTop),
                                    size = Size(w, h),
                                    cornerRadius = CornerRadius(radius, radius),
                                    style = Stroke(width = (if (isPhone) 2.2.dp else 1.8.dp).toPx()),
                                )
                            }
                        }

                        val isWatchLiveGesture = !isPhone && (
                            currentStep.goal == OnboardingInteractiveGoal.WATCH_SWIPE_PAGE ||
                                currentStep.goal == OnboardingInteractiveGoal.WATCH_ROTARY_VOLUME
                            )
                        if (!isWatchLiveGesture) {
                            SpotlightTouchGuard(
                                holeRect = spotlightRect,
                                totalWidthPx = totalW,
                                totalHeightPx = totalH,
                            )
                        }

                        if (isPhone) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .statusBarsPadding()
                                    .padding(horizontal = 20.dp, vertical = 10.dp)
                                    .fillMaxWidth()
                                    .widthIn(max = 520.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color.Black.copy(alpha = 0.62f))
                                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.ic_about_app_icon),
                                        contentDescription = "云腕音乐",
                                        modifier = Modifier.size(20.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                    Text(
                                        "实操教程 (${stepIndex + 1}/${steps.size})",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color.Black.copy(alpha = 0.56f))
                                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                                        .clickable {
                                            haptics.tap()
                                            act = OnboardingAct.FINALE
                                        }
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                ) {
                                    Text("跳过教程", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.88f))
                                }
                            }

                            val cardAlign = if (currentStep.alignBottom) Alignment.BottomCenter else Alignment.TopCenter
                            val cardPad = if (currentStep.alignBottom) {
                                PaddingValues(start = 20.dp, end = 20.dp, bottom = 22.dp)
                            } else {
                                PaddingValues(start = 20.dp, end = 20.dp, top = 62.dp)
                            }
                            Box(
                                modifier = Modifier
                                    .align(cardAlign)
                                    .then(if (currentStep.alignBottom) Modifier.navigationBarsPadding() else Modifier.statusBarsPadding())
                                    .padding(cardPad)
                                    .fillMaxWidth()
                                    .widthIn(max = 520.dp)
                                    .clip(RoundedCornerShape(30.dp))
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                                                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f),
                                            ),
                                        ),
                                    )
                                    .border(
                                        width = 1.dp,
                                        brush = Brush.verticalGradient(
                                            colors = listOf(Color.White.copy(alpha = 0.24f), accent.copy(alpha = 0.36f)),
                                        ),
                                        shape = RoundedCornerShape(30.dp),
                                    )
                                    .animateContentSize(
                                        animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow),
                                    )
                                    .padding(horizontal = 20.dp, vertical = 18.dp),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    AnimatedContent(
                                        targetState = stepIndex,
                                        transitionSpec = {
                                            if (reduced) {
                                                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                            } else {
                                                (slideInHorizontally(spring(0.86f, 320f)) { direction * it / 6 } +
                                                    fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                                                    scaleIn(tween(240), initialScale = 0.97f)) togetherWith
                                                    (slideOutHorizontally(tween(180)) { -direction * it / 6 } +
                                                        fadeOut(tween(160)) +
                                                        scaleOut(tween(160), targetScale = 0.97f))
                                            }
                                        },
                                        label = "phone-tutorial-step",
                                    ) { idx ->
                                        val s = steps[idx.coerceIn(0, steps.lastIndex)]
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(38.dp)
                                                        .clip(CircleShape)
                                                        .background(accent.copy(alpha = 0.20f)),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(s.icon, null, Modifier.size(20.dp), tint = accent)
                                                }
                                                Column {
                                                    Text(s.badge, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = accent)
                                                    Text(s.title, fontSize = 17.5.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                                }
                                            }
                                            Text(s.description, fontSize = 13.5.sp, lineHeight = 20.sp, color = Color.White.copy(alpha = 0.90f))
                                            AnimatedVisibility(
                                                visible = goalDone && s.praiseText.isNotBlank(),
                                                enter = expandVertically(spring(0.8f, 340f)) + fadeIn(tween(220)) + scaleIn(tween(240), initialScale = 0.94f),
                                                exit = shrinkVertically() + fadeOut(tween(140)),
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .background(accent.copy(alpha = 0.22f))
                                                        .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp), tint = accent)
                                                    Text(s.praiseText, fontSize = 12.5.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                                }
                                            }
                                            AnimatedVisibility(
                                                visible = !goalDone && !s.actionHint.isNullOrBlank(),
                                                enter = fadeIn(tween(200)),
                                                exit = shrinkVertically() + fadeOut(tween(150)),
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .background(Color.White.copy(alpha = 0.08f))
                                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                                ) {
                                                    Icon(Icons.Rounded.TouchApp, null, Modifier.size(16.dp), tint = accent)
                                                    Text(s.actionHint.orEmpty(), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = accent)
                                                }
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            steps.indices.forEach { i ->
                                                val active = i == stepIndex
                                                val pillWidth by animateDpAsState(if (active) 22.dp else 6.dp, spring(0.8f, 340f), label = "dot-w-$i")
                                                Box(
                                                    modifier = Modifier
                                                        .height(6.dp)
                                                        .width(pillWidth)
                                                        .clip(CircleShape)
                                                        .background(if (active) accent else Color.White.copy(alpha = 0.26f)),
                                                )
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            if (stepIndex > 0) {
                                                FilledTonalButton(
                                                    onClick = {
                                                        haptics.tap()
                                                        direction = -1
                                                        stepIndex--
                                                    },
                                                    modifier = Modifier.height(40.dp),
                                                    shape = RoundedCornerShape(999.dp),
                                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                                ) {
                                                    Text("上一步", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                            Button(
                                                onClick = {
                                                    haptics.tap()
                                                    advanceTutorialStep()
                                                },
                                                modifier = Modifier.height(40.dp),
                                                shape = RoundedCornerShape(999.dp),
                                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = accent,
                                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                                ),
                                            ) {
                                                Text(
                                                    if (stepIndex == steps.lastIndex) "完成教程" else "下一步",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            // Wear OS Native Circular Gesture Tutorial
                            WatchGestureVisualCanvas(
                                goal = currentStep.goal,
                                accent = accent,
                                goalDone = goalDone,
                                reduced = reduced,
                            )

                            if (spotlightRect == null) {
                                Row(
                                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    steps.indices.forEach { i ->
                                        val active = i == stepIndex
                                        val dotW by animateDpAsState(if (active) 14.dp else 5.dp, spring(0.8f, 340f), label = "wdot-$i")
                                        Box(
                                            modifier = Modifier
                                                .height(4.dp)
                                                .width(dotW)
                                                .clip(CircleShape)
                                                .background(if (active) accent else Color.White.copy(alpha = 0.28f)),
                                        )
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                AnimatedContent(
                                    targetState = Triple(stepIndex, goalDone, currentStep.title),
                                    transitionSpec = {
                                        if (reduced) {
                                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                        } else {
                                            (fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                                                scaleIn(tween(240), initialScale = 0.94f)) togetherWith
                                                fadeOut(tween(150))
                                        }
                                    },
                                    label = "watch-native-caption",
                                ) { (idx, done, _) ->
                                    val s = steps[idx.coerceIn(0, steps.lastIndex)]
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        if (done && s.praiseText.isNotBlank()) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(accent.copy(alpha = 0.26f))
                                                    .border(1.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                                            ) {
                                                Icon(Icons.Rounded.CheckCircle, null, Modifier.size(14.dp), tint = accent)
                                                Text(s.praiseText, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                                            }
                                        } else {
                                            Text(s.title, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center, maxLines = 1)
                                            Text(
                                                s.actionHint ?: s.description,
                                                fontSize = 11.sp,
                                                lineHeight = 14.sp,
                                                color = if (s.actionHint != null) accent else Color.White.copy(alpha = 0.80f),
                                                textAlign = TextAlign.Center,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.padding(top = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .height(30.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color.White.copy(alpha = 0.14f))
                                            .clickable {
                                                haptics.tap()
                                                act = OnboardingAct.FINALE
                                            }
                                            .padding(horizontal = 13.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("跳过", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.86f))
                                    }
                                    Box(
                                        modifier = Modifier
                                            .height(30.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(accent)
                                            .clickable {
                                                haptics.tap()
                                                advanceTutorialStep()
                                            }
                                            .padding(horizontal = 16.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            if (stepIndex == steps.lastIndex) "完成" else "下一步",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OnboardingAct.FINALE -> {
                    OobeFinaleAct(
                        isPhone = isPhone,
                        accent = accent,
                        reduced = reduced,
                        includeDisclaimer = includeDisclaimer,
                        onComplete = { dontShowDisclaimerAgain ->
                            if (includeDisclaimer) {
                                onDisclaimerConfirmed(dontShowDisclaimerAgain)
                            }
                            confettiOrigin = null
                            confettiBurstKey++
                            haptics.confirm()
                            finishing = true
                        },
                    )
                }
            }
        }

        // Celebration particle confetti burst on top of all acts
        ConfettiBurstOverlay(burstKey = confettiBurstKey, origin = confettiOrigin)
    }
}
