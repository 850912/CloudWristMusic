package com.cloudwrist.music.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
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
 * Live word-synced demo lyrics shown on the Lyrics page during onboarding when no song is playing.
 * Plays once smoothly and settles permanently on the final line "欢迎来到云腕音乐的世界".
 */
internal val OnboardingDemoLyrics: LyricsResult by lazy {
    val lrc = """
        [00:00.40]轻风拂过指尖与腕间
        [00:04.00]光影随旋律静静流淌
        [00:08.00]每一个字都在此刻发光
        [00:12.00]轻点歌词，即刻前往那一瞬
        [00:16.00]长按屏幕，微调你的节奏
        [00:20.00]欢迎来到云腕音乐的世界
    """.trimIndent()

    val yrc = """
        [400,3400](400,420,0)轻(820,420,0)风(1240,380,0)拂(1620,380,0)过(2000,450,0)指(2450,450,0)尖(2900,320,0)与(3220,320,0)腕(3540,260,0)间
        [4000,3800](4000,420,0)光(4420,420,0)影(4840,400,0)随(5240,420,0)旋(5660,420,0)律(6080,380,0)静(6460,380,0)静(6840,360,0)流(7200,320,0)淌
        [8000,3800](8000,380,0)每(8380,380,0)一(8760,380,0)个(9140,400,0)字(9540,380,0)都(9920,380,0)在(10300,380,0)此(10680,380,0)刻(11060,340,0)发(11400,340,0)光
        [12000,3800](12000,360,0)轻(12360,360,0)点(12720,360,0)歌(13080,360,0)词(13440,260,0)，(13700,360,0)即(14060,360,0)刻(14420,360,0)前(14780,340,0)往(15120,240,0)那(15360,220,0)一(15580,220,0)瞬
        [16000,3800](16000,360,0)长(16360,360,0)按(16720,360,0)屏(17080,360,0)幕(17440,260,0)，(17700,360,0)微(18060,360,0)调(18420,360,0)你(18780,340,0)的(19120,340,0)节(19460,320,0)奏
        [20000,3600](20000,380,0)欢(20380,380,0)迎(20760,360,0)来(21120,360,0)到(21480,420,0)云(21900,420,0)腕(22320,380,0)音(22700,380,0)乐(23080,260,0)的(23340,130,0)世(23470,130,0)界
    """.trimIndent()

    val trans = """
        [00:00.40]A gentle breeze across your fingertips and wrist
        [00:04.00]Fluid light flows softly with every melody
        [00:08.00]Every single word illuminates this moment
        [00:12.00]Tap any line to jump right to that beat
        [00:16.00]Long-press to fine-tune offset and motion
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
internal const val ONBOARDING_DEMO_HOLD_MS = 23_750L

internal enum class OnboardingMode {
    FIRST_INSTALL,
    VERSION_UPDATE,
}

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

private val FirstInstallHighlights = listOf(
    FeatureHighlight(
        icon = Icons.Rounded.Lyrics,
        tint = Color(0xFF7EA8FF),
        title = "逐字歌词",
        subtitle = "字随声动，轻点跳转进度，长按随心微调。",
        watchSubtitle = "字随声动 · 轻点跳转",
    ),
    FeatureHighlight(
        icon = Icons.Rounded.AutoAwesome,
        tint = Color(0xFFC77DFF),
        title = "动态光影",
        subtitle = "取色自封面与壁纸，每首歌都有专属氛围。",
        watchSubtitle = "随封面与壁纸流转光影",
    ),
    FeatureHighlight(
        icon = Icons.Rounded.GraphicEq,
        tint = Color(0xFF4DE0B2),
        title = "随心调音",
        subtitle = "均衡器、空间声场与耳机降噪，一处掌控。",
        watchSubtitle = "均衡器与耳机快捷直控",
    ),
    FeatureHighlight(
        icon = Icons.Rounded.Sync,
        tint = Color(0xFFFFB74D),
        title = "双端默契",
        subtitle = "本地与网易云互通，手机手表自动同步。",
        watchSubtitle = "手机与手表无缝同步",
    ),
)

private data class VersionChangelogEntry(
    val version: String,
    val summary: String,
)

private val ChangelogFromBeta9 = listOf(
    VersionChangelogEntry("1.3.0.0beta10", "1.3.0.0 Beta 10 预发行版：修复酷狗与酷狗概念版登录二维码获取失败（改为秒级时间戳并补齐 clientver/uuid 签名，支持直解官方二维码图）；「设置 → 在线音乐平台」拆分为网易云音乐、酷狗概念版、酷狗音乐、QQ 音乐四项，全面统一四平台手机与手表端操作逻辑（独立扫码/验证码登录页、顶部切换栏、主推卡片、双列快捷胶囊与可展开搜索栏，概念版保留手动每日领 VIP）；结合社区规则库大幅扩充歌词无关信息过滤（新增「改编词曲」「原词曲」及中英日韩制作名单、TME AI 字幕与平台宣发文案过滤）。"),
    VersionChangelogEntry("1.3.0.0beta9", "1.3.0.0 Beta 9 预发行版：在「设置 → 在线音乐平台」中支持切换默认在线平台（网易云音乐 / 酷狗·概念版 / QQ 音乐），手机与手表资料库完整保留原有设计并直接显示所选平台入口；新增酷狗正式版 & 酷狗概念版双模式直连（扫码/短信验证码登录、歌单/红心/每日推荐、概念版 VIP 状态与手动一键领取每日免费 VIP、KRC 逐字歌词）；新增 QQ 音乐直连（微信/手机 QQ 扫码登录、我的歌单/我喜欢/雷达推荐与鉴权直链）；支持手机端一键同步酷狗/QQ 音乐登录态到手表，并全面复用 24 小时红心防丢失机制。"),
    VersionChangelogEntry("1.3.0.0beta8", "1.3.0.0 Beta 8 预发行版：全面重做「查看本版更新指南」（聚焦 1.2.0.0 → 1.3.0.0 Beta 进化亮点与双端实景导览）；根治网易云红心收藏丢失问题（修正 Boolean/Long 协议参数、歌单直写优先 + 24 小时持久化防回滚缓存与自动补同步）；修复动态实况/视频海报漏传三档字体问题；清理歌词页残留复读提示；新增手表远控制作双向回执通知与封面直传、手机 1:1 表盘海报一键回传手表相册、海报角落自定义印章/票根落款，以及双端接力播放同步 20 首待播队列。"),
    VersionChangelogEntry("1.3.0.0beta7", "1.3.0.0 Beta 7 预发行版：修复手表与手机接力播放时歌曲缺少专辑封面的问题（发送端补全本地/外链/云音乐封面直传并统一 HTTPS，接收端缺失封面时自动按网易云/外链音源补齐并支持本地无曲自动云端接力）；手表端歌词海报同步开放手机端的「动态实况」与「动态视频」选项，选择后直接远控手机端云腕音乐免二次确认自动制作并保存至相册。"),
    VersionChangelogEntry("1.3.0.0beta6", "1.3.0.0 Beta 6 预发行版：修复 Wear OS 手表端歌词海报字体选择按钮溢出裁切问题（升级等宽三列精简标签「无衬线 / 书卷体 / 电影体」并补全 2K 导出字体同步）；全新上线「远控手机制作」功能——在手表端选好歌词、风格、节日与字体后一键唤起手机云腕音乐自动制作高清海报，手机端智能三层匹配音源（本地曲库优先 → 网易云音乐搜歌与版权校验 → 网易云无版权自动切换 QQ 音乐音源）。"),
    VersionChangelogEntry("1.3.0.0beta5", "1.3.0.0 Beta 5 预发行版：彻底修复「检查新版本」因 GitHub API 匿名限流导致的 HTTP 403 检查失败问题——全新升级多源免限流检查通道（优先 GitHub Pages / jsDelivr CDN / GitHub Raw 静态清单，兜底 Releases Atom 源），并支持 Beta 预发行版用户直接检测最新 Beta 更新。"),
    VersionChangelogEntry("1.3.0.0beta4", "1.3.0.0 Beta 4 预发行版：所有歌词海报（静态/动态）二维码统一替换为云腕音乐反馈页（彻底移除网易云外链），且扫描节日限定海报二维码将直达对应 17 款节日的「节日限定样式反馈页」（自动匹配新中式宣纸生肖纹章或 35mm 胶片票根邮戳）；全面优化在线反馈页排版并新增快速反馈表单；节日启动祝福卡展示图封面升级为节日限定专属元素封面。"),
    VersionChangelogEntry("1.3.0.0beta3", "1.3.0.0 Beta 3 预发行版：新增「节日启动祝福卡」（节日窗口冷启动时展示暖心祝福与实时渲染的节日限定海报缩略图，一键直达限定海报，开发者模式支持随时预览）；节日限定海报扩充至 17 款（新增国庆、小年、跨年夜、情人节、劳动节、万圣夜），上线 12 生肖年度专属剪纸纹章（按农历年份自动切换）、歌词三档字体切换（现代无衬线 / 东方书卷 / 电影斜体）与歌词区柔和对比度保护；本地曲库新增中文拼音 / A–Z 首字母快捷索引；全网聚合搜歌新增「下一首播放」快捷按钮；新增 Wear OS 蓝牙耳机未连接智能提醒、音乐存储总览卡片与硬件音频卸载省电开关；听歌统计 2K 战报图新增节日限定皮肤切换。"),
    VersionChangelogEntry("1.3.0.0beta2", "1.3.0.0 Beta 2 预发行版：重构节日限定海报双美学体系——中国传统节日采用「新中式水墨留白·洒金宣纸·暗纹窗花·柔和月晕」轻复古东方书签风，圣诞与元旦采用「35mm 胶片散景光斑（Bokeh）·复古音乐票根邮戳与条码」电影质感风，并为专辑封面加入限定细框融合；彻底修复关闭「卡片柔和阴影」时页脚二维码、Lyrics Card 与限定边框重叠错位的问题；大幅提速动态歌词海报/实况图原声音频获取（优先拉取轻量标准音质流 + 本地 LRU 缓存复用，同曲二次生成近乎零等待）。"),
    VersionChangelogEntry("1.3.0.0beta1", "1.3.0.0 预发行版：重构节日限定海报为高清晰单通道东方白描/素描线稿，开启卡片柔和阴影时内外层次均保留节日元素并统一圆角与页脚二维码/落款对齐；修复动态歌词海报每句开头点亮延迟（采样级音频精准裁剪与首字即时响应）；歌词页移除「跳至此句」按钮并增强中英双语制作人员信息过滤（词 Lyrics / 曲 Composed / 制作人 Produced / 编曲 Music Arranged 等）；全网聚合搜歌全面提速去噪并补齐专辑封面、播放页更多菜单下载与动图原声音轨；歌词海报支持最多 20 句并明确各比例用途说明。"),
    VersionChangelogEntry("1.2.0.0", "正式版里程碑更新：统一「歌曲信息与歌词获取」入口并支持多线程并发获取、MP3/FLAC 标签与封面/歌词内嵌写入及手机→手表局域网同步；升级仿「音乐标签」4 源（网易云/QQ/酷狗/Apple Music）候选搜索与双端字段自由勾选，支持「歌曲名+歌手」智能拆分与多源逐字歌词真并发竞速；修复手表端歌词首播重复点亮、切行上移与逐字扫光抽动；流体背景升级连续无缝相位；局域网增量同步取消 20 首上限改为默认同步全部缺失曲目；重构音频播放与均衡器：关闭默认强制染色恢复 100% 原声直出，接入 Android 原生 DynamicsProcessing 10 段浮点均衡 + 自动前级防爆音限幅（彻底解决 DJ/重低音破音爆音），移除 BS2B/胆机等玄学选项并精简为标准实用 EQ 预设与系统音效入口，保留 13 款耳机 AutoEQ、USB DAC 24-bit 独占直出、0ms 无缝衔接、Wear OS 表盘复杂功能与本地歌单导出；默认启用多线程分段下载并精简手表端按钮文案，缓存清理改用通俗说明，数据同步新增「同步缺失或不一致的歌曲信息」开关，手表资料库长按操作栏改用 2×2 宽松布局。新增 ReplayGain 单曲/专辑响度均衡、睡眠定时 +5 分钟延长与 10 秒淡出、播放队列上下排序、M3U/M3U8 歌单导入、手机桌面微件与手表动态磁贴实时歌词、手表歌词表冠浏览一键跳转、歌词大字模式、「东方素笺」宣纸水墨朱砂印、「节日限定」农历生肖东方美热更新主题与 1:1 圆形表盘壁纸海报，修复动态歌词海报/实况图原声音轨丢失问题、局域网实时速率显示与断线重传，以及应用内 GitHub 新版本检查。"),
    VersionChangelogEntry("beta77", "修复网易云红心收藏丢失：收藏时同步写入「我喜欢的音乐」歌单并持久化本地缓存（5 分钟防回滚）；修复累计听歌不增长：切回 clientlog.music.163.com EAPI（os=osx）为主上报通道。"),
    VersionChangelogEntry("beta76", "升级智能查重算法，支持跨命名/去音质标签/时长聚类识别同一首歌；增强歌词页过滤，剔除首行歌名、歌词提供、歌曲家等无关信息。"),
    VersionChangelogEntry("beta75", "修复逐字歌词末字收尾抽亮；手表切歌按钮完整播放动效；教程实景打开音效倍速、耳机控制与歌词海报，并适配表圈自定义设置。"),
    VersionChangelogEntry("beta74", "修复逐字歌词经过空格时已点亮文字闪烁变暗问题；更新页新增 beta9 以来详细更新日志。"),
    VersionChangelogEntry("beta73", "重构无界连续 AGSL 极光引导背景与自然文案；双端 6 步用户控速教程；演示歌词驻留末句；新增版本更新自动导览。"),
    VersionChangelogEntry("beta70 ~ beta72", "四幕式 iOS / One UI 引导流程、首次免责声明融合、四区镂空透传与手表原生圆形手势教程。"),
    VersionChangelogEntry("beta68 ~ beta69", "修复网易云红心与听歌时长偶发消失问题，统一收藏/统计单例；修复音效参数类型异常闪退。"),
    VersionChangelogEntry("beta63 ~ beta67", "空载封面显示云腕音乐图标并取壁纸/表盘莫奈色；手表端零重组 AGSL 背景与 0ms 切歌性能重构。"),
    VersionChangelogEntry("beta59 ~ beta62", "五款 AMLL 弹簧歌词滚动动效、0.05 秒精度逐曲偏移、三星手表原生表冠调音、十段 DSP 均衡器与 Sing 伴唱。"),
    VersionChangelogEntry("beta51 ~ beta58", "集成杜比全景声解码与 Neumann KU100 双耳空间声场、网易云 NCBL v3 听歌上报、纯 Canvas 间奏呼吸点。"),
    VersionChangelogEntry("beta35 ~ beta50", "全网搜歌杜比音质解析、单曲音质无缝切换、手机端专属液态玻璃底栏、离线曲库推送与增量下载。"),
    VersionChangelogEntry("beta25 ~ beta34", "动态歌词海报与评论卡片、听歌统计 2K 分享图、歌词字体字重与音译显示、网易云歌单搜索与相似推荐。"),
    VersionChangelogEntry("beta17 ~ beta24", "手机手表局域网无线互联与自动同步、三星/vivo/华为/索尼耳机控制、AOD 息屏极简模式与手表评论互动。"),
    VersionChangelogEntry("beta9 ~ beta16", "奠定手机与 Wear OS 双端统一架构，完成本地与网易云播放、逐字歌词引擎及莫奈动态取色。"),
)

private val VersionUpdateHighlights = listOf(
    FeatureHighlight(
        icon = Icons.Rounded.AutoAwesome,
        tint = Color(0xFFFFB74D),
        title = "17 款节日限定海报 & 12 生肖",
        subtitle = "新中式宣纸书签与 35mm 胶片票根双美学，支持三档字体、自定义印章落款与节日限定反馈页二维码。",
        watchSubtitle = "17 款节日模板 · 三档字体与生肖纹章",
    ),
    FeatureHighlight(
        icon = Icons.Rounded.PhoneAndroid,
        tint = Color(0xFF7EA8FF),
        title = "手表远控手机免确认制作",
        subtitle = "手表同步开放静态图 / 动态实况 / 动态视频，一键唤起手机三层音源（本地→网易云→QQ 音乐）直出并回执，1:1 表盘图自动回传手表。",
        watchSubtitle = "远控手机免确认制作动图/视频",
    ),
    FeatureHighlight(
        icon = Icons.Rounded.Celebration,
        tint = Color(0xFFFF6B8B),
        title = "节日启动祝福卡 & 战报皮肤",
        subtitle = "节日窗口冷启动展示暖心祝福与专属限定封面缩略图，一键直达限定海报；听歌统计 2K 战报图同步支持节日皮肤。",
        watchSubtitle = "节日冷启动祝福 · 一键做限定海报",
    ),
    FeatureHighlight(
        icon = Icons.Rounded.Sync,
        tint = Color(0xFF4DE0B2),
        title = "接力队列封面 & 红心防丢",
        subtitle = "双端接力播放补全高清封面并同步 20 首待播队列；网易云红心升级歌单直写 + 持久化防回滚，不再丢失喜欢。",
        watchSubtitle = "接力带封面队列 · 红心持久留存",
    ),
    FeatureHighlight(
        icon = Icons.Rounded.LibraryMusic,
        tint = Color(0xFFC77DFF),
        title = "拼音索引 & 全网搜歌提速",
        subtitle = "本地曲库新增中文拼音 / A–Z 快速索引；全网聚合搜歌去噪提速并新增「下一首播放」快捷入口。",
        watchSubtitle = "拼音 A–Z 索引 · 搜歌下一首播放",
    ),
    FeatureHighlight(
        icon = Icons.Rounded.SystemUpdate,
        tint = Color(0xFF64D2FF),
        title = "免限流更新 & 省电提醒",
        subtitle = "升级多源免限流版本检查（告别 HTTP 403）并直检 Beta；新增存储总览、硬件音频卸载省电与手表蓝牙耳机提醒。",
        watchSubtitle = "免限流检查更新 · 蓝牙提醒与省电",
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
    val targetOverlay: PlayerOverlay = PlayerOverlay.NONE,
    val targetId: String? = null,
    val goal: OnboardingInteractiveGoal = OnboardingInteractiveGoal.NONE,
    val ensureLocalLibrary: Boolean = false,
    val title: String,
    val description: String,
    val actionHint: String? = null,
    val praiseText: String = "",
    val icon: ImageVector,
    val alignBottom: Boolean = true,
)

private val PhoneFirstInstallSteps = listOf(
    OnboardingStep(
        targetPage = 0,
        targetId = "library_quick_actions",
        ensureLocalLibrary = true,
        title = "收藏、搜歌与统计",
        description = "聚合收藏管理红心，全网搜歌与听歌统计分享图都在这里。",
        icon = Icons.Rounded.Bookmarks,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 0,
        targetId = "library_settings",
        ensureLocalLibrary = true,
        title = "双端互联与外观",
        description = "进设置可开启手机手表无线同步、离线推歌，自定义莫奈主题与动效。",
        icon = Icons.Rounded.Settings,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 0,
        targetId = "source_toggle",
        goal = OnboardingInteractiveGoal.TOGGLE_SOURCE,
        title = "切换本地与网易云",
        description = "轻点切换音源，登录后同步歌单、私人漫游与红心收藏。",
        actionHint = "点一下上方切换栏试试",
        praiseText = "切换成功，看清后点「下一步」",
        icon = Icons.Rounded.LibraryMusic,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 1,
        targetId = "player_options",
        title = "播放选项入口",
        description = "点击「选项」即可进入音效倍速、耳机控制器、歌词海报与定时关闭。",
        icon = Icons.Rounded.Tune,
        alignBottom = false,
    ),
    OnboardingStep(
        targetPage = 1,
        targetOverlay = PlayerOverlay.AUDIO_EFFECTS,
        title = "音效工坊与倍速",
        description = "十段均衡器、空间声场、人声伴唱、倍速与淡入淡出，上方可直接滑动体验。",
        icon = Icons.Rounded.GraphicEq,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 1,
        targetOverlay = PlayerOverlay.EARBUD_CONTROLLER,
        title = "耳机控制器",
        description = "无需切出应用，直接控制三星、vivo、华为、索尼耳机的降噪、通透与音效。",
        icon = Icons.Rounded.Headphones,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 1,
        targetOverlay = PlayerOverlay.LYRIC_POSTER,
        title = "歌词海报与实况",
        description = "自由选句、搭配热评与多款风格模板，一键导出高清海报或实况动态。",
        icon = Icons.Rounded.PhotoLibrary,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 1,
        targetId = "phone_dock",
        goal = OnboardingInteractiveGoal.SWITCH_TO_LYRICS,
        title = "液态玻璃底栏",
        description = "资料库、播放器与歌词页一触直达。",
        actionHint = "点右下角「歌词」看看效果",
        praiseText = "已进入歌词页，点「下一步」看玩法",
        icon = Icons.Rounded.TouchApp,
        alignBottom = false,
    ),
    OnboardingStep(
        targetPage = 2,
        title = "逐字歌词与微调",
        description = "轻点任意句跳转进度，长按屏幕调校 0.05 秒偏移、翻译与五款弹簧动效。",
        icon = Icons.Rounded.Lyrics,
        alignBottom = true,
    ),
)

private val WatchFirstInstallSteps = listOf(
    OnboardingStep(
        targetPage = 1,
        goal = OnboardingInteractiveGoal.WATCH_SWIPE_PAGE,
        title = "左右滑切页",
        description = "向左看歌词 · 向右看曲库",
        actionHint = "左右滑一下屏幕试试",
        praiseText = "很顺手，点下一步",
        icon = Icons.Rounded.Swipe,
    ),
    OnboardingStep(
        targetPage = 1,
        goal = OnboardingInteractiveGoal.WATCH_ROTARY_VOLUME,
        title = "表圈快捷控制",
        description = "转表冠或滑表盘边缘",
        actionHint = "滑一下表盘边缘试试",
        praiseText = "表圈响应就绪，点下一步",
        icon = Icons.AutoMirrored.Rounded.VolumeUp,
    ),
    OnboardingStep(
        targetPage = 0,
        targetId = "source_toggle",
        goal = OnboardingInteractiveGoal.TOGGLE_SOURCE,
        title = "切换音乐源",
        description = "本地与网易云一键切换",
        actionHint = "点一下上方按钮试试",
        praiseText = "切换成功，点下一步",
        icon = Icons.Rounded.LibraryMusic,
    ),
    OnboardingStep(
        targetPage = 1,
        targetId = "player_options",
        title = "播放选项箱",
        description = "音效、耳机与海报都在这里",
        icon = Icons.Rounded.Tune,
    ),
    OnboardingStep(
        targetPage = 1,
        targetOverlay = PlayerOverlay.AUDIO_EFFECTS,
        title = "音效与倍速",
        description = "可直接滑动调均衡器与倍速",
        icon = Icons.Rounded.GraphicEq,
    ),
    OnboardingStep(
        targetPage = 1,
        targetOverlay = PlayerOverlay.EARBUD_CONTROLLER,
        title = "耳机控制器",
        description = "腕间直控耳机降噪与通透",
        icon = Icons.Rounded.Headphones,
    ),
    OnboardingStep(
        targetPage = 1,
        targetOverlay = PlayerOverlay.LYRIC_POSTER,
        title = "歌词海报与实况",
        description = "选句生成专属海报与实况",
        icon = Icons.Rounded.PhotoLibrary,
    ),
    OnboardingStep(
        targetPage = 2,
        title = "逐字歌词页",
        description = "轻点跳转 · 长按调偏移",
        icon = Icons.Rounded.Lyrics,
    ),
)

private val PhoneUpdateSteps = listOf(
    OnboardingStep(
        targetPage = 0,
        targetId = "library_quick_actions",
        ensureLocalLibrary = true,
        title = "拼音索引 · 搜歌与节日战报",
        description = "本地曲库新增中文拼音 / A–Z 快捷索引；全网搜歌支持「下一首播放」；听歌统计 2K 战报图新增节日限定皮肤。",
        icon = Icons.Rounded.LibraryMusic,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 0,
        targetId = "source_toggle",
        goal = OnboardingInteractiveGoal.TOGGLE_SOURCE,
        title = "网易云红心持久防丢",
        description = "切到网易云，体验歌单直写 + 持久化防回滚的红心收藏，不再丢失喜欢状态。",
        actionHint = "点一下上方切换栏试试",
        praiseText = "切换成功，看清后点「下一步」",
        icon = Icons.Rounded.CloudDone,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 1,
        targetOverlay = PlayerOverlay.LYRIC_POSTER,
        title = "17 款节日海报 · 字体与自定义印章",
        description = "体验新中式宣纸与 35mm 胶片票根模板、三档字体、自定义印章落款，以及 1:1 表盘海报一键回传手表相册。",
        icon = Icons.Rounded.PhotoLibrary,
        alignBottom = true,
    ),
    OnboardingStep(
        targetPage = 1,
        targetId = "player_options",
        title = "双端接力带封面队列",
        description = "在播放选项中一键接力到手表，现已补全高清封面并同步最多 20 首待播队列。",
        icon = Icons.Rounded.Sync,
        alignBottom = false,
    ),
    OnboardingStep(
        targetPage = 0,
        targetId = "library_settings",
        ensureLocalLibrary = true,
        title = "免限流更新 · 存储与省电",
        description = "进入设置体验多源免限流版本检查（直检 Beta）、音乐存储总览与硬件音频卸载省电。",
        icon = Icons.Rounded.Settings,
        alignBottom = true,
    ),
)

private val WatchUpdateSteps = listOf(
    OnboardingStep(
        targetPage = 1,
        targetOverlay = PlayerOverlay.LYRIC_POSTER,
        title = "手表海报 & 远控手机制作",
        description = "全新三列等宽字体，支持静态/动图/视频直接远控手机免确认制作并回执",
        icon = Icons.Rounded.PhotoLibrary,
    ),
    OnboardingStep(
        targetPage = 1,
        goal = OnboardingInteractiveGoal.WATCH_ROTARY_VOLUME,
        title = "腕间表冠与蓝牙提醒",
        description = "转表冠丝滑调音，未连蓝牙耳机播歌时自动温和提醒",
        actionHint = "滑一下表盘边缘试试",
        praiseText = "表圈响应就绪，点下一步",
        icon = Icons.AutoMirrored.Rounded.VolumeUp,
    ),
    OnboardingStep(
        targetPage = 0,
        targetId = "source_toggle",
        goal = OnboardingInteractiveGoal.TOGGLE_SOURCE,
        title = "网易云红心持久防丢",
        description = "歌单直写 + 持久化防回滚，手表收藏不再消失",
        actionHint = "点一下上方切到网易云",
        praiseText = "切换成功，点下一步",
        icon = Icons.Rounded.CloudDone,
    ),
    OnboardingStep(
        targetPage = 1,
        targetId = "player_options",
        title = "双端接力带封面队列",
        description = "接力至手机自动补全封面并同步待播队列",
        icon = Icons.Rounded.Sync,
    ),
    OnboardingStep(
        targetPage = 2,
        title = "纯净逐字歌词体验",
        description = "增强中英制作人过滤，长按「回到当前」随时调校",
        icon = Icons.Rounded.Lyrics,
    ),
)

// =================================================================================================
// ZERO-SEAM CONTINUOUS AGSL FLUID AURORA BACKDROP (Never wraps, never reverses, never snaps)
// =================================================================================================

private const val OOBE_FLUID_AURORA_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float uAlpha;
uniform float4 uColor0;
uniform float4 uColor1;
uniform float4 uColor2;
uniform float4 uColor3;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uResolution, float2(1.0));
    float aspect = uResolution.x / max(uResolution.y, 1.0);
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);

    // Irrational frequency ratios ensure organic, eternally evolving silk motion with zero period snap
    float t = uTime;
    float2 w = p;
    w.x += 0.24 * sin(p.y * 2.3 + t * 0.27) + 0.14 * cos(p.x * 2.1 - t * 0.19);
    w.y += 0.24 * cos(p.x * 2.4 - t * 0.23) + 0.14 * sin(p.y * 1.9 + t * 0.31);
    w.x += 0.11 * sin(w.y * 3.1 - t * 0.37 + 1.4);
    w.y += 0.11 * cos(w.x * 2.9 + t * 0.29 + 0.8);

    float2 c0 = float2(0.42 * sin(t * 0.21 + 0.4), 0.36 * cos(t * 0.17) - 0.14);
    float2 c1 = float2(0.44 * cos(t * 0.19 + 2.1), 0.38 * sin(t * 0.23 + 1.1) + 0.16);
    float2 c2 = float2(0.36 * sin(t * 0.29 + 3.8), 0.40 * cos(t * 0.25 + 2.6) - 0.04);
    float2 c3 = float2(0.38 * cos(t * 0.31 + 5.1), 0.34 * sin(t * 0.18 + 4.0) + 0.06);

    float w0 = exp(-dot(w - c0, w - c0) * 3.6);
    float w1 = exp(-dot(w - c1, w - c1) * 3.2);
    float w2 = exp(-dot(w - c2, w - c2) * 3.8);
    float w3 = exp(-dot(w - c3, w - c3) * 4.4);
    float wSum = w0 + w1 + w2 + w3 + 0.18;

    float3 col = (uColor0.rgb * w0 + uColor1.rgb * w1 + uColor2.rgb * w2 + uColor3.rgb * w3) / wSum;

    // Silky aurora ribbon sheen
    float ribbon = clamp(0.5 + 0.5 * sin(w.x * 3.2 + w.y * 2.4 + t * 0.33), 0.0, 1.0);
    float sheen = ribbon * ribbon * ribbon;
    col += uColor3.rgb * sheen * 0.26;

    // Gentle radial depth vignette for effortless white-text legibility
    float vig = clamp(1.04 - length(p) * 0.52, 0.42, 1.0);
    float3 obsidian = float3(0.035, 0.045, 0.075);
    col = mix(obsidian, col, 0.82) * vig;

    return half4(half3(clamp(col, 0.0, 1.0)), half(clamp(uAlpha, 0.0, 1.0)));
}
"""

private fun shiftToneHsv(color: Color, hueShift: Float, satScale: Float, valueTarget: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
    hsv[0] = (hsv[0] + hueShift + 360f) % 360f
    hsv[1] = (hsv[1] * satScale).coerceIn(0.35f, 0.88f)
    hsv[2] = valueTarget.coerceIn(0.10f, 0.85f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

@Composable
private fun OobeFluidAuroraBackdrop(
    accent: Color,
    act: OnboardingAct,
    mode: OnboardingMode,
    elapsedSec: State<Float>,
    alpha: Float,
) {
    if (alpha <= 0.005f) return

    val hueOffset = when (act) {
        OnboardingAct.WELCOME -> if (mode == OnboardingMode.VERSION_UPDATE) 14f else 0f
        OnboardingAct.SHOWCASE -> 26f
        OnboardingAct.TUTORIAL -> 40f
        OnboardingAct.FINALE -> -18f
    }
    val targetC0 = remember(accent, hueOffset) { shiftToneHsv(accent, hueOffset, 1.25f, 0.50f) }
    val targetC1 = remember(accent, hueOffset) { shiftToneHsv(accent, hueOffset - 42f, 1.10f, 0.16f) }
    val targetC2 = remember(accent, hueOffset) { shiftToneHsv(accent, hueOffset + 54f, 1.20f, 0.42f) }
    val targetC3 = remember(accent, hueOffset) { shiftToneHsv(accent, hueOffset + 18f, 1.05f, 0.68f) }

    val colorSpec = remember { tween<Color>(900, easing = FastOutSlowInEasing) }
    val c0 by animateColorAsState(targetC0, colorSpec, label = "oobe-c0")
    val c1 by animateColorAsState(targetC1, colorSpec, label = "oobe-c1")
    val c2 by animateColorAsState(targetC2, colorSpec, label = "oobe-c2")
    val c3 by animateColorAsState(targetC3, colorSpec, label = "oobe-c3")

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { runCatching { RuntimeShader(OOBE_FLUID_AURORA_AGSL) }.getOrNull() }
        if (shader != null) {
            val brush = remember(shader) { ShaderBrush(shader) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        onDrawBehind {
                            shader.setFloatUniform("uResolution", size.width, size.height)
                            shader.setFloatUniform("uTime", elapsedSec.value)
                            shader.setFloatUniform("uAlpha", alpha)
                            shader.setFloatUniform("uColor0", c0.red, c0.green, c0.blue, 1f)
                            shader.setFloatUniform("uColor1", c1.red, c1.green, c1.blue, 1f)
                            shader.setFloatUniform("uColor2", c2.red, c2.green, c2.blue, 1f)
                            shader.setFloatUniform("uColor3", c3.red, c3.green, c3.blue, 1f)
                            drawRect(brush = brush)
                        }
                    },
            )
            return
        }
    }

    // Continuous irrational-frequency fallback for Android < 13 (zero period snap, zero reverse)
    Canvas(Modifier.fillMaxSize()) {
        val t = elapsedSec.value.toDouble()
        drawRect(Color(0xFF090C14).copy(alpha = alpha))
        val r = size.maxDimension * 0.68f
        val p0 = Offset(
            x = size.width * (0.5f + 0.28f * sin(t * 0.23).toFloat()),
            y = size.height * (0.30f + 0.14f * cos(t * 0.17).toFloat()),
        )
        val p1 = Offset(
            x = size.width * (0.5f - 0.30f * cos(t * 0.19 + 1.4).toFloat()),
            y = size.height * (0.72f + 0.14f * sin(t * 0.29 + 0.8).toFloat()),
        )
        val p2 = Offset(
            x = size.width * (0.5f + 0.22f * cos(t * 0.31 + 2.7).toFloat()),
            y = size.height * (0.50f - 0.18f * sin(t * 0.21 + 1.9).toFloat()),
        )
        drawCircle(Brush.radialGradient(listOf(c0.copy(alpha = 0.56f * alpha), Color.Transparent), p0, r), r, p0)
        drawCircle(Brush.radialGradient(listOf(c2.copy(alpha = 0.46f * alpha), Color.Transparent), p1, r * 0.92f), r * 0.92f, p1)
        drawCircle(Brush.radialGradient(listOf(c3.copy(alpha = 0.32f * alpha), Color.Transparent), p2, r * 0.78f), r * 0.78f, p2)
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
        List(28) {
            val angle = rng.nextDouble(-PI * 0.95, -PI * 0.05) + rng.nextDouble(-0.35, 0.35)
            val speed = rng.nextFloat() * 400f + 190f
            ConfettiParticle(
                vx = (cos(angle) * speed).toFloat(),
                vy = (sin(angle) * speed - 100f).toFloat(),
                size = rng.nextFloat() * 6f + 4f,
                color = palette[it % palette.size],
                spin = rng.nextFloat() * 400f - 200f,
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
        val gravity = 780f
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
    elapsedSec: State<Float>,
    reduced: Boolean,
) {
    val ringFlash by animateFloatAsState(
        targetValue = if (goalDone) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 220f),
        label = "watch-ring-flash",
    )

    Canvas(Modifier.fillMaxSize()) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val rimRadius = size.minDimension * 0.5f - 5.dp.toPx()
        val t = if (reduced) 0.0 else elapsedSec.value.toDouble()

        if (ringFlash > 0.02f) {
            drawCircle(
                color = accent.copy(alpha = 0.80f * ringFlash),
                radius = rimRadius,
                center = Offset(cx, cy),
                style = Stroke(width = 3.5.dp.toPx()),
            )
        }

        when (goal) {
            OnboardingInteractiveGoal.WATCH_SWIPE_PAGE -> {
                if (!goalDone) {
                    val trackY = size.height * 0.44f
                    val halfSpan = size.width * 0.24f
                    val phase = sin(t * 2.1).toFloat()
                    val dotX = cx + halfSpan * phase

                    drawLine(
                        color = Color.White.copy(alpha = 0.18f),
                        start = Offset(cx - halfSpan, trackY),
                        end = Offset(cx + halfSpan, trackY),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        brush = Brush.horizontalGradient(
                            colors = listOf(accent.copy(alpha = 0.18f), accent.copy(alpha = 0.92f)),
                            startX = minOf(cx, dotX),
                            endX = maxOf(cx, dotX) + 1f,
                        ),
                        start = Offset(cx, trackY),
                        end = Offset(dotX, trackY),
                        strokeWidth = 4.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawCircle(accent.copy(alpha = 0.28f), radius = 14.dp.toPx(), center = Offset(dotX, trackY))
                    drawCircle(Color.White, radius = 6.dp.toPx(), center = Offset(dotX, trackY))
                }
            }
            OnboardingInteractiveGoal.WATCH_ROTARY_VOLUME -> {
                if (!goalDone) {
                    val arcInset = 6.dp.toPx()
                    val arcTopLeft = Offset(arcInset, arcInset)
                    val arcSize = Size(size.width - arcInset * 2f, size.height - arcInset * 2f)
                    val centerAngle = (sin(t * 1.9) * 46.0).toFloat()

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
                        color = accent.copy(alpha = 0.94f),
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
// ACT 1: WELCOME (Organic Fluid Halo + Apple / One UI Minimal Typography)
// =================================================================================================

@Composable
private fun OobeWelcomeAct(
    isPhone: Boolean,
    mode: OnboardingMode,
    appVersion: String,
    accent: Color,
    elapsedSec: State<Float>,
    reduced: Boolean,
    onContinue: () -> Unit,
) {
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }

    val iconScale by animateFloatAsState(
        targetValue = if (revealed) 1f else 0.78f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 210f),
        label = "welcome-icon-scale",
    )

    val titleText = when {
        mode == OnboardingMode.VERSION_UPDATE && isPhone -> "从 1.2.0.0 到 1.3.0.0 Beta"
        mode == OnboardingMode.VERSION_UPDATE -> "1.3.0.0 Beta 焕新"
        isPhone -> "你好，云腕音乐"
        else -> "云腕音乐"
    }
    val subtitleText = when {
        mode == OnboardingMode.VERSION_UPDATE && isPhone -> "v$appVersion · 云起指尖，声落腕间"
        mode == OnboardingMode.VERSION_UPDATE -> "云起指尖，声落腕间"
        isPhone -> "云起指尖，声落腕间"
        else -> "云起指尖，声落腕间"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
    ) {
        if (isPhone) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 28.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Spacer(Modifier.height(16.dp))

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                ) {
                    Box(
                        modifier = Modifier.size(164.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            val t = if (reduced) 0.0 else elapsedSec.value.toDouble()
                            val breathe = (1.0 + 0.055 * sin(t * 1.15)).toFloat()
                            val angleDeg = ((t * 24.0) % 360.0).toFloat()
                            val outerR = size.minDimension * 0.48f * breathe
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.06f), Color.Transparent),
                                    center = center,
                                    radius = outerR,
                                ),
                                radius = outerR,
                            )
                            rotate(degrees = angleDeg, pivot = center) {
                                drawCircle(
                                    brush = Brush.sweepGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            accent.copy(alpha = 0.65f),
                                            Color.White.copy(alpha = 0.72f),
                                            accent.copy(alpha = 0.35f),
                                            Color.Transparent,
                                        ),
                                    ),
                                    radius = size.minDimension * 0.36f * breathe,
                                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
                                )
                            }
                        }
                        Image(
                            painter = painterResource(id = R.drawable.ic_about_app_icon),
                            contentDescription = "云腕音乐",
                            modifier = Modifier
                                .size(96.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                }
                                .clip(CircleShape)
                                .border(1.2.dp, Color.White.copy(alpha = 0.30f), CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    }

                    AnimatedVisibility(
                        visible = revealed,
                        enter = fadeIn(tween(520, delayMillis = 120, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(520, delayMillis = 120, easing = FastOutSlowInEasing)) { it / 5 },
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (mode == OnboardingMode.VERSION_UPDATE) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(accent.copy(alpha = 0.22f))
                                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = "新版本",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                    )
                                }
                            }
                            Text(
                                text = titleText,
                                fontSize = 32.sp,
                                lineHeight = 38.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = subtitleText,
                                fontSize = 15.5.sp,
                                lineHeight = 23.sp,
                                color = Color.White.copy(alpha = 0.76f),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = revealed,
                    enter = fadeIn(tween(460, delayMillis = 260, easing = FastOutSlowInEasing)),
                ) {
                    Button(
                        onClick = onContinue,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 360.dp)
                            .height(52.dp),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFF0E1118),
                        ),
                    ) {
                        Text("继续", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            // Native Wear OS Circular Welcome Screen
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
                    Box(modifier = Modifier.size(68.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val t = if (reduced) 0.0 else elapsedSec.value.toDouble()
                            val breathe = (1.0 + 0.06 * sin(t * 1.15)).toFloat()
                            val angleDeg = ((t * 28.0) % 360.0).toFloat()
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(accent.copy(alpha = 0.36f), Color.Transparent),
                                    center = center,
                                    radius = size.minDimension * 0.50f * breathe,
                                ),
                                radius = size.minDimension * 0.50f * breathe,
                            )
                            rotate(degrees = angleDeg, pivot = center) {
                                drawCircle(
                                    brush = Brush.sweepGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            accent.copy(alpha = 0.70f),
                                            Color.White.copy(alpha = 0.72f),
                                            Color.Transparent,
                                        ),
                                    ),
                                    radius = size.minDimension * 0.40f * breathe,
                                    style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
                                )
                            }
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
                        text = titleText,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = subtitleText,
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.76f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White)
                        .clickable { onContinue() }
                        .padding(horizontal = 26.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "继续",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0E1118),
                    )
                }
            }
        }
    }
}

