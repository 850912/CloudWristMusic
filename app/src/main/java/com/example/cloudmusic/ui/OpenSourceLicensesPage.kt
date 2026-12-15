package com.cloudwrist.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight

private data class OpenSourceItem(
    val name: String,
    val license: String,
    val usage: String,
)

private val DIRECT_LIBRARIES = listOf(
    OpenSourceItem(
        name = "AndroidX Jetpack Compose & Wear Compose (Material 3)",
        license = "Apache 2.0",
        usage = "手机与 Wear OS 统一声明式 UI、圆形列表缩放与动效架构",
    ),
    OpenSourceItem(
        name = "AndroidX Media3 (ExoPlayer & MediaSession)",
        license = "Apache 2.0",
        usage = "本地与流媒体音频解码、后台媒体会话、系统媒体控制与 AVRCP 同步",
    ),
    OpenSourceItem(
        name = "AndroidX Wear Tiles / ProtoLayout / Complications",
        license = "Apache 2.0",
        usage = "Wear OS 手表磁贴与表盘复杂功能（封面背景与曲目联动）",
    ),
    OpenSourceItem(
        name = "Kyant0 Backdrop (io.github.kyant0:backdrop)",
        license = "Apache 2.0",
        usage = "手机端液态玻璃（Liquid Glass）实时折射与模糊背景渲染",
    ),
    OpenSourceItem(
        name = "Google Material Components & Icons / Guava",
        license = "Apache 2.0",
        usage = "Material 3 矢量图标与基础并发工具库",
    ),
    OpenSourceItem(
        name = "Rikka Shizuku (api & provider)",
        license = "Apache 2.0",
        usage = "高级系统权限桥接支持",
    ),
    OpenSourceItem(
        name = "cc.star0.wear.lib.cnwearoverlay",
        license = "开源插件",
        usage = "国行 Wear OS 手表兼容层适配",
    ),
)

private val REFERENCED_PROTOCOLS = listOf(
    OpenSourceItem(
        name = "PairFree (Omega-Destroyer/PairFree)",
        license = "协议文档参考",
        usage = "参考三星 Galaxy Buds2/3/3 Pro/4 系列 RFCOMM UUID、CRC-16/XMODEM 帧结构与状态解析",
    ),
    OpenSourceItem(
        name = "GalaxyBudsClient (timschneeb/GalaxyBudsClient)",
        license = "GPL-3.0 协议参考",
        usage = "参考三星 Galaxy Buds 降噪模式、EQ 预设与 360 空间音频消息 ID 定义",
    ),
    OpenSourceItem(
        name = "TWS-Pods-PC (Zhaoyi-ya/TWS-Pods-PC)",
        license = "协议文档参考",
        usage = "参考 vivo / iQOO TWS 4 / Air3 Pro / 3e 蓝牙 GAIA/RFCOMM 握手、电量与降噪指令",
    ),
    OpenSourceItem(
        name = "vivo-tws-watch-control (hdzw1155)",
        license = "协议参考",
        usage = "参考 vivo TWS 手表端 RFCOMM 通道 13 兜底连接与状态订阅顺序",
    ),
    OpenSourceItem(
        name = "FreeBuds-Linux / OpenFreebuds",
        license = "MIT / 协议参考",
        usage = "参考华为 FreeBuds SPP TLV 报文格式、三路电量与降噪控制指令",
    ),
    OpenSourceItem(
        name = "SonyHeadphonesClient (Plutoberth)",
        license = "MIT 协议参考",
        usage = "参考索尼 WH/WF 系列 MDR V1/V2 转义帧封装与降噪/环境音等级控制",
    ),
    OpenSourceItem(
        name = "OpenPods / LibrePods",
        license = "GPL-3.0 协议参考",
        usage = "参考苹果 AirPods / Beats BLE Continuity 0x004C 广播电量与入耳状态解析",
    ),
    OpenSourceItem(
        name = "Gadgetbridge / Nothing-X-Protocol / EarWeb",
        license = "AGPL / MIT 协议参考",
        usage = "参考 OPPO/一加、小米/Redmi、Nothing/CMF、Soundcore、Bose 与高通 GAIA 耳机协议",
    ),
)

private val ADAPTED_RESOURCES = listOf(
    OpenSourceItem(
        name = "HarmonyOS Sans SC 字体",
        license = "华为免费商用许可",
        usage = "内置全局中文字体，针对 Wear Compose Material 3 全 21 档字号与 5 档字重适配优化",
    ),
    OpenSourceItem(
        name = "Wear OS Watch Face Format (WFF v2)",
        license = "Android 开放规范",
        usage = "独立无代码原生表盘模块（:watchface），针对三星 Galaxy Watch 7 / Wear OS 6 适配封面联动与低功耗纯黑 AOD",
    ),
    OpenSourceItem(
        name = "Harman Target 2019 声学目标曲线",
        license = "公开声学研究参考",
        usage = "优化重构 5 段内置均衡器预设，去除削波失真并独立拆分响度平衡与 3D 空间声场渲染",
    ),
)

@Composable
internal fun OpenSourceLicensesPage() {
    val isPhone = LocalIsPhone.current
    WatchList(compact = !isPhone) { spec ->
        item { WatchPageHeader("开源声明与致谢", SurfaceTransformation(spec)) }
        item {
            Text(
                text = "云腕音乐的开发离不开以下优秀开源库、社区协议研究与公开资源的支持，在此向所有原作者致敬。",
                fontSize = if (isPhone) 12.sp else 10.sp,
                lineHeight = if (isPhone) 17.sp else 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }

        item { LicenseCategoryHeader("一、直接使用的开源库 (${DIRECT_LIBRARIES.size})") }
        items(DIRECT_LIBRARIES, key = { "lib-${it.name}" }) { item ->
            LicenseCard(item = item, isPhone = isPhone, modifier = Modifier.transformedHeight(this, spec))
        }

        item { LicenseCategoryHeader("二、参考的开源项目与协议研究 (${REFERENCED_PROTOCOLS.size})") }
        items(REFERENCED_PROTOCOLS, key = { "ref-${it.name}" }) { item ->
            LicenseCard(item = item, isPhone = isPhone, modifier = Modifier.transformedHeight(this, spec))
        }

        item { LicenseCategoryHeader("三、优化与适配后使用的开源资源 (${ADAPTED_RESOURCES.size})") }
        items(ADAPTED_RESOURCES, key = { "res-${it.name}" }) { item ->
            LicenseCard(item = item, isPhone = isPhone, modifier = Modifier.transformedHeight(this, spec))
        }

        item {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "所有引用的蓝牙协议均仅用于个人设备兼容与互联互通；各第三方商标与版权归其各自所有者所有。",
                fontSize = if (isPhone) 11.sp else 9.5.sp,
                lineHeight = if (isPhone) 16.sp else 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun LicenseCategoryHeader(title: String) {
    Text(
        text = title,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, top = 8.dp, bottom = 2.dp),
    )
}

@Composable
private fun LicenseCard(
    item: OpenSourceItem,
    isPhone: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (isPhone) 16.dp else 18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f))
            .padding(horizontal = if (isPhone) 12.dp else 10.dp, vertical = if (isPhone) 10.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = item.name,
                fontSize = if (isPhone) 13.sp else 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                modifier = Modifier.weight(1f).padding(end = 6.dp),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = item.license,
                    fontSize = if (isPhone) 9.5.sp else 8.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
        }
        Text(
            text = item.usage,
            fontSize = if (isPhone) 11.5.sp else 9.5.sp,
            lineHeight = if (isPhone) 16.sp else 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
