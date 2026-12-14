# 第三方开源组件与许可声明 (Third-Party Open Source Notices)

本项目（**云腕音乐 / CloudWrist Music**）基于 [GNU General Public License v3.0 (GPL-3.0)](LICENSE) 协议开源，开发与构建过程中使用了以下第三方开源组件、字体与数据资源。在此向各开源项目作者与社区致谢，并按对应协议保留其版权与许可声明。

---

## 1. 第三方开源库与构建插件

| 组件 / 项目 | 坐标 / 路径 | 版本 | 用途说明 | 开源协议 |
| --- | --- | --- | --- | --- |
| **AndroidX / Jetpack** | `androidx.activity`, `androidx.lifecycle`, `androidx.compose.*`, `androidx.graphics:graphics-shapes` | Compose BOM `2026.06.01` 等 | Android 基础框架与 Jetpack Compose UI | [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) |
| **AndroidX Wear Compose & Tiles** | `androidx.wear.compose:*`, `androidx.wear.tiles:tiles`, `androidx.wear.protolayout:*` | `1.7.2` / `1.4.1` / `1.2.1` | Wear OS 圆形表盘界面、表冠交互与磁贴 | [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) |
| **AndroidX Media3** | `androidx.media3:media3-exoplayer`, `media3-session` | `1.8.0` | 音频播放引擎与 MediaSession 会话控制 | [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) |
| **Kotlin & Compose Compiler** | `org.jetbrains.kotlin.plugin.compose`、Kotlin Stdlib / Coroutines | `2.4.0` | 编程语言、协程与 Compose 编译器插件 | [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) |
| **Material Components for Android** | `com.google.android.material:material` | `1.13.0` | 莫奈动态取色（Celebi / Score / HCT）与 Material 组件 | [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) |
| **Guava for Android** | `com.google.guava:guava` | `33.7.2-android` | 异步 Future 与基础集合工具 | [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) |
| **[AndroidLiquidGlass (Backdrop)](https://github.com/Kyant0/AndroidLiquidGlass)** | `io.github.kyant0:backdrop` | `2.0.1` | 手机端液态玻璃（Liquid Glass）背景与光学渲染效果 | [Apache License 2.0](https://github.com/Kyant0/AndroidLiquidGlass/blob/master/LICENSE) |
| **[cnwearoverlay](https://github.com/Star-ZER0/cnwearoverlay)** | `cc.star0.wear.lib.cnwearoverlay` | `1.3.1` | 国产全智能手表（小米 / OPPO / 华为等）Wear Compose 兼容层与表冠刻度触觉反馈 | [Apache License 2.0](https://github.com/Star-ZER0/cnwearoverlay/blob/main/LICENSE) |
| **[Shizuku API](https://github.com/RikkaApps/Shizuku-API)** | `dev.rikka.shizuku:api`, `dev.rikka.shizuku:provider` | `13.1.5` | 通过 Shizuku 授权辅助获取通知/媒体控制权限 | [MIT License](https://github.com/RikkaApps/Shizuku-API/blob/master/LICENSE) |
| **[OpenCC](https://github.com/BYVoid/OpenCC)** | `app/src/main/resources/opencc/TSCharacters.txt` | 内置词表 | 繁体转简体字符映射（用于曲目名匹配与歌词/元数据繁转简） | [Apache License 2.0](app/src/main/resources/opencc/LICENSE.txt) |
| **[JUnit 4](https://github.com/junit-team/junit4)** | `junit:junit`（仅 `testImplementation`） | `4.13.2` | 本地单元测试框架（不打入正式 APK） | [Eclipse Public License 1.0](https://github.com/junit-team/junit4/blob/main/LICENSE-junit.txt) |

---

## 2. 字体与静态资源声明

- **HarmonyOS Sans SC**（`app/src/main/res/font/harmonyos_sans_sc_regular.ttf`）：
  - 版权归华为技术有限公司（Huawei Technologies Co., Ltd.）所有，依据 [HarmonyOS Sans 字体许可协议](https://developer.huawei.com/consumer/cn/design/resource/) 免费使用，用于应用内排版与歌词海报渲染。
- **OpenCC 繁简转换词表**（`app/src/main/resources/opencc/TSCharacters.txt`）：
  - 来源自 [BYVoid/OpenCC](https://github.com/BYVoid/OpenCC)，其完整 Apache License 2.0 协议文本随词表一并存放于 [`app/src/main/resources/opencc/LICENSE.txt`](app/src/main/resources/opencc/LICENSE.txt)。

---

## 3. 运行时在线接口与数据版权说明

- **歌词与曲目元数据**：应用在运行时按需查询公开歌词与曲目检索接口（如网易云音乐公开接口、LRCLIB 公开 API、Apple iTunes Search API 等），或读取系统媒体会话公开的曲目信息。本仓库不包含、不托管任何受版权保护的音频、歌词或封面文件，所有在线内容的知识产权归原权利人及对应平台所有。
- **代码独立性说明**：本仓库的界面与播放逻辑均为独立编写，未复制其他闭源或未授权项目的源代码。

---

## 4. 协议文本摘要

### MIT License（适用于 Shizuku API）

```text
Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

### Apache License 2.0（适用于 AndroidX、Media3、Kotlin、Material、Guava、AndroidLiquidGlass、cnwearoverlay、OpenCC）

完整协议文本可参阅 [`app/src/main/resources/opencc/LICENSE.txt`](app/src/main/resources/opencc/LICENSE.txt) 或 [https://www.apache.org/licenses/LICENSE-2.0](https://www.apache.org/licenses/LICENSE-2.0)。