// =================================================================================================
// ACT 2: SHOWCASE ("What's New" / "Meet CloudWrist" — Staggered Cards / Watch Circular Carousel)
// =================================================================================================

@Composable
private fun OobeShowcaseAct(
    isPhone: Boolean,
    mode: OnboardingMode,
    accent: Color,
    reduced: Boolean,
    onStartTutorial: () -> Unit,
    onSkipToFinale: () -> Unit,
) {
    val highlights = if (mode == OnboardingMode.VERSION_UPDATE) VersionUpdateHighlights else FirstInstallHighlights
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }

    val heading = if (mode == OnboardingMode.VERSION_UPDATE) "1.2.0.0 → 1.3.0.0 Beta 进化亮点" else "一切，为聆听而生"
    val subheading = if (mode == OnboardingMode.VERSION_UPDATE) {
        "云起指尖，声落腕间 · 从声音、光影到双端默契，焕然一新"
    } else {
        "云起指尖，声落腕间 · 轻盈沉浸，双端自然相续"
    }
    val primaryBtnLabel = if (mode == OnboardingMode.VERSION_UPDATE) "快速导览" else "动手体验"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
    ) {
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
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = heading,
                        fontSize = 29.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = subheading,
                        fontSize = 14.sp,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                    Spacer(Modifier.height(4.dp))

                    highlights.forEachIndexed { idx, item ->
                        AnimatedVisibility(
                            visible = revealed,
                            enter = fadeIn(tween(360, delayMillis = 80 + idx * 85, easing = FastOutSlowInEasing)) +
                                slideInVertically(spring(dampingRatio = 0.86f, stiffness = 260f)) { it / 4 },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .border(1.dp, Color.White.copy(alpha = 0.11f), RoundedCornerShape(22.dp))
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(item.tint.copy(alpha = 0.20f)),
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
                                        fontSize = 13.sp,
                                        lineHeight = 18.5.sp,
                                        color = Color.White.copy(alpha = 0.76f),
                                    )
                                }
                            }
                        }
                    }

                    if (mode == OnboardingMode.VERSION_UPDATE) {
                        var expandChangelog by remember { mutableStateOf(false) }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(Color.White.copy(alpha = 0.06f))
                                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(22.dp))
                                .animateContentSize(spring(dampingRatio = 0.86f, stiffness = 300f))
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { expandChangelog = !expandChangelog },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Rounded.History, null, Modifier.size(18.dp), tint = accent)
                                    Text(
                                        text = "具体更新日志（1.2.0.0 → 最新 Beta）",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                    )
                                }
                                Icon(
                                    imageVector = if (expandChangelog) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.72f),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            val betaAndV12Logs = ChangelogFromBeta9.takeWhile { it.version.startsWith("1.3.") || it.version == "1.2.0.0" }
                            val visibleLogs = if (expandChangelog) ChangelogFromBeta9 else betaAndV12Logs
                            visibleLogs.forEach { entry ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = entry.version,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accent,
                                    )
                                    Text(
                                        text = entry.summary,
                                        fontSize = 12.sp,
                                        lineHeight = 17.5.sp,
                                        color = Color.White.copy(alpha = 0.76f),
                                    )
                                }
                            }
                            if (!expandChangelog) {
                                Text(
                                    text = "展开查看全部 ${ChangelogFromBeta9.size} 段版本日志",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = accent,
                                    modifier = Modifier
                                        .clickable { expandChangelog = true }
                                        .padding(top = 2.dp),
                                )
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
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFF0E1118),
                        ),
                    ) {
                        Text(primaryBtnLabel, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "直接开始",
                        fontSize = 13.sp,
                        color = Color.White.copy(alpha = 0.68f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { onSkipToFinale() }
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
            }
        } else {
            // Native Wear OS Circular Single-Highlight Carousel (+ optional scrollable changelog sheet for updates)
            var featIdx by remember { mutableIntStateOf(0) }
            var showWatchChangelog by remember { mutableStateOf(false) }
            if (showWatchChangelog && mode == OnboardingMode.VERSION_UPDATE) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("更新日志", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("1.2.0.0 → 最新 Beta", fontSize = 10.5.sp, color = accent)
                    ChangelogFromBeta9.forEach { entry ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.09f))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(entry.version, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = accent)
                            Text(entry.summary, fontSize = 10.sp, lineHeight = 13.5.sp, color = Color.White.copy(alpha = 0.80f))
                        }
                    }
                    Box(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White)
                            .clickable { showWatchChangelog = false }
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("返回", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0E1118))
                    }
                    Spacer(Modifier.height(10.dp))
                }
                return@Box
            }
            val currentFeat = highlights[featIdx.coerceIn(0, highlights.lastIndex)]
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    highlights.indices.forEach { i ->
                        val active = i == featIdx
                        val w by animateDpAsState(if (active) 14.dp else 5.dp, spring(0.82f, 320f), label = "wf-$i")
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
                            (slideInHorizontally(spring(0.86f, 280f)) { it / 3 } + fadeIn(tween(240))) togetherWith
                                (slideOutHorizontally(tween(180)) { -it / 3 } + fadeOut(tween(150)))
                        }
                    },
                    label = "watch-showcase-card",
                ) { idx ->
                    val f = highlights[idx.coerceIn(0, highlights.lastIndex)]
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(f.tint.copy(alpha = 0.24f))
                                .border(1.2.dp, f.tint.copy(alpha = 0.55f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(f.icon, null, Modifier.size(24.dp), tint = f.tint)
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
                            color = Color.White.copy(alpha = 0.80f),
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
                            .background(Color.White.copy(alpha = 0.16f))
                            .clickable {
                                if (mode == OnboardingMode.VERSION_UPDATE) {
                                    showWatchChangelog = true
                                } else {
                                    onSkipToFinale()
                                }
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (mode == OnboardingMode.VERSION_UPDATE) "日志" else "跳过",
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.88f),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White)
                            .clickable {
                                if (featIdx < highlights.lastIndex) {
                                    featIdx++
                                } else {
                                    onStartTutorial()
                                }
                            }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (featIdx < highlights.lastIndex) "继续" else if (mode == OnboardingMode.VERSION_UPDATE) "去看看" else "试试手势",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0E1118),
                        )
                    }
                }
            }
        }
    }
}

