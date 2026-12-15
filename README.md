# 云腕音乐 (CloudWrist Music)

<p align="center">
  <strong>一款面向 Android 手机与 Wear OS 全智能手表的 Material 3 Expressive 通用音乐播放器</strong>
</p>

云腕音乐采用 Jetpack Compose + Wear Compose Material 3 构建，单安装包同时适配手机大屏与圆形智能手表，并提供独立的 Wear OS 5/6 原生表盘模块（Watch Face Format v2）。应用聚焦沉浸式 Apple Music 风格逐字扫光歌词、莫奈动态取色、跨端曲库与网易云直连、蓝牙耳机控制及高清歌词实况海报导出体验。

---

## 核心特性

### 跨端自适应界面（Phone + Wear OS）
- **双端一套代码自适应**：手机端采用高质感 Material 3 Expressive 大屏布局与液态玻璃 Dock，手表端采用圆形表盘曲线列表、表冠物理旋钮滚动与边缘按钮交互。
- **精简资料库与手表宽幅曲目行**：精简资料库与播放控制菜单（随机播放与循环播放整合为单键三态循环）；手表端曲目列表采用单键 `⋮` 操作菜单，彻底避免小屏歌名被截断。
- **字体与字重自由定制**：支持内置鸿蒙字体（HarmonyOS Sans）与系统字体一键切换，支持 **全局字体粗细** 与 **歌词页字体粗细**（默认 Apple Music 风格特粗主词）6 档独立调节。
- **莫奈动态色与流光背景**：实时提取当前播放封面主色与辅色，驱动全局主题色与柔和流体背景。
- **国产全智能手表与 Galaxy Watch 深度适配**：
  - 集成 [`cnwearoverlay`](https://github.com/Star-ZER0/cnwearoverlay)（Gradle ASM 字节码兼容层），自动桥接小米 / OPPO / 华为等国行全智能手表的 Wear Compose 扩展接口与表冠刻度触觉反馈。
  - 针对三星 Galaxy Watch 7（Wear OS 6）及低功耗手表优化渲染与缩略图内存，大幅减少滑动掉帧与后台耗电。

### Wear OS 5/6 原生音乐表盘（`:watchface`）
- **Watch Face Format v2 零代码表盘**：独立表盘模块 `com.cloudwrist.music.watchface`（`hasCode="false"`），原生兼容三星 Galaxy Watch 7 / Wear OS 5 & 6。
- **亮屏与息屏无缝联动**：通过 `PHOTO_IMAGE` 与 `LONG_TEXT` 复杂功能实时联动云腕音乐播放状态；亮屏支持封面高斯模糊 / 流体氛围背景，息屏（AOD）自动切换为纯黑低 OPR 极简样式，与 App 内 OLED 省电息屏视觉统一。

### 沉浸式逐字歌词体验
- **多源歌词精准解析**：支持 YRC、KRC、增强型 LRC 与 AMLL TTML 逐字歌词，支持 **双语翻译**、**音译歌词（罗马音 / 粤语拼音，解析网易云 `romalrc` / `yromalrc`）**、繁转简、逐曲歌词时间偏移微调及对唱/和声区分。
- **长音弹跳发光动画**：针对真正拉长音的音节应用柔和弹跳与扫光动效，并自动过滤「作词 / 作曲 / 前奏编曲 / 间奏 / 版权声明」等无关元数据行。

### 曲库、网易云直连、跨端同步与外设增强
- **网易云直连体验**：支持扫码/手机号登录、每日推荐、心动模式、私人漫游、音乐榜、离线缓存；搜索支持 **单曲与歌单双模检索**、搜索历史、热门搜索词、一键收藏歌单及 **相似歌曲推荐**。
- **本地曲库、断点续播与备份**：支持本地音频扫描、高清封面补全、一键去重、批量管理与跨重启断点续播；支持局域网同步与手机向手表 Wi-Fi 传歌；数据备份 JSON 持久化至系统公共 `Documents/CloudWristMusic/` 目录（卸载不丢失，手表端无需系统文件管理器即可导入恢复）。
- **科学音效与蓝牙耳机控制**：
  - 内置科学调校 5 段 EQ（含 Harman 均衡等预设 + 自定义频段）、响度均衡、平滑淡入淡出、倍速播放、睡眠定时与车载 AVRCP 歌词广播。
  - 蓝牙耳机控制器支持三星 Galaxy Buds2/3/3 Pro/4（电量、降噪、EQ、360 空间音频 + 硬件声场虚拟化）以及 vivo / iQOO TWS、华为 FreeBuds、索尼等协议控制。

### 超清歌词海报、实况动态照片与视频分享
- **2160px 超清静态歌词海报**：真粗体矢量填充排版，支持多款背景风格、自定义勾选歌词句与双语翻译。
- **实况动态照片（Live / Motion Photo）与高清视频**：
  - 1:1 复刻歌词页逐字扫光与长音动画，支持带原声导出。
  - 自适应设备硬件能力输出 2K / 1080p High Profile 高码率 MP4。
  - 遵循 Android Motion Photo 1.0（EXIF + XMP）标准封装，并针对三星设备自动启用原生 SEF 双轨索引封装，兼容微信、系统相册、Google Photos、抖音与酷安。

---

## 技术栈

- **语言与构建**：Kotlin、Gradle Kotlin DSL、Android Gradle Plugin 9.x
- **UI 框架**：Jetpack Compose、Wear Compose Material 3、Compose Navigation、Material Icons Extended
- **媒体与播放**：AndroidX Media3 (`ExoPlayer` / `MediaSession`)、`MediaCodec` / `MediaMuxer` 硬件视频编码
- **手表兼容与表盘**：`cc.star0.wear.lib.cnwearoverlay`、Wear Tiles / ProtoLayout、Wear Complications、Watch Face Format v2

---

## 本地构建指南

### 环境要求
- **JDK**：JDK 17 或 JDK 21
- **Android SDK**：Compile SDK 37 / Target SDK 36 / Min SDK 26（`:watchface` 模块 Min SDK 34）
- **Gradle**：9.4+（推荐使用项目 Gradle Wrapper 或 Android Studio 最新版）

### 构建命令

```bash
# 运行单元测试
./gradlew :app:testDebugUnitTest

# 构建主程序 Debug / Release 安装包
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease

# 构建 Wear OS 5/6 原生表盘安装包
./gradlew :watchface:assembleRelease
```

生成的 Release APK 位于：
- 主程序：`app/build/outputs/apk/release/app-release.apk`
- 原生表盘：`watchface/build/outputs/apk/release/watchface-release.apk`

---

## 反馈与联系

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

本项目在构建与运行过程中使用或参考了以下优秀的第三方开源组件、协议研究与资源（应用内「关于 → 开源声明与致谢」页面亦可随时查阅，完整声明见 [OPEN_SOURCE.md](OPEN_SOURCE.md)）：

| 组件 / 项目 | 用途 | 开源协议 / 性质 |
| --- | --- | --- |
| **AndroidX / Jetpack Compose / Wear Compose / Media3** | 双端 UI 框架、表冠交互、表盘复杂功能与音视频播放 | Apache-2.0 |
| **Kotlin & Compose Compiler** | 开发语言与 Compose 编译器 | Apache-2.0 |
| **Material Components for Android / Guava** | 莫奈动态取色、Material 视觉组件与工具库 | Apache-2.0 |
| **[AndroidLiquidGlass (`backdrop`)](https://github.com/Kyant0/AndroidLiquidGlass)** | 手机端液态玻璃背景渲染 | Apache-2.0 |
| **[cnwearoverlay](https://github.com/Star-ZER0/cnwearoverlay)** | 国产全智能手表（小米 / OPPO / 华为）Wear Compose 与表冠触觉适配 | Apache-2.0 |
| **[Shizuku API](https://github.com/RikkaApps/Shizuku-API)** | Shizuku 权限桥接与媒体控制辅助 | MIT |
| **[OpenCC](https://github.com/BYVoid/OpenCC)** | 繁体转简体字符词表 | Apache-2.0 |
| **PairFree / GalaxyBudsClient** | 三星 Galaxy Buds2/3/3 Pro/4 RFCOMM 帧结构、降噪、EQ 与空间音频协议参考 | 协议文档 / GPL-3.0 参考 |
| **TWS-Pods-PC / vivo-tws-watch-control** | vivo / iQOO TWS 蓝牙握手、电量与降噪指令协议参考 | 协议参考 |
| **FreeBuds-Linux / OpenFreebuds / SonyHeadphonesClient** | 华为 FreeBuds 与索尼耳机协议参考 | MIT / 协议参考 |
| **AMLL (`applemusic-like-lyrics`)** | TTML 逐字歌词解析与长音弹跳动画曲线参考 | 协议 / 动效参考 |
| **HarmonyOS Sans SC** | 应用界面与歌词海报字体（版权归华为所有，免费使用） | HarmonyOS Sans 字体许可 |

---

## 开源协议

本项目基于 [GNU General Public License v3.0 (GPL-3.0)](LICENSE) 协议开源。
