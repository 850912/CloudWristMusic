package com.cloudwrist.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.*
import com.cloudwrist.music.R

internal data class OnboardingStep(
    val targetPage: Int,
    val badge: String,
    val title: String,
    val description: String,
    val tip: String,
    val icon: ImageVector,
    val alignBottom: Boolean = true,
)

private val PhoneOnboardingSteps = listOf(
    OnboardingStep(
        targetPage = 0,
        badge = "真实页面 · 资料库",
        title = "多音源资料库一览",
        description = "背后正是你的真实资料库页面。顶部可随时在「本地音乐」与「网易云音乐」之间切换，也支持全网聚合搜歌、歌单管理与红心收藏。",
        tip = "提示：右上角可进入设置、听歌统计与全网搜索",
        icon = Icons.Rounded.LibraryMusic,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 1,
        badge = "真实页面 · 播放页",
        title = "莫奈流光与液态玻璃底栏",
        description = "现在已切到真实播放页。未播放时展示云腕音乐图标并取色手机壁纸，播放歌曲后自动提取专辑封面莫奈配色；下方可调均衡器、人声消音与音质。",
        tip = "提示：点击底部液态玻璃底栏可丝滑切换三大页面",
        icon = Icons.Rounded.PlayCircle,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 2,
        badge = "真实页面 · 歌词页",
        title = "AMLL 弹簧歌词与自由调校",
        description = "这里就是逐字动效歌词页。轻点任意一句可跳转进度，长按歌词即可呼出调校面板，自由拖动 0.05s 精度时间偏移、开关译文及切换 5 种弹簧动效。",
        tip = "提示：静止 4.5 秒后自动进入沉浸无打扰歌词模式",
        icon = Icons.Rounded.Lyrics,
        alignBottom = false,
    ),
    OnboardingStep(
        targetPage = 1,
        badge = "双端联动 · 准备就绪",
        title = "手机 ↔ 手表无线互联",
        description = "同一 Wi-Fi 下支持自动同步听歌统计、红心收藏与离线曲库，还可一键将当前歌曲接力到手表继续聆听。随时可在设置中再次查看本引导。",
        tip = "全部就绪，祝你听歌愉快",
        icon = Icons.Rounded.Sync,
        alignBottom = true,
    ),
)

private val WatchOnboardingSteps = listOf(
    OnboardingStep(
        targetPage = 1,
        badge = "1/4 · 播放页",
        title = "左右滑切页 · 表圈控音",
        description = "当前是手表播放页，左右滑动切换「资料库 / 播放 / 歌词」。滑动表圈可直接调音量，三星手表将呼出原生表缘音量条。",
        tip = "点击上下按钮可快速切歌",
        icon = Icons.Rounded.Watch,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 0,
        badge = "2/4 · 资料库",
        title = "本地与网易云双曲库",
        description = "已切到真实资料库。顶部可切换本地音乐、网易云或遥控手机播放，滑到底部可进入设置、收藏与统计。",
        tip = "未播放时自动取色当前表盘莫奈色",
        icon = Icons.Rounded.LibraryMusic,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 2,
        badge = "3/4 · 歌词页",
        title = "表盘逐字歌词与调校",
        description = "已切到真实歌词页。转动表圈可浏览歌词，点按任意句跳转进度，长按歌词可调同步快慢与翻译开关。",
        tip = "支持 5 种 Apple Music 风格动效",
        icon = Icons.Rounded.Lyrics,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 1,
        badge = "4/4 · 贴心功能",
        title = "息屏盲操与手机同步",
        description = "可在「设备与同步」开启纯黑 OLED 省电息屏盲操切歌，并与手机同 Wi-Fi 自动同步听歌统计与歌曲。",
        tip = "设置里可随时再次查看本教程",
        icon = Icons.Rounded.Sync,
        alignBottom = true,
    ),
)

@Composable
internal fun OnboardingGuideOverlay(
    isPhone: Boolean,
    onNavigateHomePage: (Int) -> Unit,
    onFinish: () -> Unit,
) {
    val steps = if (isPhone) PhoneOnboardingSteps else WatchOnboardingSteps
    var stepIndex by remember { mutableIntStateOf(0) }
    var direction by remember { mutableIntStateOf(1) }
    val haptics = rememberWatchHaptics()
    val reduced = LocalReducedMotion.current
    val currentStep = steps[stepIndex.coerceIn(0, steps.lastIndex)]
    val accent = MaterialTheme.colorScheme.primary

    // Live-navigate the real HomePager behind the translucent guide overlay!
    LaunchedEffect(stepIndex) {
        onNavigateHomePage(currentStep.targetPage)
    }

    BackHandler {
        if (stepIndex > 0) {
            direction = -1
            stepIndex--
        } else {
            onFinish()
        }
    }

    if (isPhone) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = if (currentStep.alignBottom) 0.34f else 0.72f),
                        0.45f to Color.Black.copy(alpha = 0.42f),
                        1.0f to Color.Black.copy(alpha = if (currentStep.alignBottom) 0.78f else 0.34f),
                    ),
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            // Top bar: app icon + brand + skip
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
                        .background(Color.Black.copy(alpha = 0.56f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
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
                        .background(Color.Black.copy(alpha = 0.52f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                        .clickable {
                            haptics.tap()
                            onFinish()
                        }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text("跳过", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.85f))
                }
            }

            // Coach-mark tutorial card positioned to reveal the real live page underneath
            val cardAlign = if (currentStep.alignBottom) Alignment.BottomCenter else Alignment.TopCenter
            val cardPad = if (currentStep.alignBottom) PaddingValues(bottom = 12.dp) else PaddingValues(top = 52.dp)
            Box(
                modifier = Modifier
                    .align(cardAlign)
                    .padding(cardPad)
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f))
                    .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(28.dp))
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
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.20f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(s.icon, null, Modifier.size(19.dp), tint = accent)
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
                                color = Color.White.copy(alpha = 0.88f),
                            )
                            Text(
                                s.tip,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = accent.copy(alpha = 0.92f),
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }

                    // Progress dots + navigation buttons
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
                                onClick = {
                                    haptics.confirm()
                                    if (stepIndex < steps.lastIndex) {
                                        direction = 1
                                        stepIndex++
                                    } else {
                                        onFinish()
                                    }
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
                                    if (stepIndex < steps.lastIndex) "下一步" else "开始使用",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    // Wear OS compact round-bezel-safe coach-mark overlay (real live page visible behind translucent scrim!)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f))
                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(currentStep.icon, null, Modifier.size(14.dp), tint = accent)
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
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                currentStep.description,
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                color = Color.White.copy(alpha = 0.88f),
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .weight(0.85f)
                        .height(30.dp)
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
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.86f),
                        maxLines = 1,
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1.15f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(accent)
                        .clickable {
                            haptics.confirm()
                            if (stepIndex < steps.lastIndex) {
                                direction = 1
                                stepIndex++
                            } else {
                                onFinish()
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (stepIndex < steps.lastIndex) "下一步" else "开始听歌",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
