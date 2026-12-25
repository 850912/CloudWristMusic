# 云腕音乐 (CloudWrist Music)

<p align="center">
  <strong>云起指尖，声落腕间 —— 面向 Android 手机与 Wear OS 全智能手表的 Material 3 Expressive 通用音乐播放器</strong>
</p>

<p align="center">
  <a href="https://850912.github.io/CloudWristMusic/">在线主页与反馈中心</a> ·
  <a href="https://github.com/850912/CloudWristMusic/releases">版本发布</a> ·
  <a href="https://github.com/850912/CloudWristMusic/issues">问题反馈</a>
</p>

云腕音乐采用 Jetpack Compose + Wear Compose Material 3 构建，单安装包同时适配手机大屏与圆形智能手表。应用聚焦 Apple Music 风格逐字扫光歌词与 AMLL 二阶物理动效、AGSL 动态流光与莫奈取色、专业 10 段 DSP / AutoEQ 音效、网易云直连与跨端同步、三星与国行智能手表深度适配，以及高清歌词实况海报导出体验。

当前版本：**`v1.2.0.0`（Build 210）**

---

## 更新日志

- **`v1.2.0.0`（Build 210）**：正式版里程碑更新——统一「歌曲信息与歌词获取」入口并支持多线程并发批量获取、MP3/FLAC 标签/封面/歌词内嵌写入及手机→手表局域网同步；升级仿「音乐标签」4 源（网易云/QQ/酷狗/Apple）候选搜索与双端字段自由勾选，修复「歌曲名+歌手」命名匹配失败，歌词源全面改为多源真并发竞速早返回；修复手表端歌词首播重复点亮、切行上移及逐字扫光抽动；流体背景改用连续无缝相位；局域网同步取消 20 首上限默认同步全部缺失曲目；重构播放与均衡器管线（默认 100% 原声无染色直出、接入 Android 原生 DynamicsProcessing 10 段浮点均衡 + 自动前级防爆音动态限幅彻底解决 DJ 爆音破音、精简为标准实用 EQ 预设并移除 BS2B/胆机玄学项、新增系统音效入口）、13 款耳机 AutoEQ、USB DAC 24-bit 直出、0ms 无缝衔接与 Wear OS 表盘复杂功能；默认启用多线程分段下载并精简手表端下载/获取按钮文案，缓存清理改用通俗名称与说明，双端数据同步新增「同步不一致或缺失的歌曲信息」开关，手表资料库长按底部菜单改用 2×2 宽松布局。新增 ReplayGain 单曲/专辑响度均衡、睡眠定时 +5 分钟延长与 10 秒淡出、播放队列上下排序、M3U/M3U8 歌单导入、手机桌面微件与手表动态磁贴实时歌词、手表歌词表冠浏览一键跳转、歌词纯享/大字模式、「东方素笺」宣纸水墨朱砂印、「节日限定」农历生肖东方美热更新主题与 1:1 圆形表盘壁纸海报，修复动态歌词海报/实况图原声音轨丢失问题、局域网实时速率显示与断线重传，以及应用内 GitHub 新版本检查。
- **`v1.1.0.0-beta77`（Build 202）**：修复网易云红心收藏丢失（双写「我喜欢的音乐」歌单 + 本地持久化缓存 + 5 分钟防回滚）；修复网易云累计听歌不增加（切回 `clientlog.music.163.com` EAPI `os=osx` 为主上报通道，NCBL v3 作为兜底）。
- **`v1.1.0.0-beta76`（Build 201）**：升级智能查重算法，支持跨命名/去音质标签/时长聚类识别同一首歌；增强歌词页元数据过滤，自动剔除首行歌名、歌词提供、歌曲家等无关信息。
- **`v1.1.0.0-beta75`（Build 200）**：修复逐字歌词末字收尾抽亮；手表切歌按钮完整播放动效；教程实景打开音效倍速、耳机控制与歌词海报，并适配表圈自定义设置。
- **`v1.1.0.0-beta74`（Build 199）**：修复逐字歌词经过空格时已点亮文字闪烁变暗问题；更新页新增 `beta9` 以来详细更新日志。

---

## 核心特性

