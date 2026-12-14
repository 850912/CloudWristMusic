# 云腕音乐 (CloudWrist Music)

<p align="center">
  <strong>一款面向 Android 手机与 Wear OS 全智能手表的 Material 3 Expressive 通用音乐播放器</strong>
</p>

云腕音乐采用 Jetpack Compose + Wear Compose Material 3 构建，单安装包同时适配手机大屏与圆形智能手表，聚焦沉浸式逐字扫光歌词、莫奈动态取色、跨端曲库管理与高清歌词实况海报导出体验。

---

## 核心特性

### 跨端自适应界面（Phone + Wear OS）
- **双端一套代码自适应**：手机端采用高质感 Material 3 Expressive 大屏布局，手表端采用圆形表盘曲线列表、表冠物理旋钮滚动与边缘按钮交互。
- **莫奈动态色与流光背景**：实时提取当前播放封面主色与辅色，驱动全局主题色与柔和流体背景。
- **国产全智能手表深度适配**：
  - 集成 [`cnwearoverlay`](https://github.com/Star-ZER0/cnwearoverlay)（Gradle ASM 字节码兼容层），自动桥接小米 / OPPO / 华为等国行全智能手表的 Wear Compose 扩展接口与表冠刻度触觉反馈。
  - 针对小米 / Redmi 全智能手表内置专项低内存与轻量化渲染防护，避免高开销模糊与内存峰值引发闪退。

### 沉浸式逐字歌词体验
- **多源歌词精准解析**：支持 YRC、KRC、增强型 LRC 与 AMLL TTML 逐字歌词，支持双语翻译、繁转简、歌词时间偏移微调及对唱/和声区分。
- **长音弹跳发光动画**：针对真正拉长音的音节应用柔和弹跳与扫光动效，并自动过滤「作词 / 作曲 / 前奏编曲 / 间奏 / 版权声明」等无关元数据行。

### 曲库、播放与外设增强
- **本地音乐与离线管理**：支持本地音频扫描、自动补全高清封面与标签、去重检测及批量管理。
- **跨平台聚合收藏**：统一收藏来自不同音源与本地曲库的歌曲，集中管理与快速播放。
- **播放增强工具**：支持均衡器（多预设 + 自定义频段）、倍速播放、睡眠定时、听歌统计、桌面小组件及多品牌蓝牙耳机电量/降噪控制。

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
- **手表兼容**：`cc.star0.wear.lib.cnwearoverlay`、Wear Tiles / ProtoLayout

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

# 构建 Debug 安装包
./gradlew :app:assembleDebug

# 构建 Release 安装包（开启 R8 混淆与资源压缩）
./gradlew :app:assembleRelease
```

生成的 Release APK 位于 `app/build/outputs/apk/release/app-release.apk`。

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

## 第三方开源声明

本项目在构建与运行过程中使用了以下优秀的第三方开源组件与资源，完整声明与协议详情见 [OPEN_SOURCE.md](OPEN_SOURCE.md)：

| 组件 / 项目 | 版本 / 路径 | 用途 | 开源协议 |
| --- | --- | --- | --- |
| **AndroidX / Jetpack Compose / Wear Compose / Media3** | BOM `2026.06.01` / `1.7.2` / `1.8.0` | 双端 UI 框架、表冠交互与音视频播放 | Apache-2.0 |
| **Kotlin & Compose Compiler** | `2.4.0` | 开发语言与 Compose 编译器 | Apache-2.0 |
| **Material Components for Android** | `1.13.0` | 莫奈动态取色与 Material 视觉组件 | Apache-2.0 |
| **Guava for Android** | `33.7.2-android` | 异步与集合工具库 | Apache-2.0 |
| **[AndroidLiquidGlass (`backdrop`)](https://github.com/Kyant0/AndroidLiquidGlass)** | `2.0.1` | 手机端液态玻璃背景渲染 | Apache-2.0 |
| **[cnwearoverlay](https://github.com/Star-ZER0/cnwearoverlay)** | `1.3.1` | 国产全智能手表（小米 / OPPO / 华为）Wear Compose 与表冠触觉适配 | Apache-2.0 |
| **[Shizuku API](https://github.com/RikkaApps/Shizuku-API)** | `13.1.5` | Shizuku 权限桥接与媒体控制辅助 | MIT |
| **[OpenCC](https://github.com/BYVoid/OpenCC)** | `TSCharacters.txt` | 繁体转简体字符词表 | Apache-2.0 |
| **[JUnit 4](https://github.com/junit-team/junit4)** | `4.13.2`（仅测试） | 本地单元测试框架 | EPL-1.0 |
| **HarmonyOS Sans SC** | `harmonyos_sans_sc_regular.ttf` | 应用界面与歌词海报字体（版权归华为所有，免费使用） | HarmonyOS Sans 字体许可 |

---

## 开源协议

本项目基于 [GNU General Public License v3.0 (GPL-3.0)](LICENSE) 协议开源。
