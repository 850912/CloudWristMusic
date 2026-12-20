package com.cloudwrist.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.*
import com.cloudwrist.music.R
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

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
        actionHint = "动手试试：直接点击上方高亮的音源切换栏",
        praiseText = "太棒了！曲库切换成功 🎉 本地与网易云随时一键直达",
        icon = Icons.Rounded.LibraryMusic,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 1,
        badge = "2/5 · 真实页面：播放页",
        title = "莫奈流光与专业播放控制",
        description = "未播放时封面展示云腕音乐图标，流光背景实时取色自手机壁纸；播放歌曲后自动提取专辑封面莫奈配色。下方「音量」与「选项」可调均衡器、人声消音、音质与定时关闭。",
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
        actionHint = "动手试试：点击下方高亮底栏最右侧的「歌词」",
        praiseText = "干得漂亮！丝滑切换到了歌词页 ✨",
        icon = Icons.Rounded.TouchApp,
        alignBottom = false,
    ),
    OnboardingStep(
        targetPage = 2,
        badge = "4/5 · 真实页面：歌词页",
        title = "AMLL 弹簧歌词与自由调校",
        description = "轻点任意一句歌词可直接跳转播放进度；长按歌词即可打开「歌词调校」，支持 -5.0s ~ +5.0s 自由拖动同步偏移、开关双语翻译/音译，并切换 5 种 AMLL 弹簧动效。",
        icon = Icons.Rounded.Lyrics,
        alignBottom = false,
    ),
    OnboardingStep(
        targetPage = 1,
        badge = "5/5 · 双端互联：准备就绪",
        title = "手机 ↔ 手表无线同步",
        description = "同一 Wi-Fi 下可自动同步听歌统计、红心收藏与离线曲库，并支持一键接力播放到手表。之后随时可在「设置 → 再次查看新手引导」重新体验。",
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
        actionHint = "点一下上方高亮按钮试试",
        praiseText = "太棒了！切换成功 🎉",
        icon = Icons.Rounded.LibraryMusic,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 2,
        badge = "3/4 · 歌词页",
        title = "逐字歌词与长按调校",
        description = "转动表圈可浏览歌词，轻点任意句跳转进度；长按歌词可微调歌词同步偏移（±0.1s / ±0.5s）并开关翻译与音译。",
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

    val haptics = rememberWatchHaptics()
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val registry = LocalOnboardingTargets.current
    val currentStep = steps[stepIndex.coerceIn(0, steps.lastIndex)]
    val accent = MaterialTheme.colorScheme.primary
    val goalDone = goalCompletedForStep == stepIndex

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

    // Detect real hands-on completion of interactive tasks!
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
        }
    }

    // Pulsing spotlight ring animation
    val pulseAlpha = if (!reduced && spotlightRect != null) {
        rememberInfiniteTransition(label = "spotlight-pulse").animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = LinearEasing),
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
            delay(520L)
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
            onFinish()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // Pass through touches INSIDE spotlightRect so the user clicks the REAL button underneath!
            .pointerInput(spotlightRect) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val rect = spotlightRect
                        val insideSpotlight = rect != null && event.changes.all { rect.contains(it.position) }
                        if (!insideSpotlight) {
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
            },
    ) {
        // Offscreen Canvas scrim with real transparent spotlight cutout + glowing ring
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
        ) {
            drawRect(Color.Black.copy(alpha = if (spotlightRect != null) 0.72f else 0.58f))
            val r = spotlightRect
            if (r != null) {
                val radius = (r.height * 0.45f).coerceIn(18.dp.toPx(), 28.dp.toPx())
                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = Offset(r.left, r.top),
                    size = Size(r.width, r.height),
                    cornerRadius = CornerRadius(radius, radius),
                    blendMode = BlendMode.Clear,
                )
                drawRoundRect(
                    color = accent.copy(alpha = pulseAlpha),
                    topLeft = Offset(r.left, r.top),
                    size = Size(r.width, r.height),
                    cornerRadius = CornerRadius(radius, radius),
                    style = Stroke(width = (if (isPhone) 2.6.dp else 2.0.dp).toPx()),
                )
            }
        }

        if (isPhone) {
            // Top bar: app icon + progress + skip
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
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
                                onFinish()
                            }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text("跳过", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.88f))
                    }
                }

                // Coach-mark tutorial card positioned away from the spotlight
                val cardAlign = if (currentStep.alignBottom) Alignment.BottomCenter else Alignment.TopCenter
                val cardPad = if (currentStep.alignBottom) PaddingValues(bottom = 12.dp) else PaddingValues(top = 54.dp)
                Box(
                    modifier = Modifier
                        .align(cardAlign)
                        .padding(cardPad)
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f))
                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(28.dp))
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AnimatedContent(
                            targetState = stepIndex,
                            transitionSpec = {
                                if (reduced) {
                                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                } else {
                                    (slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { direction * it / 4 } +
                                        fadeIn(tween(200))) togetherWith
                                        (slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { -direction * it / 4 } +
                                            fadeOut(tween(160)))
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
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(accent.copy(alpha = 0.22f)),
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
                                            fontSize = 17.sp,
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
                                    enter = fadeIn(tween(200)) + scaleIn(tween(240), initialScale = 0.92f),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(accent.copy(alpha = 0.22f))
                                            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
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
                                if (!goalDone && !s.actionHint.isNullOrBlank()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color.White.copy(alpha = 0.08f))
                                            .padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(Icons.Rounded.TouchApp, null, Modifier.size(16.dp), tint = accent)
                                        Text(
                                            s.actionHint,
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
                                    Box(
                                        modifier = Modifier
                                            .height(6.dp)
                                            .width(if (active) 20.dp else 6.dp)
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
            }
        } else {
            // Wear OS round-screen coach-mark card positioned below the spotlight when spotlight is near top!
            val alignWatchBottom = spotlightRect != null
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = if (alignWatchBottom) 10.dp else 12.dp),
                contentAlignment = if (alignWatchBottom) Alignment.BottomCenter else Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f))
                        .border(1.dp, accent.copy(alpha = 0.48f), RoundedCornerShape(22.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(currentStep.icon, null, Modifier.size(13.dp), tint = accent)
                        Text(
                            currentStep.badge,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            maxLines = 1,
                        )
                    }
                    Text(
                        currentStep.title,
                        fontSize = 12.5.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (goalDone && currentStep.praiseText.isNotBlank()) {
                        Text(
                            currentStep.praiseText,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                        )
                    } else {
                        Text(
                            currentStep.description,
                            fontSize = 10.sp,
                            lineHeight = 13.5.sp,
                            color = Color.White.copy(alpha = 0.88f),
                            textAlign = TextAlign.Center,
                            maxLines = if (alignWatchBottom) 3 else 4,
                            overflow = TextOverflow.Ellipsis,
                        )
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
                                        onFinish()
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

        // Celebration particle confetti burst on top of everything
        ConfettiBurstOverlay(burstKey = confettiBurstKey, origin = confettiOrigin)
    }
}
