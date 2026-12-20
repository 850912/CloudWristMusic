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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
                kotlin.math.abs(prev.left - rect.left) > 1f ||
                kotlin.math.abs(prev.top - rect.top) > 1f ||
                kotlin.math.abs(prev.width - rect.width) > 1f ||
                kotlin.math.abs(prev.height - rect.height) > 1f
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

internal enum class OnboardingInteractiveGoal {
    NONE,
    TOGGLE_SOURCE,
    SWITCH_TO_LYRICS,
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

private val PhoneOnboardingSteps = listOf(
    OnboardingStep(
        targetPage = 0,
        targetId = "source_toggle",
        goal = OnboardingInteractiveGoal.TOGGLE_SOURCE,
        badge = "1/5 · 互动体验：切换音源",
        title = "一键切换本地与网易云",
        description = "上方高亮区域就是曲库切换栏。点击「网易云音乐」或「本地音乐」即可随时在本地曲库与网易云歌单间无缝切换。",
        actionHint = "直接点击上方高亮的音源切换栏试试",
        praiseText = "太棒了！曲库切换成功 🎉 即将进入下一步",
        icon = Icons.Rounded.LibraryMusic,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 1,
        badge = "2/5 · 真实页面：播放页",
        title = "莫奈流光与专业播放控制",
        description = "未播放时封面展示云腕音乐图标，流光背景实时取色自手机壁纸；播放歌曲后自动提取专辑封面莫奈配色。下方「音量」与「选项」可调 10 段均衡器、人声消音与定时关闭。",
        icon = Icons.Rounded.PlayCircle,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 1,
        targetId = "phone_dock",
        goal = OnboardingInteractiveGoal.SWITCH_TO_LYRICS,
        badge = "3/5 · 互动体验：液态玻璃底栏",
        title = "点击底栏切换歌词页",
        description = "下方高亮的是液态玻璃底部导航栏，集成了资料库、播放页与歌词页三个入口。",
        actionHint = "直接点击下方高亮底栏最右侧的「歌词」",
        praiseText = "干得漂亮！丝滑切换到了歌词页 ✨",
        icon = Icons.Rounded.TouchApp,
        alignBottom = false,
    ),
    OnboardingStep(
        targetPage = 2,
        badge = "4/5 · 真实页面：逐字歌词演示",
        title = "AMLL 弹簧歌词与自由调校",
        description = "上方正在实时演示逐字扫光与弹簧滚动。轻点任意歌词可跳转进度；长按歌词打开「歌词调校」，支持 -5.0s ~ +5.0s 同步偏移、双语/音译与 5 种 AMLL 弹簧动效。",
        icon = Icons.Rounded.Lyrics,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 1,
        badge = "5/5 · 双端互联：准备就绪",
        title = "手机 ↔ 手表无线同步",
        description = "同一 Wi-Fi 下自动同步听歌统计、红心收藏与离线曲库，并支持一键接力播放到手表。之后随时可在「设置 → 再次查看新手引导」重新体验。",
        icon = Icons.Rounded.Sync,
        alignBottom = true,
    ),
)

private val WatchOnboardingSteps = listOf(
    OnboardingStep(
        targetPage = 1,
        badge = "1/4 · 播放页",
        title = "左右滑切页 · 表圈控音",
        description = "左右滑动切换「资料库 / 播放 / 歌词」。滑动虚拟表圈或表冠可直接调音量，三星手表会呼出原生表缘弧形音量条。",
        icon = Icons.Rounded.Watch,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 0,
        targetId = "source_toggle",
        goal = OnboardingInteractiveGoal.TOGGLE_SOURCE,
        badge = "2/4 · 互动：切音源",
        title = "点按上方切换曲库",
        description = "高亮处是音源切换按钮，可在本地音乐与网易云之间一键切换。",
        actionHint = "直接点一下上方高亮按钮",
        praiseText = "太棒了！切换成功 🎉",
        icon = Icons.Rounded.LibraryMusic,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 2,
        badge = "3/4 · 歌词演示",
        title = "逐字歌词与长按调校",
        description = "背景正在演示逐字扫光歌词。转动表圈浏览歌词，轻点跳转进度；长按可微调同步偏移并开关翻译与音译。",
        icon = Icons.Rounded.Lyrics,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 1,
        badge = "4/4 · 准备就绪",
        title = "省电息屏与手机同步",
        description = "在「设备与同步」可开启 OLED 息屏盲操与手机同 Wi-Fi 自动同步。设置里随时可再次查看本教程。",
        icon = Icons.Rounded.Sync,
        alignBottom = true,
    ),
)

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
        List(34) {
            val angle = rng.nextDouble(-PI * 0.95, -PI * 0.05) + rng.nextDouble(-0.35, 0.35)
            val speed = rng.nextFloat() * 440f + 220f
            ConfettiParticle(
                vx = (cos(angle) * speed).toFloat(),
                vy = (sin(angle) * speed - 120f).toFloat(),
                size = rng.nextFloat() * 7f + 5f,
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
                if (t >= 1.15f) active = false
            }
        }
    }
    if (!active) return
    Canvas(Modifier.fillMaxSize()) {
        val cx = origin?.x ?: (size.width * 0.5f)
        val cy = origin?.y ?: (size.height * 0.45f)
        val t = elapsedSec
        val alpha = (1f - ((t - 0.65f) / 0.50f).coerceIn(0f, 1f)).coerceIn(0f, 1f)
        val gravity = 820f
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

/**
 * Blocks touches everywhere EXCEPT inside [holeRect] by placing 4 non-overlapping blocker boxes
 * around the cutout. Because no touch-consuming modifier exists inside [holeRect], Compose hit-testing
 * routes taps inside the spotlight 100% natively to the real button underneath (with full ripple).
 */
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

    // 1. Top strip
    if (top > 0.5f) {
        Box(
            modifier = Modifier
                .offset { IntOffset(0, 0) }
                .size(
                    width = with(density) { totalWidthPx.toDp() },
                    height = with(density) { top.toDp() },
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = noOpClick,
                ),
        )
    }
    // 2. Bottom strip
    val bottomH = (totalHeightPx - bottom).coerceAtLeast(0f)
    if (bottomH > 0.5f) {
        Box(
            modifier = Modifier
                .offset { IntOffset(0, bottom.roundToInt()) }
                .size(
                    width = with(density) { totalWidthPx.toDp() },
                    height = with(density) { bottomH.toDp() },
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = noOpClick,
                ),
        )
    }
    // 3. Left strip beside the hole
    val holeH = (bottom - top).coerceAtLeast(0f)
    if (left > 0.5f && holeH > 0.5f) {
        Box(
            modifier = Modifier
                .offset { IntOffset(0, top.roundToInt()) }
                .size(
                    width = with(density) { left.toDp() },
                    height = with(density) { holeH.toDp() },
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = noOpClick,
                ),
        )
    }
    // 4. Right strip beside the hole
    val rightW = (totalWidthPx - right).coerceAtLeast(0f)
    if (rightW > 0.5f && holeH > 0.5f) {
        Box(
            modifier = Modifier
                .offset { IntOffset(right.roundToInt(), top.roundToInt()) }
                .size(
                    width = with(density) { rightW.toDp() },
                    height = with(density) { holeH.toDp() },
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = noOpClick,
                ),
        )
    }
}