### 跨端自适应界面（Phone + Wear OS）
- **双端一套代码自适应**：手机端采用 Material 3 Expressive 大屏布局与液态玻璃（Liquid Glass）底部 Dock；手表端采用圆形表盘曲线列表、表冠物理旋钮滚动与边缘按钮交互。
- **交互式聚光灯新手引导**：首次启动自动结合真实页面分步引导，采用透明聚光灯挖孔聚焦真实控件（如「本地音乐 / 网易云音乐」曲库切换与手机端液态玻璃 Dock），支持穿透直接点击实操并触发鼓励语、彩带粒子特效与单次清脆震动；可在「设置 → 关于与反馈 → 再次查看新手引导」随时重温。
- **空载图标封面与壁纸/表盘莫奈取色**：未播放音乐时，封面默认展示云腕音乐图标，莫奈动态取色自动读取当前手机壁纸或手表表盘的 Material You 系统主题色并随切换实时刷新；开始播放后无缝过渡至封面莫奈动态色。
- **流光背景与手表端底层性能优化**：
  - 手机端采用双阶段 AGSL 流体网格背景；手表端采用单通道零重组 AGSL `RuntimeShader` 流体背景，避免帧间重组与重复着色器分配。
  - 针对三星 Galaxy Watch 7（Wear OS 6）等圆形手表重构根级状态订阅与点击水波纹，实现切歌 0ms 即时响应与 64 项 URI 莫奈 LRU 快速取色。