// =================================================================================================
// ACT 4: FINALE + DISCLAIMER (Clean Ring Draw + First-Launch Fused Disclaimer)
// =================================================================================================

@Composable
private fun OobeFinaleAct(
    isPhone: Boolean,
    mode: OnboardingMode,
    accent: Color,
    reduced: Boolean,
    includeDisclaimer: Boolean,
    onComplete: (dontShowDisclaimerAgain: Boolean) -> Unit,
) {
    var ringProgressTarget by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { ringProgressTarget = 1f }
    val ringSweep by animateFloatAsState(
        targetValue = ringProgressTarget * 360f,
        animationSpec = tween(durationMillis = if (reduced) 0 else 760, easing = FastOutSlowInEasing),
        label = "finale-ring-sweep",
    )
    var dontShowAgain by remember { mutableStateOf(true) }

    val finaleTitle = if (mode == OnboardingMode.VERSION_UPDATE) "更新已就绪" else "一切就绪"
    val finaleSubtitle = when {
        includeDisclaimer -> "确认下方说明后，即可开始聆听。"
        mode == OnboardingMode.VERSION_UPDATE -> "随时可在「设置 → 关于与反馈」重温本版更新指南。"
        else -> "随时可在「设置 → 关于与反馈」再次查看新手引导。"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
    ) {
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
                    Spacer(Modifier.height(if (includeDisclaimer) 6.dp else 48.dp))
                    Box(modifier = Modifier.size(78.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            drawCircle(Color.White.copy(alpha = 0.10f))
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
                            tint = Color.White,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                    Text(
                        text = finaleTitle,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = finaleSubtitle,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = Color.White.copy(alpha = 0.76f),
                        textAlign = TextAlign.Center,
                    )

                    if (includeDisclaimer) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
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
                                    Text(sec.body, fontSize = 12.sp, lineHeight = 17.5.sp, color = Color.White.copy(alpha = 0.72f))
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
                                Text("以后启动不再显示免责声明", fontSize = 12.5.sp, color = Color.White.copy(alpha = 0.88f))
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
                        containerColor = Color.White,
                        contentColor = Color(0xFF0E1118),
                    ),
                ) {
                    Text(
                        text = if (includeDisclaimer) "同意并开始聆听" else "开始聆听",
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
                if (!includeDisclaimer) Spacer(Modifier.height(10.dp))
                Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawCircle(Color.White.copy(alpha = 0.12f))
                        drawArc(
                            color = accent,
                            startAngle = -90f,
                            sweepAngle = ringSweep,
                            useCenter = false,
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                    Icon(Icons.Rounded.Check, null, Modifier.size(23.dp), tint = Color.White)
                }
                Text(
                    text = finaleTitle,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = if (includeDisclaimer) "下滑阅读免责声明" else "设置中可随时重温",
                    fontSize = 10.5.sp,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center,
                )

                if (includeDisclaimer) {
                    DisclaimerSections.forEach { sec ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White.copy(alpha = 0.09f))
                                .padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(sec.title, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text(sec.body, fontSize = 10.sp, lineHeight = 14.sp, color = Color.White.copy(alpha = 0.76f))
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.10f))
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
                        .background(Color.White)
                        .clickable { onComplete(dontShowAgain) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (includeDisclaimer) "同意并开始聆听" else "开始聆听",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0E1118),
                    )
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

// =================================================================================================
// MAIN 4-ACT OOBE ORCHESTRATOR (Supports FIRST_INSTALL & VERSION_UPDATE, User-Paced Tutorial)
// =================================================================================================

@Composable
internal fun OnboardingGuideOverlay(
    isPhone: Boolean,
    mode: OnboardingMode,
    appVersion: String,
    includeDisclaimer: Boolean,
    currentHomePage: Int,
    currentVolume: Float,
    rotaryAction: RotaryAction,
    currentPlayerOverlay: PlayerOverlay,
    libraryNetEaseMode: Boolean,
    onNavigateHomePage: (Int) -> Unit,
    onSetPlayerOverlay: (PlayerOverlay) -> Unit,
    onEnsureLocalLibrary: () -> Unit,
    onDisclaimerConfirmed: (dontShowAgain: Boolean) -> Unit,
    onFinish: () -> Unit,
) {
    val steps = remember(isPhone, mode) {
        when (mode) {
            OnboardingMode.FIRST_INSTALL -> if (isPhone) PhoneFirstInstallSteps else WatchFirstInstallSteps
            OnboardingMode.VERSION_UPDATE -> if (isPhone) PhoneUpdateSteps else WatchUpdateSteps
        }
    }
    val effectiveIncludeDisclaimer = includeDisclaimer && mode == OnboardingMode.FIRST_INSTALL

    var act by remember(mode) { mutableStateOf(OnboardingAct.WELCOME) }
    var stepIndex by remember(mode) { mutableIntStateOf(0) }
    var direction by remember { mutableIntStateOf(1) }
    var goalCompletedForStep by remember(mode) { mutableIntStateOf(-1) }
    var confettiBurstKey by remember { mutableIntStateOf(0) }
    var confettiOrigin by remember { mutableStateOf<Offset?>(null) }
    var finishing by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf(false) }

    val haptics = rememberWatchHaptics()
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val registry = LocalOnboardingTargets.current
    val rawCurrentStep = steps[stepIndex.coerceIn(0, steps.lastIndex)]
    val currentStep = remember(rawCurrentStep, rotaryAction) {
        if (rawCurrentStep.goal == OnboardingInteractiveGoal.WATCH_ROTARY_VOLUME) {
            if (rotaryAction == RotaryAction.PROGRESS) {
                rawCurrentStep.copy(
                    title = "表圈调进度",
                    description = "转表冠或滑边缘调节播放进度",
                    actionHint = "滑一下表盘边缘试试",
                    praiseText = "进度控圈就绪，点下一步",
                    icon = Icons.Rounded.FastForward,
                )
            } else {
                rawCurrentStep.copy(
                    title = "表圈调音量",
                    description = "转表冠或滑边缘调节音量",
                    actionHint = "滑一下表盘边缘试试",
                    praiseText = "音量控圈就绪，点下一步",
                )
            }
        } else rawCurrentStep
    }
    val accent = MaterialTheme.colorScheme.primary
    val goalDone = goalCompletedForStep == stepIndex

    // Single monotonic continuous clock for the entire OOBE session (zero wrap, zero reverse, zero snap!)
    val elapsedSec = remember { mutableFloatStateOf(12.7f) }
    LaunchedEffect(reduced) {
        if (reduced) return@LaunchedEffect
        var prevNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (prevNs != 0L) {
                    val dt = ((frameNs - prevNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    elapsedSec.floatValue += dt
                }
                prevNs = frameNs
            }
        }
    }

    LaunchedEffect(Unit) { entered = true }

    DisposableEffect(registry) {
        registry?.active = true
        onDispose {
            registry?.active = false
            registry?.targets?.clear()
        }
    }

    // Drive both HomePager & live PlayerOverlay cleanly on every act/step change (auto-dismissing stray volume/progress overlays!)
    LaunchedEffect(act, stepIndex) {
        when (act) {
            OnboardingAct.TUTORIAL -> {
                if (currentStep.ensureLocalLibrary && libraryNetEaseMode) {
                    onEnsureLocalLibrary()
                }
                onSetPlayerOverlay(currentStep.targetOverlay)
                onNavigateHomePage(currentStep.targetPage)
            }
            OnboardingAct.FINALE -> {
                onSetPlayerOverlay(PlayerOverlay.NONE)
                onNavigateHomePage(1)
            }
            else -> {
                onSetPlayerOverlay(PlayerOverlay.NONE)
            }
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
    val morphSpring = remember { spring<Float>(dampingRatio = 0.92f, stiffness = 200f) }
    val animLeft by animateFloatAsState(apertureTarget?.left ?: 0f, morphSpring, label = "hole-l")
    val animTop by animateFloatAsState(apertureTarget?.top ?: 0f, morphSpring, label = "hole-t")
    val animRight by animateFloatAsState(apertureTarget?.right ?: 0f, morphSpring, label = "hole-r")
    val animBottom by animateFloatAsState(apertureTarget?.bottom ?: 0f, morphSpring, label = "hole-b")
    val holeVis by animateFloatAsState(
        targetValue = if (spotlightRect != null) 1f else 0f,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "hole-vis",
    )
    val isLiveOverlayStep = currentStep.targetOverlay != PlayerOverlay.NONE
    val scrimTargetAlpha = when {
        finishing || !entered -> 0f
        isLiveOverlayStep -> 0f
        spotlightRect != null -> if (isPhone) 0.66f else 0.64f
        !isPhone && (currentStep.goal == OnboardingInteractiveGoal.WATCH_SWIPE_PAGE ||
            currentStep.goal == OnboardingInteractiveGoal.WATCH_ROTARY_VOLUME) -> 0.50f
        currentStep.targetPage == 2 -> if (isPhone) 0.22f else 0.16f
        else -> 0.46f
    }
    val scrimAlpha by animateFloatAsState(
        targetValue = scrimTargetAlpha,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "scrim-alpha",
    )
    val overlayAlpha by animateFloatAsState(
        targetValue = if (entered && !finishing) 1f else 0f,
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "overlay-alpha",
    )
    val auroraBackdropAlpha by animateFloatAsState(
        targetValue = if (act == OnboardingAct.TUTORIAL) 0f else 0.96f,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "oobe-aurora-alpha",
    )

    // User-paced interactive goal completion: celebrate cleanly, NEVER yank away automatically!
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
        }
    }
    LaunchedEffect(currentHomePage, act, stepIndex, watchStepReady) {
        if (act != OnboardingAct.TUTORIAL || goalDone) return@LaunchedEffect
        if (currentStep.goal == OnboardingInteractiveGoal.SWITCH_TO_LYRICS && currentHomePage == 2) {
            goalCompletedForStep = stepIndex
            confettiOrigin = spotlightRect?.center
            confettiBurstKey++
            haptics.confirm()
        } else if (currentStep.goal == OnboardingInteractiveGoal.WATCH_SWIPE_PAGE &&
            watchStepReady &&
            currentHomePage != baselineWatchPage
        ) {
            goalCompletedForStep = stepIndex
            confettiOrigin = null
            confettiBurstKey++
            haptics.confirm()
        }
    }
    LaunchedEffect(currentVolume, currentPlayerOverlay, act, stepIndex, watchStepReady) {
        val rotaryMoved = abs(currentVolume - baselineVolume) >= 0.01f ||
            currentPlayerOverlay == PlayerOverlay.VOLUME ||
            currentPlayerOverlay == PlayerOverlay.PROGRESS
        if (act == OnboardingAct.TUTORIAL &&
            currentStep.goal == OnboardingInteractiveGoal.WATCH_ROTARY_VOLUME &&
            watchStepReady &&
            !goalDone &&
            rotaryMoved
        ) {
            goalCompletedForStep = stepIndex
            confettiOrigin = null
            confettiBurstKey++
            haptics.confirm()
        }
    }

    LaunchedEffect(finishing) {
        if (finishing) {
            onSetPlayerOverlay(PlayerOverlay.NONE)
            delay(380L)
            onFinish()
        }
    }

    BackHandler {
        when (act) {
            OnboardingAct.WELCOME -> if (!effectiveIncludeDisclaimer) {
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

        // Persistent, unbroken AGSL fluid aurora across Welcome -> Showcase -> Finale
        OobeFluidAuroraBackdrop(
            accent = accent,
            act = act,
            mode = mode,
            elapsedSec = elapsedSec,
            alpha = auroraBackdropAlpha,
        )

        AnimatedContent(
            targetState = act,
            transitionSpec = {
                if (reduced) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    (fadeIn(tween(380, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(380, easing = FastOutSlowInEasing)) { it / 18 } +
                        scaleIn(tween(380, easing = FastOutSlowInEasing), initialScale = 0.97f)) togetherWith
                        (fadeOut(tween(240, easing = FastOutSlowInEasing)) +
                            slideOutVertically(tween(240, easing = FastOutSlowInEasing)) { -it / 24 } +
                            scaleOut(tween(240, easing = FastOutSlowInEasing), targetScale = 1.02f))
                }
            },
            label = "oobe-act-transition",
        ) { currentAct ->
            when (currentAct) {
                OnboardingAct.WELCOME -> {
                    OobeWelcomeAct(
                        isPhone = isPhone,
                        mode = mode,
                        appVersion = appVersion,
                        accent = accent,
                        elapsedSec = elapsedSec,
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
                        mode = mode,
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
                            if (isLiveOverlayStep || (!isPhone && currentStep.targetPage == 2)) {
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to Color.Transparent,
                                            0.56f to Color.Transparent,
                                            0.78f to Color.Black.copy(alpha = if (isPhone) 0.56f else 0.74f),
                                            1.0f to Color.Black.copy(alpha = if (isPhone) 0.82f else 0.92f),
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
                                val smoothGlow = if (reduced) 0.85f else (0.72f + 0.24f * sin(elapsedSec.value * 2.6f))
                                drawRoundRect(
                                    color = Color.Black.copy(alpha = holeVis),
                                    topLeft = Offset(animLeft, animTop),
                                    size = Size(w, h),
                                    cornerRadius = CornerRadius(radius, radius),
                                    blendMode = BlendMode.DstOut,
                                )
                                drawRoundRect(
                                    color = accent.copy(alpha = smoothGlow * holeVis * 0.30f),
                                    topLeft = Offset(animLeft - 3.dp.toPx(), animTop - 3.dp.toPx()),
                                    size = Size(w + 6.dp.toPx(), h + 6.dp.toPx()),
                                    cornerRadius = CornerRadius(radius + 3.dp.toPx(), radius + 3.dp.toPx()),
                                    style = Stroke(width = (if (isPhone) 5.dp else 3.5.dp).toPx()),
                                )
                                drawRoundRect(
                                    color = Color.White.copy(alpha = smoothGlow * holeVis * 0.92f),
                                    topLeft = Offset(animLeft, animTop),
                                    size = Size(w, h),
                                    cornerRadius = CornerRadius(radius, radius),
                                    style = Stroke(width = (if (isPhone) 2.dp else 1.6.dp).toPx()),
                                )
                            }
                        }

                        val isLiveInteractiveCanvas = isLiveOverlayStep ||
                            (!isPhone && (
                                currentStep.goal == OnboardingInteractiveGoal.WATCH_SWIPE_PAGE ||
                                    currentStep.goal == OnboardingInteractiveGoal.WATCH_ROTARY_VOLUME
                                ))
                        if (!isLiveInteractiveCanvas) {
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
                                        .background(Color.Black.copy(alpha = 0.56f))
                                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.ic_about_app_icon),
                                        contentDescription = "云腕音乐",
                                        modifier = Modifier.size(18.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                    Text(
                                        "${if (mode == OnboardingMode.VERSION_UPDATE) "更新导览" else "使用教程"} ${stepIndex + 1}/${steps.size}",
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
                                            act = OnboardingAct.FINALE
                                        }
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                ) {
                                    Text("跳过", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.88f))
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
                                    .clip(RoundedCornerShape(28.dp))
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
                                            colors = listOf(Color.White.copy(alpha = 0.22f), accent.copy(alpha = 0.30f)),
                                        ),
                                        shape = RoundedCornerShape(28.dp),
                                    )
                                    .animateContentSize(
                                        animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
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
                                                (slideInHorizontally(spring(0.92f, 240f)) { direction * it / 10 } +
                                                    fadeIn(tween(300, easing = FastOutSlowInEasing))) togetherWith
                                                    (slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { -direction * it / 10 } +
                                                        fadeOut(tween(180, easing = FastOutSlowInEasing)))
                                            }
                                        },
                                        label = "phone-tutorial-step",
                                    ) { idx ->
                                        val s = if (idx == stepIndex) currentStep else steps[idx.coerceIn(0, steps.lastIndex)]
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .clip(CircleShape)
                                                        .background(accent.copy(alpha = 0.20f)),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(s.icon, null, Modifier.size(19.dp), tint = accent)
                                                }
                                                Text(
                                                    s.title,
                                                    fontSize = 18.sp,
                                                    lineHeight = 23.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White,
                                                )
                                            }
                                            Text(
                                                s.description,
                                                fontSize = 14.sp,
                                                lineHeight = 20.sp,
                                                color = Color.White.copy(alpha = 0.88f),
                                            )
                                            AnimatedVisibility(
                                                visible = goalDone && s.praiseText.isNotBlank(),
                                                enter = expandVertically(spring(0.84f, 320f)) + fadeIn(tween(220)),
                                                exit = shrinkVertically() + fadeOut(tween(140)),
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
                                                    Icon(Icons.Rounded.CheckCircle, null, Modifier.size(17.dp), tint = accent)
                                                    Text(s.praiseText, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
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
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .background(Color.White.copy(alpha = 0.08f))
                                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                                ) {
                                                    Icon(Icons.Rounded.TouchApp, null, Modifier.size(16.dp), tint = accent)
                                                    Text(s.actionHint.orEmpty(), fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = accent)
                                                }
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                            steps.indices.forEach { i ->
                                                val active = i == stepIndex
                                                val pillWidth by animateDpAsState(if (active) 20.dp else 6.dp, spring(0.84f, 340f), label = "dot-w-$i")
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
                                                    containerColor = if (goalDone) Color.White else accent,
                                                    contentColor = if (goalDone) Color(0xFF0E1118) else MaterialTheme.colorScheme.onPrimary,
                                                ),
                                            ) {
                                                Text(
                                                    if (stepIndex == steps.lastIndex) "完成" else "下一步",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            // Wear OS Native Circular Gesture Tutorial (User-Paced)
                            WatchGestureVisualCanvas(
                                goal = currentStep.goal,
                                accent = accent,
                                goalDone = goalDone,
                                elapsedSec = elapsedSec,
                                reduced = reduced,
                            )

                            if (spotlightRect == null) {
                                Row(
                                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    steps.indices.forEach { i ->
                                        val active = i == stepIndex
                                        val dotW by animateDpAsState(if (active) 12.dp else 4.dp, spring(0.84f, 340f), label = "wdot-$i")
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
                                                scaleIn(tween(240), initialScale = 0.95f)) togetherWith
                                                fadeOut(tween(150))
                                        }
                                    },
                                    label = "watch-native-caption",
                                ) { (idx, done, _) ->
                                    val s = if (idx == stepIndex) currentStep else steps[idx.coerceIn(0, steps.lastIndex)]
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
                                                Text(s.praiseText, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                                            }
                                        } else {
                                            Text(s.title, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center, maxLines = 1)
                                            Text(
                                                s.actionHint ?: s.description,
                                                fontSize = 11.sp,
                                                lineHeight = 14.sp,
                                                color = if (s.actionHint != null) accent else Color.White.copy(alpha = 0.82f),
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
                                            .background(Color.White.copy(alpha = 0.16f))
                                            .clickable {
                                                haptics.tap()
                                                act = OnboardingAct.FINALE
                                            }
                                            .padding(horizontal = 13.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("跳过", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.88f))
                                    }
                                    Box(
                                        modifier = Modifier
                                            .height(30.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (goalDone) Color.White else accent)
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
                                            color = if (goalDone) Color(0xFF0E1118) else MaterialTheme.colorScheme.onPrimary,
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
                        mode = mode,
                        accent = accent,
                        reduced = reduced,
                        includeDisclaimer = effectiveIncludeDisclaimer,
                        onComplete = { dontShowDisclaimerAgain ->
                            if (effectiveIncludeDisclaimer) {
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