@Composable
internal fun OnboardingGuideOverlay(
    isPhone: Boolean,
    currentHomePage: Int,
    libraryNetEaseMode: Boolean,
    onNavigateHomePage: (Int) -> Unit,
    onFinish: () -> Unit,
) {
    val steps = if (isPhone) PhoneOnboardingSteps else WatchOnboardingSteps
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

    LaunchedEffect(Unit) {
        entered = true
    }

    // Activate target bounds recording only while onboarding is open
    DisposableEffect(registry) {
        registry?.active = true
        onDispose {
            registry?.active = false
            registry?.targets?.clear()
        }
    }

    // Live-navigate the real HomePager behind the spotlight scrim
    LaunchedEffect(stepIndex) {
        onNavigateHomePage(currentStep.targetPage)
    }

    // Resolve live spotlight Rect for the current step
    val rawSpotlight = currentStep.targetId?.let { registry?.targets?.get(it) }
    val padPx = with(density) { (if (isPhone) 8.dp else 5.dp).toPx() }
    val spotlightRect = rawSpotlight?.let {
        Rect(
            left = (it.left - padPx).coerceAtLeast(0f),
            top = (it.top - padPx).coerceAtLeast(0f),
            right = it.right + padPx,
            bottom = it.bottom + padPx,
        )
    }

    // Smooth iOS-style spring morphing for the spotlight aperture & scrim opacity
    var lastValidSpotlight by remember { mutableStateOf<Rect?>(null) }
    if (spotlightRect != null) {
        lastValidSpotlight = spotlightRect
    }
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
        spotlightRect != null -> 0.70f
        currentStep.targetPage == 2 -> 0.36f // Keep demo lyrics vivid & unobstructed!
        else -> 0.52f
    }
    val scrimAlpha by animateFloatAsState(
        targetValue = scrimTargetAlpha,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "scrim-alpha",
    )
    val overlayAlpha by animateFloatAsState(
        targetValue = if (entered && !finishing) 1f else 0f,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "overlay-alpha",
    )

    // Detect real hands-on completion of interactive tasks & smoothly auto-advance like iOS!
    var baselineNetEase by remember(stepIndex) { mutableStateOf(libraryNetEaseMode) }
    LaunchedEffect(libraryNetEaseMode, stepIndex) {
        if (currentStep.goal == OnboardingInteractiveGoal.TOGGLE_SOURCE &&
            !goalDone &&
            libraryNetEaseMode != baselineNetEase
        ) {
            goalCompletedForStep = stepIndex
            confettiOrigin = spotlightRect?.center
            confettiBurstKey++
            haptics.confirm()
            val completedIdx = stepIndex
            delay(1_150L)
            if (stepIndex == completedIdx && stepIndex < steps.lastIndex && !finishing) {
                direction = 1
                stepIndex++
            }
        }
    }
    LaunchedEffect(currentHomePage, stepIndex) {
        if (currentStep.goal == OnboardingInteractiveGoal.SWITCH_TO_LYRICS &&
            !goalDone &&
            currentHomePage == 2
        ) {
            goalCompletedForStep = stepIndex
            confettiOrigin = spotlightRect?.center
            confettiBurstKey++
            haptics.confirm()
            val completedIdx = stepIndex
            delay(1_050L)
            if (stepIndex == completedIdx && stepIndex < steps.lastIndex && !finishing) {
                direction = 1
                stepIndex++
            }
        }
    }

    // Subtle breathing glow on the spotlight ring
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

    fun goNextOrFinish() {
        if (finishing) return
        if (stepIndex < steps.lastIndex) {
            haptics.tap()
            direction = 1
            stepIndex++
        } else {
            finishing = true
            confettiOrigin = null
            confettiBurstKey++
            haptics.confirm()
        }
    }

    LaunchedEffect(finishing) {
        if (finishing) {
            delay(460L)
            onFinish()
        }
    }

    BackHandler {
        if (stepIndex > 0) {
            haptics.tap()
            direction = -1
            stepIndex--
        } else {
            haptics.tap()
            finishing = true
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha },
    ) {
        val totalW = with(density) { maxWidth.toPx() }
        val totalH = with(density) { maxHeight.toPx() }

        // 1. Purely visual offscreen Canvas scrim with silky morphing spotlight cutout + glow ring
        //    (Zero pointerInput on this Canvas so it never interferes with hit-testing!)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
        ) {
            drawRect(Color.Black.copy(alpha = scrimAlpha))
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
                // Soft outer halo
                drawRoundRect(
                    color = accent.copy(alpha = pulseAlpha * holeVis * 0.32f),
                    topLeft = Offset(animLeft - 3.dp.toPx(), animTop - 3.dp.toPx()),
                    size = Size(w + 6.dp.toPx(), h + 6.dp.toPx()),
                    cornerRadius = CornerRadius(radius + 3.dp.toPx(), radius + 3.dp.toPx()),
                    style = Stroke(width = (if (isPhone) 5.dp else 3.5.dp).toPx()),
                )
                // Crisp inner accent hairline
                drawRoundRect(
                    color = accent.copy(alpha = pulseAlpha * holeVis),
                    topLeft = Offset(animLeft, animTop),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(radius, radius),
                    style = Stroke(width = (if (isPhone) 2.2.dp else 1.8.dp).toPx()),
                )
            }
        }

        // 2. 4-Region Touch Guard leaving an ACTUAL empty hole over spotlightRect so taps hit the real button!
        SpotlightTouchGuard(
            holeRect = spotlightRect,
            totalWidthPx = totalW,
            totalHeightPx = totalH,
        )

        if (isPhone) {
            // Top bar: app icon + progress + skip (placed inside status bar safe area, never blocking spotlight)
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
                        "云腕音乐 · 新手引导 (${stepIndex + 1}/${steps.size})",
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
                            finishing = true
                        }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text("跳过", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.88f))
                }
            }

            // iOS-style floating glass coachmark card (morphs smoothly with spring)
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
                            colors = listOf(
                                Color.White.copy(alpha = 0.24f),
                                accent.copy(alpha = 0.36f),
                            ),
                        ),
                        shape = RoundedCornerShape(30.dp),
                    )
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = 0.84f,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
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
                                (slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = 320f)) { direction * it / 6 } +
                                    fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                                    scaleIn(tween(240, easing = FastOutSlowInEasing), initialScale = 0.97f)) togetherWith
                                    (slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { -direction * it / 6 } +
                                        fadeOut(tween(160)) +
                                        scaleOut(tween(160), targetScale = 0.97f))
                            }
                        },
                        label = "phone-onboarding-step",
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
                                    Text(
                                        s.badge,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accent,
                                    )
                                    Text(
                                        s.title,
                                        fontSize = 17.5.sp,
                                        lineHeight = 22.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                    )
                                }
                            }
                            Text(
                                s.description,
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                                color = Color.White.copy(alpha = 0.90f),
                            )
                            AnimatedVisibility(
                                visible = goalDone && s.praiseText.isNotBlank(),
                                enter = expandVertically(spring(dampingRatio = 0.8f, stiffness = 340f)) +
                                    fadeIn(tween(220)) +
                                    scaleIn(tween(240), initialScale = 0.94f),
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
                                    Text(
                                        s.praiseText,
                                        fontSize = 12.5.sp,
                                        lineHeight = 17.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                    )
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
                                    Text(
                                        s.actionHint.orEmpty(),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = accent,
                                    )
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
                                val pillWidth by animateDpAsState(
                                    targetValue = if (active) 22.dp else 6.dp,
                                    animationSpec = spring(dampingRatio = 0.80f, stiffness = 340f),
                                    label = "dot-w-$i",
                                )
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
                                onClick = { goNextOrFinish() },
                                modifier = Modifier.height(40.dp),
                                shape = RoundedCornerShape(999.dp),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accent,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) {
                                Text(
                                    when {
                                        stepIndex == steps.lastIndex -> "开始使用"
                                        goalDone -> "继续下一步"
                                        else -> "下一步"
                                    },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Wear OS round-screen coach-mark card positioned below the spotlight so spotlight is 100% exposed!
            val alignWatchBottom = spotlightRect != null || currentStep.targetPage == 2
            Box(
                modifier = Modifier
                    .align(if (alignWatchBottom) Alignment.BottomCenter else Alignment.Center)
                    .padding(horizontal = 14.dp, vertical = if (alignWatchBottom) 10.dp else 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f))
                    .border(1.dp, accent.copy(alpha = 0.48f), RoundedCornerShape(22.dp))
                    .animateContentSize(spring(dampingRatio = 0.84f, stiffness = 320f))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AnimatedContent(
                        targetState = stepIndex,
                        transitionSpec = {
                            if (reduced) {
                                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                            } else {
                                (slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = 320f)) { direction * it / 5 } +
                                    fadeIn(tween(220))) togetherWith
                                    (slideOutHorizontally(tween(160)) { -direction * it / 5 } + fadeOut(tween(150)))
                            }
                        },
                        label = "watch-onboarding-step",
                    ) { idx ->
                        val s = steps[idx.coerceIn(0, steps.lastIndex)]
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(s.icon, null, Modifier.size(13.dp), tint = accent)
                                Text(
                                    s.badge,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                    maxLines = 1,
                                )
                            }
                            Text(
                                s.title,
                                fontSize = 12.5.sp,
                                lineHeight = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (goalDone && s.praiseText.isNotBlank()) {
                                Text(
                                    s.praiseText,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                )
                            } else {
                                Text(
                                    s.description,
                                    fontSize = 10.sp,
                                    lineHeight = 13.5.sp,
                                    color = Color.White.copy(alpha = 0.88f),
                                    textAlign = TextAlign.Center,
                                    maxLines = if (alignWatchBottom) 3 else 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(0.85f)
                                .height(29.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.12f))
                                .clickable {
                                    haptics.tap()
                                    if (stepIndex > 0) {
                                        direction = -1
                                        stepIndex--
                                    } else {
                                        finishing = true
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (stepIndex > 0) "上一步" else "跳过",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.86f),
                                maxLines = 1,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1.15f)
                                .height(29.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(accent)
                                .clickable { goNextOrFinish() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                when {
                                    stepIndex == steps.lastIndex -> "开始听歌"
                                    goalDone -> "继续"
                                    else -> "下一步"
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // 3. Celebration particle confetti burst on top of everything
        ConfettiBurstOverlay(burstKey = confettiBurstKey, origin = confettiOrigin)
    }
}
