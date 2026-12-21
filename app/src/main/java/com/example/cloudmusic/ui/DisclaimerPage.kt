package com.cloudwrist.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight

internal data class DisclaimerSection(
    val title: String,
    val body: String,
)

internal val DisclaimerSections = listOf(
    DisclaimerSection(
        title = "1. 非商业与个人学习用途",
        body = "「云腕音乐」为个人技术学习、交流与自用项目，完全免费，不含商业盈利行为。请勿将本应用用于任何商业用途。",
    ),
    DisclaimerSection(
        title = "2. 版权归属与正版支持",
        body = "本应用本身不存储、不托管、不修改任何在线音频、歌词或封面资源，所有在线内容版权均归原权利人及对应第三方音乐平台所有。请支持正版音乐，缓存或导出的内容仅限个人学习与体验，请勿二次传播或商用。",
    ),
    DisclaimerSection(
        title = "3. 账号凭证与接口说明",
        body = "应用内第三方平台登录及检索均由您的设备直接与对应服务通信，登录凭证仅保存在您的本机，不会上传至任何第三方开发者服务器。因第三方服务接口调整导致的功能变更或失效，本应用不作可用性保证。",
    ),
    DisclaimerSection(
        title = "4. 权益反馈与处理",
        body = "继续使用本应用即表示您已阅读并理解本免责声明。如本应用涉及任何版权或合法权益问题，请联系开发者反馈，我们将在核实后第一时间配合处理或移除相关内容。",
    ),
)

@Composable
internal fun StartupDisclaimerOverlay(
    onConfirm: (dontShowAgain: Boolean) -> Unit,
) {
    val isPhone = LocalIsPhone.current
    val accent = MaterialTheme.colorScheme.primary
    var dontShowAgain by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (isPhone) 0.78f else 0.94f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .padding(horizontal = if (isPhone) 22.dp else 10.dp, vertical = if (isPhone) 32.dp else 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isPhone) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0xFF17191E))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(26.dp))
                    .padding(horizontal = 22.dp, vertical = 22.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Gavel,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column {
                        Text(
                            text = "免责声明",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Text(
                            text = "使用云腕音乐前请阅读以下说明",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.62f),
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DisclaimerSections.forEach { sec ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = sec.title,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.95f),
                            )
                            Text(
                                text = sec.body,
                                fontSize = 12.5.sp,
                                lineHeight = 18.5.sp,
                                color = Color.White.copy(alpha = 0.72f),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { dontShowAgain = !dontShowAgain }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (dontShowAgain) accent else Color.Transparent)
                            .border(
                                width = 1.5.dp,
                                color = if (dontShowAgain) accent else Color.White.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(6.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (dontShowAgain) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "以后启动不再显示",
                        fontSize = 13.sp,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }

                Spacer(Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(accent)
                        .clickable { onConfirm(dontShowAgain) }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "我已知晓并继续",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        } else {
            // Compact scrollable Wear OS layout
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Gavel,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = "免责声明",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                DisclaimerSections.forEach { sec ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = sec.title,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.94f),
                        )
                        Text(
                            text = sec.body,
                            fontSize = 10.5.sp,
                            lineHeight = 14.5.sp,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable { dontShowAgain = !dontShowAgain }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (dontShowAgain) accent else Color.Transparent)
                            .border(
                                width = 1.2.dp,
                                color = if (dontShowAgain) accent else Color.White.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(4.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (dontShowAgain) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(11.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "以后不再显示",
                        fontSize = 11.5.sp,
                        color = Color.White.copy(alpha = 0.88f),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(accent)
                        .clickable { onConfirm(dontShowAgain) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "我已知晓并继续",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
internal fun DisclaimerSettingsPage(
    showOnStartup: Boolean,
    onToggleShowOnStartup: (Boolean) -> Unit,
) {
    val isPhone = LocalIsPhone.current
    WatchList { spec ->
        item {
            WatchPageHeader("免责说明", SurfaceTransformation(spec))
        }
        DisclaimerSections.forEach { sec ->
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .clip(RoundedCornerShape(if (isPhone) 18.dp else 16.dp))
                        .background(Color.White.copy(alpha = 0.07f))
                        .padding(horizontal = if (isPhone) 16.dp else 12.dp, vertical = if (isPhone) 13.dp else 10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = sec.title,
                        fontSize = if (isPhone) 14.sp else 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.95f),
                    )
                    Text(
                        text = sec.body,
                        fontSize = if (isPhone) 13.sp else 11.sp,
                        lineHeight = if (isPhone) 19.sp else 15.sp,
                        color = Color.White.copy(alpha = 0.74f),
                    )
                }
            }
        }
        item {
            ToggleRow(
                title = "启动时显示免责声明",
                subtitle = if (showOnStartup) "每次打开应用时提示" else "已关闭启动提示",
                checked = showOnStartup,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            ) {
                onToggleShowOnStartup(!showOnStartup)
            }
        }
    }
}