- **三星 Galaxy Watch 与国行全智能手表深度适配**：
  - 三星手表在 App 内通过虚拟表圈滑动调节音量时，原生接入系统曲面音量触控条（`AudioManager.FLAG_SHOW_UI`）。
  - 集成 [`cnwearoverlay`](https://github.com/Star-ZER0/cnwearoverlay)（Gradle ASM 字节码兼容层），自动桥接小米 / OPPO / 华为等国行全智能手表的 Wear Compose 扩展接口与表冠刻度触觉反馈。
- **清晰分组设置与字体定制**：设置页按「外观与界面」「歌词显示」「播放与音效」「曲库与同步」「设备与交互」「关于与反馈」重构归类；支持内置鸿蒙字体（HarmonyOS Sans）与系统字体切换，以及 **全局字重** 与 **歌词页字重** 6 档独立调节。

### 沉浸式逐字歌词与 AMLL 物理动效
- **5 款可选歌词滚动动效**：内置 **经典平滑**、**果冻阶梯**、**波浪浮起**、**弹簧瀑布** 与 **电影浮现·柔缓漂浮**，核心采用 AMLL 二阶速度保持非取消弹簧物理引擎，快速连续切词依旧丝滑流畅、不抖动不抽搐。
- **多源逐字歌词精准解析**：支持 YRC、KRC、增强型 LRC 与 AMLL TTML 逐字歌词，支持 **双语翻译（含中文歌曲翻译防误显）**、**音译歌词（罗马音 / 粤语拼音，解析网易云 `romalrc` / `yromalrc`）**、繁转简、**0.05s 精度逐曲歌词时间偏移微调** 及对唱/和声区分。
- **长音弹跳发光与元数据过滤**：针对拉长音音节应用柔和弹跳与扫光动效，自动过滤「作词 / 作曲 / 编曲 / 版权声明」等无关元信息行。

### 专业音频 DSP、曲库、网易云直连与外设控制
- **MasterAudioDspProcessor 音频引擎**：支持 **10 段 EQ 均衡器**、**AutoEQ 耳机频响预设**、**人声衰减（Sing 伴唱模式）**、响度均衡、平滑淡入淡出、倍速播放、睡眠定时与车载 AVRCP 歌词广播。
- **网易云直连与双通道打卡**：支持扫码 / 手机号登录、每日推荐、心动模式、私人漫游、音乐榜、**歌单增删改查**、**NCBL v3 听歌打卡（Scrobble）**、Wi-Fi 智能预缓存，以及单曲/歌单双模搜索、热搜与相似歌曲推荐。
- **本地曲库、断点续播与跨端同步**：支持本地音频扫描、高清封面补全、一键去重、批量管理与跨重启断点续播；支持局域网同步与手机向手表 Wi-Fi 传歌；数据备份 JSON 持久化至系统公共 `Documents/CloudWristMusic/` 目录（卸载不丢失，手表端无需文件管理器即可恢复）。
- **蓝牙耳机控制器**：支持三星 Galaxy Buds2/3/3 Pro/4（电量、降噪、EQ、360 空间音频 + 硬件声场虚拟化）以及 vivo / iQOO TWS、华为 FreeBuds、索尼等协议控制。

### 超清歌词海报、实况动态照片与视频分享
- **2160px 超清静态歌词海报**：真粗体矢量排版，支持多款背景风格、自定义勾选歌词句与双语翻译。
- **实况动态照片（Live / Motion Photo）与高清视频**：
  - 1:1 复刻歌词页逐字扫光与长音动画，支持带原声导出 2K / 1080p High Profile 高码率 MP4。
  - 遵循 Android Motion Photo 1.0（EXIF + XMP）标准封装，并针对三星设备自动启用原生 SEF 双轨索引封装，兼容微信、系统相册、Google Photos、抖音与酷安。

---

## 技术栈

- **语言与构建**：Kotlin、Gradle Kotlin DSL、Android Gradle Plugin 9.x
- **UI 框架**：Jetpack Compose、Wear Compose Material 3、Compose Navigation、Material Icons Extended、AGSL `RuntimeShader`
- **媒体与音频**：AndroidX Media3（`ExoPlayer` / `MediaSession`）、自研 `MasterAudioDspProcessor`、`MediaCodec` / `MediaMuxer` 硬件视频编码
- **手表兼容与交互**：`cc.star0.wear.lib.cnwearoverlay`、Wear Tiles / ProtoLayout、Wear Complications

---

## 本地构建指南

### 环境要求
- **JDK**：JDK 17 或 JDK 21
- **Android SDK**：Compile SDK 37 / Target SDK 36 / Min SDK 26
- **Gradle**：9.4+（推荐使用项目 Gradle Wrapper 或 Android Studio 最新版）

### 构建命令

```bash
# 运行单元测试
./gradlew :app:testDebugUnitTest

# 构建主程序 Debug / Release 通用安装包（Phone + Wear OS）
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

生成的 Release APK 位于：`app/build/outputs/apk/release/app-release.apk`

---

## 反馈与联系

- **在线主页 / 反馈页**：[https://850912.github.io/CloudWristMusic/](https://850912.github.io/CloudWristMusic/)
- **开发者**：黑白君
- **酷安主页**：[黑白君本君](https://www.coolapk.com/u/22532694)
- **抖音主页**：[黑白君（抖音号：heibaijunbenjun）](https://v.douyin.com/Cazxzljymcs/)
- **问题反馈**：欢迎在本仓库提交 [Issues](../../issues)，或通过酷安 / 抖音主页私信反馈。

---

## 免责声明

1. **非商业与个人学习用途**：本项目为个人技术学习、交流与自用开源项目，完全免费，不含商业盈利行为，请勿用于任何商业用途。
2. **版权归属声明**：本应用本身不存储、不托管、不修改任何在线音频、歌词或封面数据，所有在线内容版权均归原权利人及对应音乐平台所有。请支持正版音乐，缓存或导出内容仅限个人学习与体验，请勿二次传播或商用。
3. **账号与隐私说明**：应用内第三方登录凭证仅保存在用户本机，不会上传至任何第三方开发者服务器。
4. **权益处理**：如本项目涉及任何版权或合法权益问题，请通过上方联系方式或 GitHub Issue 联系开发者，核实后将第一时间配合处理或移除相关内容。

---

## 第三方开源声明与协议参考

本项目在构建与运行过程中使用或参考了以下优秀的第三方开源组件、协议研究与资源（应用内「关于与反馈 → 开源声明与致谢」页面亦可随时查阅，完整声明见 [OPEN_SOURCE.md](OPEN_SOURCE.md)）：

| 组件 / 项目 | 用途 | 开源协议 / 性质 |
| --- | --- | --- |
| **AndroidX / Jetpack Compose / Wear Compose / Media3** | 双端 UI 框架、表冠交互、表盘复杂功能与音视频播放 | Apache-2.0 |
| **Kotlin & Compose Compiler** | 开发语言与 Compose 编译器 | Apache-2.0 |
| **Material Components for Android / Guava** | 莫奈动态取色、Material 视觉组件与工具库 | Apache-2.0 |
| **[AndroidLiquidGlass (`backdrop`)](https://github.com/Kyant0/AndroidLiquidGlass)** | 手机端液态玻璃 Dock 背景渲染 | Apache-2.0 |
| **[cnwearoverlay](https://github.com/Star-ZER0/cnwearoverlay)** | 国产全智能手表（小米 / OPPO / 华为）Wear Compose 与表冠触觉适配 | Apache-2.0 |
| **[Shizuku API](https://github.com/RikkaApps/Shizuku-API)** | Shizuku 权限桥接与媒体控制辅助 | MIT |
| **[OpenCC](https://github.com/BYVoid/OpenCC)** | 繁体转简体字符词表 | Apache-2.0 |
| **PairFree / GalaxyBudsClient** | 三星 Galaxy Buds2/3/3 Pro/4 RFCOMM 帧结构、降噪、EQ 与空间音频协议参考 | 协议文档 / GPL-3.0 参考 |
| **TWS-Pods-PC / vivo-tws-watch-control** | vivo / iQOO TWS 蓝牙握手、电量与降噪指令协议参考 | 协议参考 |
| **FreeBuds-Linux / OpenFreebuds / SonyHeadphonesClient** | 华为 FreeBuds 与索尼耳机协议参考 | MIT / 协议参考 |
| **AMLL (`applemusic-like-lyrics`)** | TTML 逐字歌词解析与二阶速度保持弹簧物理曲线参考 | 协议 / 动效参考 |
| **HarmonyOS Sans SC** | 应用界面与歌词海报字体（版权归华为所有，免费使用） | HarmonyOS Sans 字体许可 |

---

## 开源协议

本项目基于 [GNU General Public License v3.0 (GPL-3.0)](LICENSE) 协议开源。
