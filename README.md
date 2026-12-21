# XPlayer

一个属于个人的 Android 音视频播放器 —— 把 **MX Player**（视频）和 **APlayer**（音乐）的长处合到一起，并且可以随意改成自己想要的样子。

> 音乐是**私有曲库**：只显示你通过「导入歌曲」主动上传的音频（复制进应用私有目录，可附带同名 `.lrc` 歌词）；视频保持扫描本机 Movies 等目录。音乐导航精简为「歌单 / 全部歌曲」两个 Tab（歌单在左、全部歌曲在右）。

> 歌曲行显示属性可调：右上角调节图标打开「歌曲显示设置」，**歌名固定显示**；封面、歌手、专辑、时长、码率、格式可单独开关，并有「全部显示」总开关（关闭后只显示歌名），设置持久化保存。歌单行只显示歌单名与歌曲数，不显示图标。

> 视频页没有导航栏：只有用户自建的**视频播放单**（新建/重命名/删除/添加或移出视频/整单播放），右下角仿 MX Player 的**最近播放**直达按钮（历史图标，按最近播放时间倒序，最多 50 个）。歌曲与视频列表行之间带细分隔线。

> License: GPL-3.0 · 语言: Kotlin · UI: Jetpack Compose (Material 3) · 最低支持: Android 7.0 (API 24)

## 为什么要做这个

手机上的两个播放器各有所长，但都缺一半：

| | MX Player | APlayer |
| --- | --- | --- |
| 视频 | 强（手势、倍速、字幕、硬解） | 无 |
| 音乐 | 弱 | 强（歌词、标签、曲库、WebDAV） |
| 可定制 | 闭源，改不了 | 开源，但架构是纯音乐向 |
| 统一媒体库 | 无 | 无 |

于是有了 XPlayer：**一个应用、一套媒体库、两个播放内核**。

## 架构

```
┌─────────────────────────────────────────────┐
│  Compose UI (Material 3)                     │
│  歌单 / 全部歌曲 ｜ 视频播放单 / 最近播放        │
├─────────────────────────────────────────────┤
│  Media Library (Room)                        │
│  私有曲库(上传) · 视频扫描 · 歌单 · 标签 · 进度  │
├──────────────────┬──────────────────────────┤
│  音频内核          │  视频内核                  │
│  Media3/ExoPlayer │  libmpv (含 FFmpeg)       │
│  + MediaSession   │  软解/硬解 · 字幕 · 音轨     │
├──────────────────┴──────────────────────────┤
│  歌词引擎 (LRC/QRC 逐字/内嵌/本地/在线)         │
└─────────────────────────────────────────────┘
```

### 双内核的理由

- **音频用 Media3/ExoPlayer**：系统级集成好——通知栏控制、蓝牙 AVRCP、锁屏、CarPlay/Android Auto、MediaSession 生态都是现成的，省电，且 APlayer 已验证这条路可行。
- **视频用 libmpv**：格式兼容性天花板（MKV/AV1/HEVC/杜比/字幕/多音轨），MX Player 的 H/W+ 内核本质就是 FFmpeg + 硬解，libmpv 同样具备且开源。

## 参考项目

| 项目 | 许可 | 用途 |
| --- | --- | --- |
| [APlayer](https://github.com/rRemix/APlayer) | GPL-3.0 | 音乐库设计、歌词引擎、标签读取、扫描逻辑 |
| [mpvKt](https://github.com/abdallahmehiz/mpvKt) | Apache-2.0 | libmpv 集成、视频 UI |
| [mpv-android-lib](https://github.com/abdallahmehiz/mpv-android) | MIT | 视频播放内核（预编译 AAR） |
| MX Player | 闭源 | **仅交互设计参考**，不使用其代码 |

## 开发环境

Windows + JDK 21 + Android SDK（platform-37.0 / build-tools-37.0）。

```bash
# 首次需要 local.properties 指向 SDK
echo "sdk.dir=D:\\Android\\Sdk" > local.properties

./gradlew assembleDebug      # 产出 app/build/outputs/apk/debug/
./gradlew installDebug       # 装到已连接设备
```

## 路线图

- **M1** 工程骨架 + 工具链跑通，出第一个能装的 APK
- **M2** 媒体库：扫描、Room 存储、列表 UI（歌曲/专辑/艺人/文件夹）
- **M3** 音频播放：Media3 内核、后台服务、通知栏、锁屏
- **M4** 歌词：LRC/逐字/内嵌/在线，播放页 + 桌面歌词
- **M5** 视频播放：libmpv 内核、手势、字幕、倍速
- **M6** 整机验收 + 调试 APK 交付
- **M7** 私人化：私有曲库（SAF 导入到应用私有目录 + 同名歌词关联）、歌单管理（新建/重命名/删除/增删歌曲/整单播放）；音乐导航精简为「全部歌曲 / 歌单」，移除顶栏标题与刷新按钮
- **M8** 工具链升级：platform-37.0 + compileSdk/targetSdk 37 + Compose BOM 2026.09.00（Compose 1.12.1）
- **M9** 歌曲显示属性可调（DataStore 持久化总开关+六项开关，歌名固定）+ 内嵌封面提取与展示（列表/播放页）+ 歌单行去图标
- **M10** 视频页去导航栏，改为「视频播放单」（复用歌单表 + `type=1`，Room v4 迁移）；右下角最近播放直达按钮 + 最近播放页；歌曲/视频列表行间分隔线
- **M11** 音乐页导航顺序调整为「歌单（左）/ 全部歌曲（右）」，默认进入歌单页；歌单详情、FAB、导入/新建入口随 Tab 索引同步

详见 [docs/DESIGN.md](docs/DESIGN.md)。
