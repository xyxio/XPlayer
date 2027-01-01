# XPlayer 设计文档

> 状态：M1~M71 已完成（M5 视频、M7 私有曲库+歌单、M8 SDK 37 升级、M9 显示设置+封面、M10 视频播放单+最近播放、M11 音乐导航顺序、M12 倍速+定时+主题、M13 视频手势+AI 字幕、M14 倍速条+夜间模式、M15 倍速分段档位、M16 固定倍速、M17 歌曲序号、M18 滑动切换+返回键逐级返回、M19 列表布局修正、M20 播放页优化+标签编辑+裁剪、M21 播放页去封面、M22 统一滑动导航、M23 去位置数字、M24 手势返回优化、M25 视频导入、M26 播放单内导入视频+控制行布局、M27 拖拽排序、M28 添加引用原文件、M29 迷你播放条、M30 去视频根页添加按钮、M31 视频显示设置、M32 视频行更多菜单+移出确认、M33 返回音乐侧逻辑修正、M34 横竖屏切换、M35 对称导航+文件夹添加、M36 自动横竖屏+状态栏避让+空态精简、M37 视频控制栏单行透明重做、M38 视频播放页返回键修复、M39 导入按名称排序+拖拽落位重做、M40 批量多选操作、M41 视频标题取真实文件名、M42 AI 字幕引擎改进、M43 歌词文件夹与音乐设置抽屉+UI 微调、M44 左侧滑出抽屉重做、M45 精简（只认 .lrc、去提示文字）、M46 抽屉单页化、M47 拉出触发范围放宽到全页右滑、M48 抽屉设置页极简化、M49 去头部色块横幅、M50 去数量+移除确认弹窗、M51 遮罩左滑关闭、M52 拖拽双向对称+去遮罩水波纹、M53 修复全页手势拦截点击+真机补充我的华语歌词、M54 抽屉去音乐大标题+两级分隔线、M55 抽屉去头部只留滑动开合、M56 图标列对齐+迷你条四键+右缘收紧、M57 通知栏媒体控件加「循环方式」按钮、M58 锁屏媒体卡片、M59 播放页编辑标签入口、M60 标签编辑只留歌名/歌手、M61 视频手势与设置面板重做、M62 视频音量/亮度与系统同步+控制栏图标化+倍速抽屉+随机循环（最终版 12:10:45 真机复测通过）、M63 视频播放单序号、M64 视频播放进度记录+续播+最近播放进度显示（含扫描保留播放记录修复）、M65 播放历史序号+进度条、M66 系统默认音乐/视频播放器+外部文件打开（冷启动）、M67 长按倍速条紧凑样式、M68 视频顶栏标题行上提、M69 拖动进度预览卡片+双点、M70 固定倍速加 0.25x 档、M71 字幕下移+预览取帧修复+长按倍速位移换档/微震动/空闲小药丸 均真机验证）· 最后更新 2027-01-01

## 1. 目标与边界

**目标**：一个应用同时替代 MX Player（视频）与 APlayer（音乐），并支持个人定制功能。

**不做**：不做流媒体音乐平台的账号体系（不做"网易云/QQ音乐客户端"），在线能力仅限歌词匹配与远程文件直连（WebDAV 等）。

## 2. 技术选型（已定）

| 层 | 选型 | 理由 |
| --- | --- | --- |
| 语言 | Kotlin 2.4.21 | 与两个参考项目一致，可互相借鉴 |
| UI | Jetpack Compose + Material 3 | 声明式，主题/皮肤定制容易 |
| 音频内核 | Media3 1.9.0（ExoPlayer + MediaSession） | 系统级集成：通知栏、锁屏、蓝牙、Android Auto |
| 视频内核 | libmpv（`io.github.abdallahmehiz:mpv-android-lib-android:0.2.2`，MIT） | 格式兼容性天花板，含 FFmpeg，四 ABI 预编译 |
| 存储 | Room + DataStore | 曲库用 Room，设置用 DataStore |
| 图片 | Coil 3 | 封面与视频缩略图 |
| DI | 待定（Hilt 或手写 ServiceLocator） | M2 再定 |
| 许可 | GPL-3.0 | 用户已确认公开并接受传染 |

**ABI 策略**：debug 只打 `arm64-v8a` + `x86_64`（真机 + MuMu），release 用 ABI splits 出多渠道包，避免 APK 超过 100MB。

## 3. 模块划分

```
:app                  主模块（UI + 业务）
:core:domain          纯 Kotlin 领域模型（MediaItem/Playlist/Lyric）
:core:data            Room、扫描、标签读取
:core:player-audio    Media3 封装
:core:player-video    libmpv 封装
:core:lyrics          歌词解析与提供器
```

M1 先单模块 `:app` 跑通工具链，M2 起再拆模块，避免过早复杂化。

## 4. 数据模型草案

```
MediaTrack
  id, uri, title, artist, album, albumArtist, durationMs, bitrate,
  size, year, genre[], trackNumber, discNumber,
  kind (AUDIO|VIDEO), mimeType, lastModified, dateAdded,
  playCount, lastPlayedAt, isFavorite

Album      (albumArtist + album 聚合)
Artist     (artist 聚合)
Folder     (父目录路径, 递归统计)
Playlist   (name, orderedTrackIds, isSmart)
PlayState  (trackId, positionMs, completed)   ← 断点续播
LyricEntry (trackId, source, format, data)    ← 缓存歌词
```

## 5. 与参考项目的关系

**APlayer（GPL-3.0）** — 许可相同，可直接移植代码，重点复用：
- `lyric/` 23 个文件：LRC 解析、逐字歌词、QRC/酷狗/网易解密、多提供器优先级与打分
- 媒体扫描与标签读取流程
- WebDAV（sardine-android）接入方式
- 桌面歌词 Widget 实现

移植时保留原版权声明，并在 `NOTICE.md` 登记。

**mpvKt（Apache-2.0）** — 可并入 GPL 项目（Apache-2.0 → GPL-3.0 单向兼容）：
- `MPVView.kt`（86 行）SurfaceView + surface 生命周期绑定
- 键盘映射 `KeyMapping` 处理
- mpv option/property 的封装习惯

**MX Player（闭源）** — 只借鉴交互设计：手势区（左亮度/右音量/横屏 seek）、长按倍速、字幕样式面板、连续播放。不反编译、不使用其任何资源。

## 6. 里程碑

- **M1 工具链跑通**：骨架 + 首次 assembleDebug 成功 + git 初始化
- **M2 媒体库**：存储权限、MediaStore 扫描入库、四视图列表 UI
- **M3 音频播放**：播放页、后台服务、通知栏、播放模式、队列管理
- **M4 歌词**：移植 APlayer 歌词引擎、播放页歌词视图、桌面歌词
- **M5 视频播放**：libmpv 接入、手势控制、字幕/音轨/倍速
- **M6 私人化功能**：待用户列出需求后细化
- **M7 私有曲库 + 歌单**：音乐只展示用户通过 SAF 导入的歌曲（复制到 `filesDir/music`，歌词复制到 `filesDir/lyrics` 并按同名自动关联）；`media_track` 增加 `uploaded` / `lyricPath` 列（Room v2 迁移）；新增 `playlist` / `playlist_song` 表；音乐 Tab 仅保留「全部歌曲 / 歌单」，顶栏标题与刷新按钮移除；视频 Tab 保持原 4 视图
- **M8 工具链升级**：`platforms;android-37.0`，compileSdk/targetSdk 37，Compose BOM 2026.09.00（Compose 1.12.1）
- **M9 歌曲显示属性可调 + 封面 + 歌单精简**：
  - `SongDisplaySettings`（`data/prefs/`，DataStore Preferences `song_display`）：封面 / 歌手 / 专辑 / 时长 / 码率 / 格式六个独立开关 + 总开关 `all`；歌名固定显示；改动即时生效并持久化
  - 音乐 Tab 的 TabRow 右侧「调节」图标打开设置面板（`SongDisplaySettingsDialog`）
  - 歌曲行 `TrackRow` 按设置渲染：封面列（真实内嵌封面或占位图标）、副信息 `歌手 · 专辑 · 时长 · 码率 · 格式` 按开关拼接；歌单详情页同样遵循
  - 内嵌封面：导入时 `MediaMetadataRetriever.getEmbeddedPicture()` 提取到 `files/covers/<id>.img`（Room v3 `coverPath` 列，迁移 2→3）；已有歌曲启动时 `backfillCovers()` 回填；删除歌曲一并清理；播放页大图也显示真实封面
  - 歌单列表行与「添加到歌单」弹窗去掉歌单图标，只显示歌单名 + 歌曲数
- **M10 视频播放单 + 最近播放 + 行分隔线**：
  - 视频 Tab 移除原「视频 / 专辑 / 艺人 / 文件夹」导航栏，只保留**视频播放单**列表；`playlist.type`（0=歌曲歌单，1=视频播放单）复用同一套表与 `playlist_song` 关联，Room v4 迁移 `ALTER TABLE playlist ADD COLUMN type INTEGER NOT NULL DEFAULT 0`
  - 视频播放单支持：新建（创建后直接进入详情）、重命名、删除（不删视频文件）、从手机视频多选添加、移出、整单顺序播放、单个视频「添加到播放单」
  - 右下角仿 MX Player 的**最近播放**直达按钮（`History` 图标，位于新建播放单 FAB 上方）：点击进入最近播放页，按 `lastPlayedAt DESC` 显示最近播放过的视频（最多 50 个），点击即可直接播放；播放视频时 `MainActivity` 调用 `libraryVm.markVideoPlayed(id)` 写入 `bumpPlayCount`
  - 列表行间分隔线 `RowSeparator`：歌曲「全部歌曲」、歌单详情、视频播放单详情、最近播放页统一使用（0.5dp，左右 16dp 缩进，`outlineVariant` 50% 透明）
  - 扫描后 `playlistDao.pruneMissing()` 清理已不存在的曲目关联
- **M11 音乐导航顺序**：`AUDIO_TABS = ["歌单", "全部歌曲"]`，歌单在左（索引 0，默认选中）、全部歌曲在右（索引 1）；歌单详情判断 `tab == 0`、新建歌单 FAB 对应索引 0、导入歌曲 FAB 对应索引 1，内容分支同步交换；视频页不受影响
- **M12 倍速播放 + 定时播放 + 深色浅蓝主题**（仿 APlayer `SpeedDialog` / `TimerDialog` / `SleepTimer`）：
  - 倍速：`PlayerViewModel.speed`（StateFlow）+ `setSpeed(v)`（0.5–2.0，`PlaybackParameters(v, 1.0f)` 保持音调），SharedPreferences `xplayer_playback` 持久化；起播/切歌/控制器就绪时重新应用。播放页底部「倍速 1.5x」AssistChip 打开 `SpeedDialog`：预设 `0.5/0.75/1.0/1.25/1.5/2.0` + 自定义输入（越界红字提示）+「恢复 1.0x」；非 1.0x 时徽标高亮
  - 定时播放：`PlayerViewModel.timer`（TimerUi: running/remainingMs/totalMs/exitAfterFinish）+ `startTimer(minutes)` / `cancelTimer()` / `setTimerExitAfterFinish()`；用 `SystemClock.elapsedRealtime()` 计算剩余、250ms 刷新倒计时；到点 `onTimerFinished()` 调 `controller.pause()`（保留进度），若「到点后退出应用」开启则 Toast 后结束进程（仿 APlayer ExitReceiver）。`TimerDialog`：预设 10/15/30/45/60/90 分钟 + 自定义 1–600 分钟 + 到点退出开关 + 进行中显示剩余/取消定时；进行中顶栏与底部按钮显示 `mm:ss` 倒计时
  - 主题：`Theme.kt` 改为固定 `darkColorScheme`（`primary = #7CC4FF` 浅蓝、`background/surface = #0E131A` 深蓝黑、`surfaceVariant = #1B2532`、`onSurfaceVariant = #9FB3C8`、`outlineVariant = #2B3A4C`），移除 `dynamicDarkColorScheme/dynamicLightColorScheme` 与 `isSystemInDarkTheme` 分支，避免随壁纸变暗绿；`themes.xml` 启动窗口改深色 + `colors.xml` 定义 `xplayer_background`
- **M13 视频手势升级 + AI 识别字幕**（仿 B 站）：
  - 手势（`VideoScreen.kt`）：单击=控制栏显隐；**双击=暂停/继续**（替换原双击 ±10s，±10s 保留为控制栏按钮）；**长按=临时 2.0x 倍速**（`detectTapGestures(onLongPress)` → `viewModel.beginBoost(2.0)`，独立 `pointerInput` 在 `PointerEventPass.Final` 观察所有指针抬起 → `endBoost()` 恢复用户倍速；顶部浅蓝胶囊「2.0x 倍速中」）；eof 后 `togglePause` 改为 seek 0 + 取消暂停（重播）
  - AI 字幕 `video/asr/AsrEngine.kt`：内置 `assets/vosk-model-small-cn-0.22.zip`（44MB，Vosk 0.3.75，Apache-2.0，`libvosk.so` 含 arm64-v8a/armeabi-v7a/x86/x86_64 + JNA）；首次使用时解压到 `filesDir/asr-model`；用独立 libmpv 实例 `vo=null, vid=no, ao=pcm, ao-pcm-file=<pcm>, ao-pcm-waveheader=no, audio-samplerate=16000, audio-channels=mono, audio-format=s16, untimed=yes` 导出音轨（注意 mpv 的 audio-format 合法值为 u8/s16/s32/float/double，写成 s16le 会被忽略回退 float 导致识别乱码）；Vosk `Recognizer(16000f).setWords(true)` 流式识别取词级时间戳；`buildCues` 按停顿>0.9s/句末标点/时长>4s/12字断行、中文词间不加空格、行间时间不重叠；输出 SRT+VTT 到 `filesDir/subtitles/<videoId>/`
  - 播放页字幕：右上角字幕图标打开 `SubtitlePanel`（底部面板，深色+浅蓝）：未生成→「AI 识别字幕」按钮 + 进度条（加载模型/提取音轨/识别中带实时 partial 文本）+ 取消；已生成→显示行数、显示开关、字幕列表（当前行高亮）、删除字幕/重新识别；失败→红字原因 + 重试；`loadCurrent` 自动加载 `loadCached(videoId)` 缓存并默认显示；字幕由 Compose 叠加层渲染（贴视频画面底边、半透明底、随 `subtitleAt(positionMs)` 切换），不使用 libmpv sub-add（避免默认巨大字体压住控制栏）
- **M14 长按倍速条 + 夜间模式**：
  - 倍速条 `BoostSpeedBar`（Canvas 绘制，`rememberTextMeasurer` + `drawText`）：半透明深灰圆角胶囊（`#B3333333`，18dp 圆角）；上排刻度 `0.5x/1.0x/1.5x/2.5x/3.0x` + 两端 `0.25x` / `4.0x`；滑轨（未选 `#8A8A8A`、已选 `#D8D8D8`）+ 白色刻度点（0.25/0.5/0.75/1/1.25/1.5/1.75/2/2.25/2.5/3/3.5/4.0）+ 浅蓝滑块圆点（`#7CC4FF`）；下排当前倍速浅蓝高亮 + 白色「 Speed Playing」（如「2.0x Speed Playing」）
  - 交互：长按 500ms 进入（默认 2.0x）；长按后不松手左右滑动，按倍速条轨道位置映射 0.25x–4.0x（`BoostBarGeo.ratioFor`，实时 `viewModel.setBoostSpeed`）；倍速条自身也支持点击/横向拖动直接调速；松手 `endBoost()` 恢复用户常驻倍速（`VideoUiState.boostSpeed` 独立于 `speed`，不影响音乐/视频常驻倍速设置）
  - 夜间模式：`VideoUiState.nightMode` + `VideoPlayerViewModel.toggleNightMode()/setNightMode()`，SharedPreferences `xplayer_video` 持久化；顶栏月亮图标（`Icons.Default.DarkMode`，开启时浅蓝高亮）；画面层之上、字幕/控件之下加 `Color(0x73000000)` 暗色遮罩（降低画面亮度，字幕与控件保持明亮）
- **M15 倍速条改为分段档位**：去掉 0.25x 无极调速；`BOOST_STOPS = [0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5, 4.0]` 共 8 档等距排列，每档一个刻度标签与圆点，当前档位浅蓝高亮 + 滑块；`VideoPlayerViewModel.snapBoostSpeed()` 把任意输入吸附到最近 0.5x 档位，`beginBoost`/`setBoostSpeed` 均走吸附，长按后滑动按轨道比例映射 0.5–4.0 再吸附；下排仍显示「当前档位 + Speed Playing」
- **M16 常规固定倍速**：`VideoUiState.speed` 为常驻倍速（`FIXED_SPEED_STOPS = [0.5..4.0]` 8 档）；`setSpeed(v)` 吸附 0.5x 档位、写入 SharedPreferences `xplayer_video` 的 `fixed_speed`、立即 `mpv.setPropertyDouble("speed", v)`（长按临时倍速中则只记常驻值，松手恢复）；`ensureMpv`/`loadCurrent`/`attachSurface` 均重新应用常驻倍速（新实例、切视频后仍保持）；视频播放页顶栏新增倍速按钮（`Surface` 胶囊，显示 `formatFixedSpeed(state.speed)`，非 1.0x 时浅蓝高亮），点击弹出 `FixedSpeedPanel` 底部面板：标题「固定倍速」+ 说明 + 4×2 档位网格（选中浅蓝）+ 当前值提示 +「恢复原速」；长按倍速条松手 `endBoost()` 恢复到常驻 `speed`
- **M17 歌曲序号**：`TrackRow` 增加 `index: Int?` 参数（null = 不显示）；「全部歌曲」与歌单详情传 `i + 1`，行首渲染右对齐固定宽（32dp）序号 + 12dp 间距，再接封面列；视频列表（播放单详情/最近播放）不传序号保持原样
- **M18 手势导航优化**：
  - 音乐 Tab 左右滑动切换：两个 Tab 页改为 `HorizontalPager`（`rememberPagerState { AUDIO_TABS.size }`），`LaunchedEffect(tab)` 双向同步 `tab ↔ pagerState.currentPage`（点 Tab 跳页、滑动翻页均同步指示条与 FAB）
  - 返回键逐级返回：`LibraryScreen` 内 `BackHandler`（声明在派生状态 `isAudio/inVideoDetail/inRecentVideos` 之后）：歌单详情（`tab==0 && selectedPlaylist!=null`）→ `closePlaylist()`；最近播放页（`inRecentVideos`）→ `closeRecentVideos()`；播放单详情（`inVideoDetail`）→ `closeVideoPlaylist()`；根页无 BackHandler，交给系统（退出应用）
  - `VideoScreen` 改为 `onBackHandled: () -> Boolean` 回调（默认 false）：字幕/倍速面板打开时返回键先关面板；否则交给 `onBackHandled()` 判定媒体库内层级（MainActivity 里按 LibraryViewModel 的视频层级关闭），返回 false 才退出视频页
- **M19 列表布局修正**：序号列从固定 32dp 改为 `widthIn(min = 26.dp)`、序号与内容间距 12dp→10dp、行左 padding 16dp→8dp（序号贴屏幕左缘）；全部 5 处列表 `LazyColumn` 加 `Modifier.fillMaxSize()`——修正 HorizontalPager 页内 LazyColumn 未填满高度导致内容被垂直居中的问题
- **M20 播放页优化 + 标签编辑 + 裁剪**：
  - 播放模式单按钮：`cyclePlayMode()` 循环（shuffle on→REPEAT_ONE→ALL；顺序→shuffle on），UI 依 `playMode: StateFlow<PlayMode>`（SEQUENTIAL/SHUFFLE/REPEAT_ONE）切换 Repeat/Shuffle/RepeatOne 图标与非顺序高亮，替代原 shuffle+repeat 两按钮
  - 歌词默认显示：`showCover` 由 `hasLyrics` 驱动（有歌词显示歌词、无歌词显示封面），移除右上角切换按钮；**修复两处预存 bug**——① `LyricFinder` 同名基准误取目录名（`parentPath` 尾段 "music"）导致同目录 .lrc 永远匹配不上，改为取 `filePath` 文件名去扩展名；② `lastLyricTrackId` 哨兵值 -1 撞上传歌曲 id（夜曲=-1）导致其歌词永不加载，改 `Long.MIN_VALUE`；进入播放页 `LaunchedEffect(Unit)` 强制加载一次（重复进入同一首时 currentIndex 不变不触发）
  - 编辑标签：菜单「编辑标签」→ `EditTagsDialog`（歌名必填/歌手/专辑预填）→ `dao.updateTags`（仅 uploaded=1）持久化，Room Flow 列表即时刷新
  - 裁剪歌曲：菜单「裁剪歌曲」→ `TrimDialog`（起止秒校验 0≤start<end≤时长 + 进度条）→ `AudioTrim.trimToWav`：独立 libmpv 实例 `ao=pcm` + `start/length` + `untimed` 导出 s16 44.1kHz 立体声裸 PCM，补 44 字节 WAV 头；`MusicImporter.insertFile` 读时长入库新条目「原标题(剪辑)」（`MediaRepository.trimSong` 状态机 Idle/Running/Done/Failed → snackbar）；原歌保留
- **M21 播放页去封面**：歌词区改为 `if (hasLyrics) LyricColumn else 居中「无歌词」文本（未在播放时显示「未在播放」）`，删除封面 Surface/AsyncImage 分支与 `showCover`/`coverPath` UI 状态；`coverPath` StateFlow 保留在 VM 备用
- **M22 统一滑动导航**：媒体库内容区改为单一 `HorizontalPager`（3 页：0=歌单、1=全部歌曲、2=视频），TabRow 行仅在音乐侧显示；三向同步——`LaunchedEffect(tab)` 点 Tab 跳页（仅 currentPage<2）、`LaunchedEffect(kind)` 点 SegmentedButton 跳页（VIDEO→page2，AUDIO→回 tab 所在页）、`LaunchedEffect(currentPage)` 滑动驱动 tab 与 kind（page≤1→AUDIO+tab=p，page2→VIDEO）；视频 Tab 的 LazyColumn 补 `fillMaxSize()`（此前漏掉导致 Pager 页内垂直居中）
- **M23 去播放位置数字**：删除 `PlayerScreen` 顶栏 `Text(if (ui.currentIndex >= 0) "${ui.currentIndex + 1}" else "")`（当前列表第几首的指示），顶栏仅剩返回键与定时倒计时 chip
- **M24 手势与返回优化**：
  - 视频→音乐固定落全部歌曲：删除 `LaunchedEffect(kind) { tab = 0 }`（kind 一变化就把 tab 重置为歌单，是右滑总落歌单的根因）；`LaunchedEffect(kind)` 的 AUDIO && currentPage==2 分支改为 `setTab(1); scrollToPage(1)`
  - 歌曲播放页返回键：`PlayerScreen` 新增 `BackHandler`（弹窗打开先关弹窗，否则 `onBack()` 回媒体库）；`tab` 从 `rememberSaveable` 提升为 `LibraryViewModel.audioTab` StateFlow（`setAudioTab`），进入播放页再返回能恢复进入前的音乐 Tab
  - 视频子层级禁左滑：`HorizontalPager(userScrollEnabled = !(kind == VIDEO && (inVideoDetail || inRecentVideos)))`，在播放单详情/最近播放页内滑动不响应
- **M25 视频导入**：`MusicImporter.importVideos(uris)` 用 `OpenMultipleDocuments` + `video/*` 选中的视频复制到 `filesDir/videos`，MediaMetadataRetriever 读时长/标题后入库 `MediaTrack(kind=VIDEO, uploaded=true, id=负数)`；`dao.findByDisplayName(name, VIDEO)` 去重（含扫描来的同名条目），重复项跳过并提示「没有导入新视频」；`MediaRepository._videoImportState` → `LibraryViewModel.videoImportState` → snackbar；视频根页 FAB 列新增 `ExtendedFloatingActionButton("导入视频")`
- **M26 播放单内导入视频 + 控制行布局**：
  - 播放单详情 FAB：`inVideoDetail` 分支由 `FloatingActionButton(PlaylistAdd, 添加视频)` 改为 `ExtendedFloatingActionButton("导入视频")`，`onClick` → `videoPickerForPlaylist.launch(arrayOf("video/*"))`（系统文件管理器 DocumentsUI 多选）；选完后 `viewModel.importVideos(uris, addToVideoPlaylistId = selectedVideoPlaylist)`：`MusicImporter.importVideos` 收集 `importedIds`（含「库里已存在的同名条目」），`MediaRepository` 调 `playlistDao.append(id, ids, now)` 加入播放单，`VideoImportResult(addedToPlaylist)` summary 显示「已加入 N 个视频到播放单」；移除旧 `AddVideosDialog`/`addVideosTo` 列表选视频路径
  - 音乐播放页控制行：`Row(fillMaxWidth, SpaceEvenly)` 五槽顺序改为 模式循环按钮 → 上一首 → 播放(72dp 居中) → 下一首 → 占位 `IconButton({}){ Icons.Default.MoreHoriz 半透明 }`，播放键始终居中
- **M27 拖拽排序**：
  - DB v5（`MIGRATION_4_5`）：`playlist` 加 `position INTEGER DEFAULT 0`（歌单/视频播放单列表自定义排序），`media_track` 加 `sortOrder INTEGER DEFAULT 0`（全部歌曲自定义排序）；读取改为 `ORDER BY position ASC, createdAt DESC` / `ORDER BY sortOrder ASC, dateAdded DESC, title`；新建歌单 position = maxPosition+1 追加尾部
  - 写回：`PlaylistDao.reorder(ids)` / `reorderSongs(playlistId, trackIds)`、`MediaTrackDao.reorderUploaded(ids)`（事务内逐条 UPDATE，position/sortOrder=0..n-1）；Repo `reorderPlaylists / reorderPlaylistSongs / reorderUploadedSongs` → VM 同名方法（viewModelScope.launch）
  - UI（`Reorder.kt`）：`DragHandle`（≡ `Icons.Default.DragHandle`，40dp，`pointerInput` + `detectDragGesturesAfterLongPress`，长按高亮）；`rememberReorderState(ids, rowHeightPx, onReorder)` 管理 `displayIds`（mutableStateListOf）/ `draggingIndex` / `dragOffset`，拖动偏移跨越槽位高度即交换并支持多次换位；松手有变化才提交。5 处列表（歌单列表、歌单详情、全部歌曲、视频播放单列表、视频播放单详情）改用 `reorder.displayIds` 渲染并在行尾（菜单/删除按钮旁）加 `DragHandle`，拖动行浅蓝高亮；「最近播放」保持时间倒序不加拖拽

## 8. M7 数据模型补充（私有曲库）

```
MediaTrack
  uploaded   Boolean  // 1=用户导入（id 为负数，避免与 MediaStore 正数 id 冲突），0=MediaStore 扫描
  lyricPath  String?  // 随歌导入的私有 .lrc 绝对路径，歌词优先读取
Playlist     (id, name, createdAt)
PlaylistSong (playlistId, trackId, position, addedAt)  // 外键级联删除
MediaTrack.coverPath  String?  // 内嵌封面缓存绝对路径（filesDir/covers/<id>.img）
```

- 导入：`ActivityResultContracts.OpenMultipleDocuments` → `MusicImporter` 复制到私有目录 → `MediaMetadataRetriever` 读标签 → 入库；重复文件按 `displayName` 跳过。
- 删除歌曲：同时删除私有音频、私有歌词、歌单关联与记录。
- 扫描只负责视频；重新扫描不会影响上传歌曲（`deleteMissing` 仅清理 `uploaded=0`）。
- 歌词查找优先 `lyricPath`，其次原有同目录/MediaStore 同名匹配。

## 7. 已知风险

| 风险 | 说明 | 应对 |
| --- | --- | --- |
| MuMu 硬解弱 | 模拟器 GPU 解码支持不全，视频测试可能失真 | 视频内核默认软解；关键验证需真机 |
| Android 13+ 权限 | 媒体权限细分（IMAGE/VIDEO/AUDIO），旧路径需 MANAGE_EXTERNAL_STORAGE | 优先 MediaStore + 分区存储 |
| libmpv 包体积 | 单 ABI 约 45MB so | ABI splits + 按需下载解码器（远期） |
| APlayer 子模块 | taglib/media3/libsmb2 是 git submodule，未拉取 | 移植时按需拉取，或改用 MediaMetadataRetriever |
- **M28 添加改为直接引用原文件（UI 文案统一为「添加」）**：
  - 入口：全部歌曲页 FAB「添加歌曲」、视频根页 FAB「添加视频」、歌单详情 FAB 改为 `ExtendedFloatingActionButton("添加歌曲")`（原为列表勾选的 `AddSongsDialog`，已移除）、播放单详情 FAB「添加视频」；均走系统文件管理器 `OpenMultipleDocuments`（音频 `*/*`，视频 `video/*`）；歌单详情选中的音频经 `viewModel.importSongs(uris, addToPlaylistId)` 添加后自动 `playlistDao.append`；`MusicImporter.importedSongIds` / `importedIds` 记录新增或复用条目 id
  - 引用而非复制：`MediaTrack` 新增 `contentUri: String?`（Room v6，`MIGRATION_5_6`）；`MusicImporter.import / importVideos` 只读 `OpenableColumns`、`MediaMetadataRetriever.setDataSource(context, uri)` 获取元数据，条目 `contentUri=filePath=uri.toString()`（uploaded=true, id 负数），不再复制媒体文件；`.lrc` 歌词仍复制到私有 lyrics 目录，内嵌封面仍缓存小图 `files/covers/<id>.img`；添加时 `takePersistableUriPermission(READ)` 持久化 SAF 授权（否则进程重启后读取 SecurityException）；按 `contentUri` 或 `displayName` 去重（扫描库已有条目复用其 id）
  - 播放与删除：`PlayerViewModel` 音频、`VideoPlayerViewModel.loadCurrent/generateSubtitles` 视频优先用 `contentUri`；`uriToMpvPath` 只走 `openFileDescriptor → fd://N`（不再先解析真实路径：SAF 选中的 Alarms/MyVids 等非媒体目录文件无 READ_MEDIA_* 直接路径读权限会黑屏），并包 `runCatching` 不再崩溃；`deleteUploaded` 仅当 `filePath` 位于 `filesDir/` 下（旧版副本/裁剪产物）时删除文件，引用原文件不删
- **M29 底部迷你播放条**：
  - `PlaybackUi` 新增 `currentTrackId`（从 MediaItem.mediaId 解析），用于判断点击的是否为正在播放的歌曲
  - `MainActivity`：音频条目 `onPlay` 仅 `playerVm.playQueue(tracks, index)`，不再置 `showPlayer = true`；`LibraryScreen` 新增 `playerVm: PlayerViewModel?` 参数
  - `MiniPlayerBar.kt`（新文件）：`Scaffold.bottomBar` 在 `isAudio && nowPlaying.hasMedia` 时显示迷你横幅——左侧 56dp 圆形封面（无封面显示音符图标）+ 歌名/歌手，右侧 44dp 圆形描边播放/暂停按钮 + 下一首按钮；手势区（封面+文字）用 `awaitEachGesture + awaitFirstDown(requireUnconsumed=false)` 单手势检测器：松手时 `totalDy >= 24dp 且纵向为主`（下滑）或位移 `< 24px`（点击）→ `onOpenDetail()`；右侧按钮各自 `clickable` 互不干扰
  - 进入详情三方式：点横幅 / 下滑横幅 / `audioPlay` 判断 `nowPlaying.currentTrackId == track.id && hasMedia` → `onOpenPlayer()`
- **M30 视频根页去掉「添加视频」**：删除视频根页 FAB 列的「添加视频」ExtendedFAB 与仅用于它的 `videoPicker` launcher（`importVideos(uris)` 无播放单参数路径不再从界面调用）；视频统一在具体播放单详情内通过「添加视频」（`videoPickerForPlaylist` → `importVideos(uris, addToVideoPlaylistId)`）添加；视频根页空提示同步改为「新建播放单 → 进入播放单后用添加视频」
- **M31 视频显示设置**：新增 `VideoDisplaySettings`（cover/duration/bitrate/format + all 总开关 + anySubInfo）与 `VideoDisplayStore`（DataStore `video_display` 持久化）；`LibraryViewModel` 新增 `videoDisplay` StateFlow + `setVideoDisplayAll` + `updateVideoDisplay`（构造加 `videoDisplayStore` 参数，MainActivity 创建）；`VideoPlaylistDetailTab` 头部加 Tune 图标（`onOpenDisplaySettings`）打开 `VideoDisplaySettingsDialog`；`TrackRow` 新增 `videoDisplay` 参数（封面/副信息按视频设置显示），`videoSubInfo()` 按开关拼「时长 · 码率 · 格式」；`RecentVideosTab` 同样应用
- **M32 视频行更多菜单 + 移出二次确认**：`VideoPlaylistDetailTab` 行尾删除按钮（IconButton Delete）换成 `VideoTrackMenu`（⋮ `MoreVert` + `DropdownMenu`，项「移出播放单」+ 预留 `onDetailInfo` 扩展项）；调用方 `onRemove` 不再直接删除，而是设置 `videoRemoveTarget: Pair<Long, MediaTrack>` 弹出 `AlertDialog`（「移出播放单」/「确定将「title」从播放单中移出吗？不会删除手机里的原视频文件。」/ 取消·移出）→ 确认才 `viewModel.removeFromVideoPlaylist(pid, video.id)`
- **M33 返回音乐侧逻辑修正**：`LaunchedEffect(kind)` 的 `kind == AUDIO && pagerState.currentPage == 2` 分支由 `setTab(1); scrollToPage(1)` 改为 `scrollToPage(tab)`——点「音乐」按钮回音乐侧时回到进入视频前所在的音乐 Tab（`audioTab` 一直保留）；视频页右滑回音乐由 `LaunchedEffect(currentPage)` 同步 `tab=p`（落滑到的 page1 全部歌曲），不经该分支，行为保持不变
- **M34 视频播放页横竖屏切换**：`VideoScreen` 顶栏新增 `Icons.Default.ScreenRotation` 按钮 → `findActivity(context)?.requestedOrientation = if (isLandscape) SCREEN_ORIENTATION_PORTRAIT else SCREEN_ORIENTATION_SENSOR_LANDSCAPE`（`isLandscape = LocalConfiguration.current.orientation == ORIENTATION_LANDSCAPE`）；`DisposableEffect.onDispose` 恢复 `SCREEN_ORIENTATION_UNSPECIFIED`；`AndroidManifest` MainActivity 加 `android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboard|keyboardHidden|uiMode|density"` 使旋转不重建 Activity（播放不中断）；`VideoPlayerViewModel.resizeSurface` 在 `paused || eof` 时 seek 到当前位置（EOF 时 `duration-0.05`）触发重绘，修复暂停/播完后旋转回竖屏的画面错位
- **M35 对称导航 + 文件夹批量添加**：
  - 对称导航：删除 `AUDIO_TABS`/`audioTab`/`TabRow`/`AllSongsTab` 与 ViewModel 的 `audioTab`/`setAudioTab`；`HorizontalPager` 改为 2 页（0=音乐：歌单列表→歌单详情；1=视频：播放单列表/最近播放/播放单详情）；`userScrollEnabled = !((VIDEO && (inVideoDetail||inRecentVideos)) || (AUDIO && inPlaylistDetail))` 两侧详情均禁滑；`LaunchedEffect(kind)` 同步到 0/1；FAB：音乐根=「新建歌单」，歌单详情=「添加歌曲」（去掉原「全部歌曲」页 FAB），视频根=最近播放+新建播放单，播放单详情=「添加视频」；歌曲显示设置 Tune 图标移入 `PlaylistDetailTab` 头部（与 `VideoPlaylistDetailTab` 对称）
  - 添加方式弹窗 `AddMediaSourceDialog`：`showAddMediaDialog` → 选择文件（`songPickerForPlaylist` / `videoPickerForPlaylist` 的 `OpenMultipleDocuments`）或 选择文件夹（`folderPicker = OpenDocumentTree()`）
  - 文件夹添加：`MusicImporter.collectTreeFiles(treeUri)` 用 `DocumentsContract.buildChildDocumentsUriUsingTree` 递归遍历；`importFolder` 按扩展名分为 AUDIO_EXTS / VIDEO_EXTS / lrc，先 `import(audio + lyrics)` 再 `importVideos(videos)`；`FolderImportResult(songsFound, videosFound, songsAdded, videosAdded, lyrics, skipped, songIds, videoIds, addedSongsToPlaylist, addedVideosToPlaylist)` + `summary`；`import()` 去重命中已有歌曲时也把 `existing.id` 记入 `importedSongIds`（歌单内添加时复用加入）；`ImportResult` 增 `addedToPlaylist` 字段与摘要「已加入 N 首到歌单」；`PlaylistDao.trackIds(playlistId)` 统计实际新增数量；`MediaRepository.importFolder(treeUri, addToPlaylistId, addToVideoPlaylistId)` 将命中的 songIds 加入歌单、videoIds 加入播放单并回填 added 计数 → `LibraryViewModel.folderImportState` → snackbar
- **M36 视频自动横竖屏 + 状态栏避让 + 控件重排 + 空态精简**：
  - `VideoUiState` 新增 `videoLandscape: Boolean?`（按视频帧宽高判断，null=未知时按横屏）与 `autoOrientation: Boolean`；`loadCurrent` 重置 `videoLandscape = null, autoOrientation = true`；`startPolling` 用 `m.getPropertyInt("width")/("height")` 判断 `vw > vh` → `videoLandscape = detectedLandscape ?: 旧值`；新增 `setAutoOrientation(enabled)`，用户手动点旋转按钮时置 false，切到下一个视频恢复 true
  - `VideoScreen`：新增 `LaunchedEffect(state.hasMedia, state.autoOrientation, state.videoLandscape, isLandscape)` → `requestedOrientation = if (videoLandscape ?: true) SENSOR_LANDSCAPE else PORTRAIT`；顶栏 Row 加 `.statusBarsPadding()`；底部控制 Column 加 `.navigationBarsPadding()`；旋转 `IconButton` 从顶栏移到底部控制栏 `Box` 的 `Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)`，点击切换 `PORTRAIT/SENSOR_LANDSCAPE` 并 `viewModel.setAutoOrientation(false)`；顶栏保留：返回 / 标题 / 1.0x 倍速 / 夜间模式 / 字幕
  - `LibraryScreen`：`EmptyHint` 调用去掉操作提示 subtitle（只留 title）——「还没有歌单」「歌单还是空的」「还没有视频播放单」「播放单还是空的」「还没有播放记录」
- **M37 视频控制栏重做（仿 B 站单行透明样式）**：
  - `VideoScreen`：顶栏与底部控制栏都去掉 `background(Color(0x66000000))` 蒙层；顶栏只保留「返回 + 标题」（标题用 `Shadow(0xB3000000, Offset(0,1.5), 4f)` 轻阴影保证亮画面上可读），1.0x / 月亮 / 字幕图标移出顶栏
  - 底部控制栏改单行 Row：`IconButton(togglePause)` + `VideoProgressBar(Modifier.weight(1f).height(40.dp))` + `Text("${formatBarTime(pos)}/${formatBarTime(dur)}", labelMedium, 白字+轻阴影)` + `IconButton(Icons.Default.Settings → showSettingsPanel)`（开时浅蓝）+ `IconButton(Icons.Default.ScreenRotation)`（固定最右，点击 `PORTRAIT` / `SENSOR_LANDSCAPE` 并 `viewModel.setAutoOrientation(false)`）
  - 删除 `Replay10` / `Forward10` 的 ±10s 按钮（`viewModel.seekBy(±10.0)` 不再由按钮调用，横滑手势等仍用 seekBy）；不实现弹幕
  - `VideoProgressBar`：`Canvas` 自绘 3dp 半透明白轨 `0x66FFFFFF` + 白色已播放段 + 4.5dp 白圆点；`detectTapGestures` 点击按 x 比例 `viewModel.seekToFraction(fraction)`；`detectHorizontalDragGestures` 拖动时仅更新本地 `dragFraction`，松手再 `onSeek`；`formatBarTime(ms)` 输出两位分钟 `00:03`（>1h 为 `h:mm:ss`）
  - `VideoSettingsPanel`（⚙ 打开的「视频设置」底部面板，样式同 FixedSpeedPanel/SubtitlePanel）：`固定倍速` 行（显示当前 `1.0x`，点击 → 关设置面板、开 `FixedSpeedPanel`）、`夜间模式` 行（`Switch(checked=state.nightMode, onCheckedChange=viewModel::setNightMode)`，整行可点）、`字幕` 行（右侧 "AI 字幕" 或 "N 行"，点击 → 关设置面板、开 `SubtitlePanel`）；新增 `showSettingsPanel` 状态；`BackHandler` 的 `anyPanelOpen = showSubtitlePanel || showSpeedPanel || showSettingsPanel`（返回键先关面板；否则 onBackHandled）；`FixedSpeedPanel` 标题图标由 `Forward10` 改为 `Speed`；新增 imports：`Settings`、`Speed`、`KeyboardArrowRight`、`Switch`、`Shadow`
  - 实测（#1 测试设备 1080×1920 / 密度 280，MuMu 安卓 12）：colorbars 自动横屏后底栏为单行透明样式（▶/⏸、细进度条+白点、`00:02/00:10`、⚙、⤢）；点 ⚙ 出「视频设置」面板（固定倍速 1.0x / 夜间模式开关 / 字幕）；选 1.5x 后面板显示 1.5x、返回键关面板回到播放页；夜间模式开关打开画面变暗、开关变蓝，可关回；字幕行打开 AI 字幕面板；点进度条 30% 处 → `00:03/00:10` 且画面更新；拖动到 ~80% → `00:07/00:10`；点画面空白隐藏/显示控制栏正常；竖屏下同样单行显示正常；旋转按钮可切回竖屏
- **M38 视频播放页返回键回到打开视频前的位置**（取代 M24 在播放页里用 `onBackHandled` 关闭媒体库层级的做法）：
  - 删除 `VideoScreen` 的 `onBackHandled: () -> Boolean` 参数与 `MainActivity` 中对应 lambda（原逻辑：返回键先 `lib.closeRecentVideos()` / `lib.closeVideoPlaylist()` 并返回 true，导致播放页还在、第一次返回"没反应"，第二次才 `showVideo=false` 落到视频根页）
  - `VideoScreen` 返回键改为：`val anyPanelOpen = showSubtitlePanel || showSpeedPanel || showSettingsPanel`；`BackHandler(enabled = anyPanelOpen) { 三个面板全部关闭 }`；`BackHandler(enabled = !anyPanelOpen) { onBack() }`
  - `MainActivity` 只传 `onBack = { showVideo = false }`（顶栏返回箭头与系统返回键同一逻辑）；播放期间 LibraryViewModel 的 `selectedVideoPlaylist` / `showRecentVideos` 保持不变，退出播放页后 `LibraryScreen` 自动回到播放单详情或最近播放列表
  - 实测（#1）：Misc 详情点 colorbars 播放 → 系统返回键一次 → 回到 Misc 详情；再返回 → 视频根页；视频根页点历史（最近播放）→ 点 colorbars 播放 → 系统返回键一次 → 回到「最近播放」列表；播放中点 ⚙ 开视频设置 → 返回键第一次关面板（仍在播放页）→ 再返回 → 回最近播放列表
- **M39 导入默认按名称排序 + 拖拽排序轻量落位**：
  - 默认按名称排序：`PlaylistDao.append` 追加前用 `idTitles(trackIds)`（`SELECT id, title FROM media_track WHERE id IN (:ids)` → `TrackIdTitle(id, title)` 投影）取标题，用 `Collator.getInstance(Locale.CHINA)` 按 title 升序排序（相同则保持传入顺序）后再写 `PlaylistSong(playlistId, tid, base+i, now)`；`importSongs` / `importVideos` / `importFolder` / `addToPlaylist` 全部走 `append`，因此统一生效。顺带修复追加起点：`base` 由 `liveCount(playlistId)` 改为 `maxSongPosition(playlistId) + 1`（`SELECT IFNULL(MAX(position), -1) FROM playlist_song WHERE playlistId = :playlistId`），避免中途移出条目留下 position 空洞后，新追加条目与已有 position 撞车而排到中间
  - `Reorder.kt` 重写：`ReorderState` 拖动中**不再 swap `_displayIds`**；`onDrag(dy)` 只累加 `dragOffset`（clamp 在 `[-from*h, (last-from)*h]`）并算 `targetIndex = (from + (dragOffset / h).roundToInt()).coerceIn(0, lastIndex)`；`indicatorBoundary = if (to > from) to + 1 else to`（to==from 或未拖动为 null；向上拖=目标行上方，向下拖=目标行下方/下一行上方）；`onDragEnd()` 若 `to != from` 才 `removeAt(from) + add(to, moved)` 生成新顺序并 `onReorder` 一次性提交，否则 `resetTo(ids)` 恢复
  - 新增 `ReorderItem(state, index) { content }`：`Box(Modifier.fillMaxWidth().zIndex(dragging ? 1f : 0f).graphicsLayer { if (dragging) { translationY = state.dragOffset; alpha = 0.4f } })`，被拖项半透明虚化并跟随手指，其余项原位不动；当 `indicatorBoundary == index` 时在 `TopCenter` 画 3dp 高、`fillMaxWidth`、`RoundedCornerShape(50)`、`MaterialTheme.colorScheme.primary` 的浅蓝插入线（`boundary == count && index == count-1` 时画在最后一行 `BottomCenter`）
  - `LibraryScreen`：`PlaylistListTab`、`PlaylistDetailTab`、`VideoPlaylistListTab`、`VideoPlaylistDetailTab` 四处 `itemsIndexed` 的行内容用 `ReorderItem(reorder, i) { ... }` 包裹（歌单列表的 `ListItem` 与详情页的 `TrackRow`）
  - 顺带修复 `DragHandle` 的过期回调：`pointerInput(Unit)` 在 LazyColumn key 复用换位后不会重启，`onDragStart`/`onDrag`/`onDragEnd` 会拿着旧的 `i`；改为 `rememberUpdatedState(onDragStart/onDrag/onDragEnd)` 并在手势回调里调用 `currentOnDragStart()` 等
  - 实测（#1 测试设备 1080×1920 / 密度 280，MuMu 安卓 12，横屏界面）：新建播放单 SortTest → 添加视频 → 选择文件 → 在 Movies 按 zebra→mango→banana→apple 的乱序点选 4 项 → 确认后列表/DB 顺序为 apple、banana、mango、zebra（按名称）✅；在详情页长按 apple 手柄下拖 248px：拖动中列表不换位、apple 半透明跟随、mango 与 zebra 之间（zebra 行上方）出现浅蓝提示线，松手后顺序 banana、mango、apple、zebra ✅；再长按 zebra 手柄上拖至 banana 下方：提示线在 mango 行上方，松手后 banana、zebra、mango、apple ✅；小幅移动（<半行）松手顺序不变、无提示线 ✅；播放单列表（72dp 行高）把 SortTest 上拖到顶：顶部出现提示线，松手后 SortTest、Misc、Speech ✅；再把它下拖到底（验证换位后手柄仍指向正确条目）：SortTest 虚化跟随、提示线在最后一行下方，松手后 Misc、Speech、SortTest ✅
- **M40 批量多选（歌单 / 视频播放单内多选 → 批量添加 / 移出）**：
  - 数据层：`PlaylistDao.removeSongs(playlistId, trackIds)`（`DELETE FROM playlist_song WHERE playlistId = :playlistId AND trackId IN (:trackIds)`，只删关联不动 `media_track`/原文件）；`MediaRepository.removeFromPlaylist(playlistId, trackIds: List<Long>)` 重载；`LibraryViewModel.removeFromPlaylistBatch(playlistId, trackIds)`；批量添加沿用 `viewModel.addToPlaylist(pid, tracks)`（内部仍按 M39 名称排序 `append`）
  - `LibraryScreen` 多选状态：`private class SelectionState { active, ids; enter(firstId?), toggle(id), setAll(set), clear(), exit() }`，`remember { SelectionState() }`；`LaunchedEffect(kind, selectedPlaylist, selectedVideoPlaylist) { selection.exit() }` 在离开详情/切换 音乐⇄视频 时退出；新增 `BackHandler(enabled = selection.active) { selection.exit() }`（声明在既有三个层级 BackHandler 之后，优先级最高）；`batchRemoveTracks` / `batchAddTracks: List<MediaTrack>?` 驱动两个批量弹窗；`rememberCoroutineScope()` 用于 snackbar
  - Scaffold：`selection.active` 时隐藏 FAB（`if (!selection.active) { when {...} }`）与底部迷你播放条
  - `TrackRow` 新增参数 `selectionMode: Boolean = false`（行首显示 `Checkbox(checked = selected, onCheckedChange = null)` 取代序号，点击整行切换）、`selected: Boolean`（选中行浅蓝底 0.10 alpha）、`onLongClick: (() -> Unit)?`（非多选时用 `Modifier.combinedClickable(onClick, onLongClick)`；多选时仍普通 clickable）
  - `PlaylistDetailTab` / `VideoPlaylistDetailTab` 新增参数：`selectionMode, selectedIds, onEnterSelection: (Long?) -> Unit, onToggleSelect, onSelectAll, onClearSelection, onExitSelection, onBatchRemove: (List<MediaTrack>) -> Unit, onBatchAdd: (List<MediaTrack>) -> Unit`。普通模式头部：返回 + 名称 + 数量 + ☑`Icons.Default.Checklist`（「多选」，仅列表非空）+ Tune；多选模式头部：✕（退出）+「已选 N 项」+ 全选/取消全选（全选时显示取消全选）。多选模式行：`TrackRow(selectionMode=true, selected=id in selectedIds, onClick={ onToggleSelect(id) })`，不套 `ReorderItem`、不显示拖拽手柄/删除按钮/⋮ 菜单；普通模式行加 `onLongClick={ onEnterSelection(track.id) }` 进入多选并选中该行
  - 底部操作栏 `SelectionActionBar(isVideo, enabled, onAddToOther, onRemove)`（`Surface(surfaceContainer)` + 两个等宽按钮）：`OutlinedButton`「添加到歌单/播放单」带 PlaylistAdd 图标；`Button(errorContainer/onErrorContainer)`「移出歌单/移出播放单」带 Delete 图标；`enabled = 选中数 > 0`；仅 `selectionMode` 时显示在 LazyColumn 之后，列表 `Modifier.fillMaxWidth().weight(1f)`、bottom padding 在选中模式缩为 12dp
  - 批量移出弹窗：`AlertDialog` 标题「移出歌单/移出播放单」，正文「确定将选中的 N 首歌曲从歌单「name」/ N 个视频从播放单「name」中移出吗？\n不会删除手机里的原文件。/原视频文件。」取消/移出；确认 → `viewModel.removeFromPlaylistBatch(pid, ids)` → `selection.exit()` → snackbar「已移出 N 首歌曲/个视频」
  - 批量添加弹窗 `BatchAddToPlaylistDialog(isVideo, count, playlists, onDismiss, onPick, onCreateNew)`：标题「添加到歌单/播放单」，说明「将选中的 N 首歌曲/个视频添加到：」，列出同类且排除当前列表的其他歌单/播放单（`ListItem` 名称+数量），底部「＋ 新建歌单/播放单并添加」；选中目标 → `viewModel.addToPlaylist(target.id, tracks)` → `selection.exit()` → snackbar「已添加 N 首歌曲/个视频到「name」」；新建 → 把 `tracks` 写入既有 `pendingAddTracks` / `pendingVideoTracks` 并打开既有 `NameDialog`（标题「新建歌单并添加 N 首」/「新建播放单并添加 N 个视频」），确认走既有 `createPlaylist` / `createVideoPlaylist`（视频默认 thenOpen 打开新播放单）
  - 实测（#1 测试设备 1080×1920 / 密度 280，横屏界面，临时数据测试后已还原）：MyFav(3 首) 点 ☑ 进入「已选 0 项」、行首复选框、底部两按钮置灰、FAB 隐藏；点两行 →「已选 2 项」高亮；添加到歌单 → 弹窗仅列 Target → 选中后 Target 得 2 首（按名称 夜曲、夜曲(剪辑)）、snackbar「已添加 2 首歌曲到「Target」」、自动退出多选、MyFav 仍 3 首；长按第 2 行 → 直接进入多选且该行已选（已选 1 项）；全选 → 已选 3 项/按钮变取消全选 → 取消全选 → 0；选 2 首 → 移出歌单 → 确认弹窗文案正确 → 取消后 DB 仍 3 条 → 确认后 MyFav 仅剩 1 首、snackbar「已移出 2 首歌曲」、曲库 3 首与 Target 不受影响；多选中按系统返回键只退出多选仍留在 MyFav 详情；视频 BatchV(3 个)：长按进入并选 2 个 → 添加到播放单弹窗列 Misc(1 个)/Speech(1 个)（排除 BatchV）→ 选 Misc 后 Misc 得 test4(position 2)，snackbar「已添加 2 个视频到「Misc」」；☑ 进入选 test4+colorbars → 移出播放单确认「确定将选中的 2 个视频从播放单「BatchV」中移出吗？不会删除手机里的原视频文件。」→ 确认后 BatchV 仅剩 speech_test、snackbar「已移出 2 个视频」、曲库仍 3 个视频；选 speech_test → 添加到播放单 → 新建播放单并添加 → 命名 NewBatch → 自动进入新播放单且含 speech_test，DB 新 playlist id=10 type=1 关联 129
- **M41 视频标题与真实文件名一致（不再用内嵌 title 标签）**：
  - 问题：`MusicImporter.importVideos` 以前用 `meta.title ?: name.substringBeforeLast('.')`（`MediaMetadataRetriever.METADATA_KEY_TITLE`，即 MP4 内嵌 title 标签）；`MediaScanner.scanVideo` 以前用 `MediaStore.Video.Media.TITLE`（MediaProvider 会把内嵌 title 作为 TITLE 返回）。很多课程/下载视频的内嵌 title 与真实文件名不同（如文件名 `1_命题逻辑的基本概念.mp4`，内嵌 title 为 `1_课时一命题逻辑的基本概念_33319225268`），于是文件夹导入后列表标题带上一长串错位后缀，与文件夹里实际文件名对不上
  - 修复：`MusicImporter.importVideos` 的 `title = name.substringBeforeLast('.').ifBlank { name }`（仅用 SAF displayName 的真实文件名）；`MediaScanner.scanVideo` 取 `fileName = File(path).name` → `fileTitle = fileName.substringBeforeLast('.').ifBlank { fileName }` → `title = fileTitle.ifBlank { MediaStore.TITLE }`，`displayName = fileName`
  - 历史数据自动修复：`MediaTrackDao` 新增 `uploadedVideos()`（`SELECT * FROM media_track WHERE uploaded = 1 AND kind = 2`）与 `updateTitle(id, title)`；`MediaRepository.scan()` 在 `dao.sync(tracks)` 之后调用 `normalizeUploadedVideoTitles()`——对已添加（uploaded=1）的视频按 `displayName`（缺失时解码 `contentUri` 末段）取去扩展名后的文件名，若与当前 `title` 不同则 `updateTitle`。扫描得到的旧视频（uploaded=0）在 `dao.sync(tracks)` 用扫描新结果更新标题。DB 结构无变化（仍 v6）
  - 实测（#1 测试设备，旧版 M40 复现 → M41 修复）：用 ffmpeg `-c copy -metadata title=...` 生成 3 个视频（文件名 `1_命题逻辑的基本概念.mp4` 内嵌 title `1_课时一命题逻辑的基本概念_33319225268`，`2_命题逻辑等值演算.mp4`/`3_命题逻辑推理理论.mp4` 同理）推到 `/storage/emulated/0/Movies/CourseTest/`；`content query` 确认 MediaStore `_display_name` 为真实文件名而 `title` 为内嵌值。旧版 M40：新建播放单 TitleFix → 添加视频 → 选择文件夹 → CourseTest → 允许，列表显示 `1_课时一命题逻辑的基本概念_33319225268` 等错误标题（复现）。安装 M41 启动后，DB 三条扫描条目 title 自动变为 `1_命题逻辑的基本概念`、`2_命题逻辑等值演算`、`3_命题逻辑推理理论`，TitleFix 列表与文件夹文件名一致 ✅；模拟旧版 uploaded 行（id=-99，title=`2_课时二命题逻辑等值演算_33319222222`、displayName=`2_命题逻辑等值演算.mp4`）重启后 title 被自动纠正为 `2_命题逻辑等值演算` ✅；删除某文件扫描记录后再次文件夹导入，走新上传分支生成 `id=-100 title=4_集合代数 displayName=4_集合代数.mp4 uploaded=1`（内嵌 title 为 `4_课时四集合代数_33319223333` 未采用），列表显示 `4_集合代数` ✅。测试后已清理所有测试视频/播放单/MediaStore 记录，设备恢复原状
- **M42 AI 识别字幕引擎改进（准确率 + 速度 + 人声检测 + 缓存版本）**：
  - 问题背景：M13 引入的 Vosk 离线字幕在实际测试中表现堪忧——`speech_test.mp4`（23 秒中文 TTS）识别文本多处错误（「吧播放器」「今天贴天气」「视频字母」「按时 / 时休息」断句错乱）；导出音轨阶段经常空等数秒到十几秒；彩条测试视频 `colorbars.mp4`（只有持续提示音、没有人声）跑完整个识别才报通用失败「没有识别到语音内容（视频可能无人声或音轨过小）」。用户截图即 `colorbars.mp4` 的失败面板。
  - 根因定位：用 `adb` 抓取设备上 mpv 导出的 `asr-129.pcm`（736114 字节）与 ffmpeg 解码的 16k 单声道 PCM 对比：波形相关性 1.0000、偏移 0 采样、时长 23.004s（仅少 0.036s 尾部），音频本身没问题；同一份设备 PCM 用本机 Python vosk 0.3.45「默认断点参数」识别完全正确。而 Android 侧 `vosk-android 0.3.75` 代码里多了一行 `rec.setEndpointerDelays(0.3f, 0.6f, 1.0f)`，把断点延迟设得过短，导致一句话被过早切段、语言模型上下文丢失，出现多字/漏字/同音错字。**删除该调用、使用 Vosk 默认断点参数后，同一 PCM 识别结果变为完全正确**。
  - 准确率与断行（`AsrEngine.buildCues`）：一行最多 16 字、时长 ≤5.2 秒；词间停顿 ≥600ms 视为句断；停顿 ≥300ms 且当前行 ≥10 字也断行；句末标点强制断行；`end = 末词 end + 200ms`（至少 800ms）且不越过下一行 `start-30ms`。`speech_test` 输出 6 行：`大家好欢迎使用播放器` / `今天天气很好我们一起去公园散步吧` / `人工智能正在改变我们的生活` / `请记得按时休息保护眼睛` / `视频字幕识别测试到此结束` / `谢谢观看`。
  - 导出提速（`AsrEngine.extractPcm`）：实测 mpv `ao=null/pcm+untimed` 解出约 22.9s 音频后（733184 字节）会暂留最后约 92ms 不刷盘、`eof-reached` 迟迟不置（不同运行空等 7~19 秒），且该 mpv 构建下 `duration`/`time-pos` 属性读回 0、进度不动。改进：新增 `expectedDurationMs` 参数（VM 传 `track.durationMs`，即 MediaStore/导入记录的时长），按 16k 单声道 s16 = 32 字节/毫秒估算期望字节数，轮询到 `size ≥ expected − 16000`（0.5 秒裕量，容纳 MediaStore 时长偏差与尾部缓冲）即结束并关闭 mpv；保留 `eof`、连续 18 秒无增长 stall、30 分钟超时兜底。实测 `speech_test`：期望 738176 字节、轮询 304ms 时 733184 字节已满足、`extractPcm end=size-near-expected elapsed=306ms size=736114`（原 7~18.6 秒）。另新增 `isCancelled` 取消检查；VM 在 `finally` 中无论成功/失败/取消都删除临时 PCM（约 115MB/小时），取消后不再进入识别阶段。
  - 模型常驻（`AsrEngine.cachedModel` / `getModel()`）：Vosk `Model` 只读且线程安全，首次加载后缓存复用，不再每次识别重新加载 66MB 模型；实测首次 `modelMs≈230~320ms`，第二次 `modelMs=0`。
  - 并行分段识别（`analyzeVoiceProfile` / `chooseSplitSamples` / `recognizeRange`）：先以 20ms 帧 RMS 扫描一遍 PCM 做轻量人声检测——帧数 <4 或峰值 <120 判为静音；有效帧 <3 判为仅很小背景声；有效帧占比 >97% 且能量变异系数 CV<0.12 判为持续提示音/纯音（`colorbars`：active 100%、CV 0.035 → 0.6 秒内直接提示「没有检测到人声（音轨只有持续的提示音/纯音）」；`speech_test`：active 43%、CV 0.815；`test4`：active 94%、CV 0.376，均继续识别）。停顿检测以 `RMS < max(60, peak×5%)` 且连续 ≥300ms（15 帧）为准（只认句间停顿，词内 ≤200ms 弱音不切）；段数 = `min(ceil(时长/6s), CPU 核数, 4)`，<10 秒单段；各分界点在理想位置 ±25% 段长内找最近停顿，找不到放宽到 ±45%，仍无停顿则不切（宁可少并行也不切在词中）。每段由独立 `Recognizer(共享 Model, 16000f)` 识别（线程池 `xplayer-asr`，最多 4 线程）；除首段外每段向前多读 2.5 秒音频做前文热身、只保留时间戳 ≥ 切点的词（实测无前文时「字幕」易被小模型误识为「侧目」，带 2~4 秒前文后稳定正确）；进度只统计目标区段字节；词时间戳加段起点偏移后按时间排序合并。
  - 缓存版本（`CACHE_MARKER = ".engine-2"`）：新引擎生成字幕时在缓存目录写入标记；`loadCached` 发现旧缓存目录无标记（M41 及以前生成的旧质量字幕）即整体删除并返回 null（日志 `loadCached invalidate legacy cache video=...`），用户重新点「AI 识别字幕」即可得到新结果，不会继续显示旧的错误字幕。`VideoScreen` 字幕空态文案同步改为「离线本地识别，不联网；通常几秒到几十秒，取决于视频长度与设备性能，首次使用需先解压模型」。
  - 实测数据（MuMu #1，6 vCPU / 280dpi；耗时取自 `AsrEngine` 日志与 adb 轮询 PCM/SRT）：
    - `speech_test.mp4`（23.0s）：旧版 M41 一次约 11.8s 且 6 行全有错字/错断；改后最终构建 `extractPcm 306ms` + `recognize 2314ms`（`modelMs=319 voiceMs=4 recognizeMs=1990`，`segments=4 bounds=[0,94720,208960,274880,368057]`，32 词 → 6 行）→ 约 2.6 秒，文本全对 ✅。
    - `speech_long.mp4`（ffmpeg concat `speech_test` ×3，69.08s，临时加入 Misc 测完清理）：最终构建 `extractPcm 306ms` + `recognize 3781ms`（`modelMs=0` 命中缓存，`voiceMs=9 recognizeMs=3770`，`segments=4 bounds=[0,276160,579840,835200,1108409]`，96 词 → 18 行，`字幕` 3 次全对、`字母` 0 次）→ 约 4.1 秒，约 17× 实时；较早一版构建曾出现 1 处「字幕→字母」偶发同音误识（17/18 行正确），见局限。
    - `colorbars.mp4`（10s，44.1k 单声道纯提示音）：人声检测直接拒绝，约 0.6 秒出现「识别失败 / 没有检测到人声（音轨只有持续的提示音/纯音）」+ 同文案 toast；不再跑完整识别，也不重写空字幕文件（原 0 字节缓存保持不动，读取时因无标记被作废）。
    - 缓存作废/复用：安装最终构建后打开 `speech_test`，日志 `loadCached invalidate legacy cache video=129`，旧 129/154 目录被删、面板显示「本视频还没有字幕…」；重新识别后目录出现 `.engine-2`、`speech_test.srt`（6 行）；退出重进视频自动显示新字幕（面板「已生成 6 行字幕（离线识别·已缓存）」）；`speech_long` 同样作废旧缓存并重新生成 18 行 ✅。
  - 已知局限：内置 `vosk-model-small-cn-0.22` 仅 42MB（解压 66MB）、中文小模型能力有限——偶发同音字（如「字幕→字母」「侧目」）、英文品牌「XPlayer」会被识别成「播放器」；长语音并行时个别句子取决于切点上下文。本次在不增大安装包（仍 195MB）、不引入新依赖的前提下把参数与流程优化到位；若还需更高准确率，后续可评估替换为更大中文模型或 sherpa-onnx + SenseVoice/Paraformer（模型约 100–250MB，集成成本与包体都会明显增加）。旧缓存作废后不会自动后台重跑，需要用户再点一次「AI 识别字幕」。
  - 修改文件：`video/asr/AsrEngine.kt`（主要）、`video/VideoPlayerViewModel.kt`（extractPcm 传 `track.durationMs`/`isCancelled`、finally 清理 PCM、取消后跳过识别）、`video/VideoScreen.kt`（空态文案）、`README.md`、`docs/DESIGN.md`。备份于 `C:\Users\ADXYX\.dsh\备份\通用\xplayer-m42-asr-improve-20261225\`。
- **M43 音乐设置抽屉 + 歌词文件夹检索 + 图标对齐/返回键微调**：
  - 需求（用户）：① 歌词文件放哪合适，不强制统一文件夹，改为「音乐页左滑拉出一个设置界面」，其中指定 lrc 检索文件夹（可多个）；② 设置面板不需要整页覆盖，3/4 屏高即可；③ 歌单详情行尾的删除图标与拖拽手柄（≡）竖向再对齐；④ 歌曲播放详情页左上角返回图标再左对齐一点。
  - 歌词文件夹持久化（新文件 `data/prefs/LyricFolderSettings.kt`）：`LyricFolderStore`（`by preferencesDataStore(name = "lyric_folders")`，key=`folders`，按 `\n` 分隔多 URI），提供 `settings: Flow<LyricFolderSettings>`、`add(treeUri)`（去重）、`remove(uriStr)`、`get(context)` 单例。`LibraryViewModel` 新增构造参数 `lyricFolderStore`（`MainActivity` 传入）与 `lyricFolders: StateFlow`、`addLyricFolder`、`removeLyricFolder`。
  - 歌词检索（`LyricFinder`）：优先级保持 `lyricPath`（导入时复制的私有歌词）→ 同目录 4 种候选 `.lrc` 文件名直读 → MediaStore 全局查 `DISPLAY_NAME` → **第 4 步：`findInConfiguredFolders`** 读取 `folderStore.settings.first().folders`，对每个 `treeUri` 用 `DocumentsContract.buildChildDocumentsUriUsingTree` 递归遍历（含子目录、防环 `visited`、`runCatching` 容错授权失效），扩展名支持 `.lrc` 和 `.lyr`（内容均交 `LrcParser` 解析），文件名去扩展名经 `normalizeName`（小写、只保留中日韩汉字与字母数字，从而忽略空格/括号/下划线/连字符）后与 `normalizeName(base)`（displayName 去扩展名）或 `normalizeName(track.title)` 相等才读取内容，避免把目录下所有文件都读一遍。不复制文件，直接读 SAF URI。
  - 音乐设置抽屉（`LibraryScreen.MusicSettingsSheet` + 右缘手势热区）：
    - 热区：在 2 页 Pager 外层包 `Box(Modifier.fillMaxWidth().weight(1f))`，Pager 改 `Modifier.fillMaxSize()`；仅音乐根页（`isAudio && selectedPlaylist == null && !selection.active`）在右侧叠 `Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(28.dp).pointerInput(Unit){ detectHorizontalDragGestures(onDragEnd = { if (dragTotal <= -72f) showMusicSettings = true }) { change, d -> change.consume(); dragTotal += d } }.clickable { showMusicSettings = true })`。
      - **踩坑记录**：初版热区写 `.fillMaxSize().width(28.dp)`，Compose 的 `fillMaxSize()` 在 `width()` 之前会把宽度约束 min=max 锁为父容器宽（1920dp），导致 `width(28.dp)` 被忽略、整块透明热区覆盖整个音乐根页，点歌单全部弹出设置抽屉！修正为 `fillMaxHeight().width(28.dp)` 后恢复正常（只影响最右 28dp）。
    - 面板：`ModalBottomSheet(onDismissRequest, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true))`，内容 Column `Modifier.fillMaxWidth().height(screenHeightDp * 0.75f.dp)`。
      - **踩坑记录**：仅写 `fillMaxHeight(0.75f)` 时因 ModalBottomSheet 内容约束为 wrap-content，高度只到内容高（约半屏）；改成显式 `height` 后又因 `ModalBottomSheet` 默认 `skipPartiallyExpanded=false` 停在半展开锚点（顶部卡在半屏、底部被裁掉）。两者配合（显式 0.75 屏高 + `skipPartiallyExpanded = true`）后完整展开在 3/4~80% 屏高位置，底部「添加歌词文件夹」按钮完整可见。
    - 选择文件夹：`rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree())` 返回 treeUri 后先 `takePersistableUriPermission(treeUri, FLAG_GRANT_READ_URI_PERMISSION)`，再调 `viewModel.addLyricFolder(treeUri)`。列表项显示 `Music/LyricLib`（从 `getTreeDocumentId` 解码 `:` 后路径、含 `/` 的部分可读形式）与右侧 `×` 移除按钮。
  - UI 微调：
    - 行尾对齐：新增 `TrailingIcons { ... }`（固定 `width(88.dp)` 的 Row），`PlaylistDetailTab`（删除 IconButton 48dp + `DragHandle` 40dp）与 `VideoPlaylistDetailTab`（`VideoTrackMenu` 48dp + `DragHandle` 40dp）的 trailing 均包进 `TrailingIcons`，保证每行两个图标槽位一致。
    - 播放页返回图标左移：`PlayerScreen` 顶栏返回 `IconButton` 加 `Modifier.offset(x = (-16).dp)`（抵消 IconButton 内部 12dp 触达留白与 Column 24dp 边距的一部分），图标距屏幕左缘约 23dp（像素实测左端 x≈42px）。
  - 实测（#1 测试机，横屏 1920×1080，density 280）：
    1. 右缘点按与右缘左滑（`input swipe 1910 600 1730 600`）均能拉出「音乐设置」面板（顶边 y≈216，完整显示标题与底部按钮）；面板外点击正常关闭 ✅。
    2. 点「添加歌词文件夹」→ 系统目录选择器进入 `Music/LyricLib` → 使用此文件夹 → 允许，列表出现 `Music/LyricLib` 并写入 `files/datastore/lyric_folders.preferences_pb` ✅。
    3. `.lyr` + 去括号匹配：`夜曲(剪辑)`（id=-3，displayName=`夜曲(剪辑).wav`，lyricPath=null）在 LyricLib 放 `夜曲剪辑.lyr`（内容 `夜曲剪辑 LYR 第一行` / `来自歌词文件夹 LYR 测试`），播放后播放页显示这两行歌词并随时间高亮（MediaStore 只查 `.lrc` 名字，此结果必然来自歌词文件夹 `.lyr` 检索）✅。
    4. `.lrc` 匹配：`带封面的测试歌`（id=-2，displayName=`cover_test.mp3`，lyricPath=null）在 LyricLib 放 `带封面的测试歌.lrc`（内容 `带封面的测试歌 歌词第一行` / `来自歌词文件夹 LyricLib`），播放页显示对应两行歌词 ✅。（注：本机歌曲 `夜曲` 本就命中 MediaStore 的 `Music/测试集/夜曲.lrc`「测试歌词第一行」，属于第 2 步既有行为。）
    5. 移除文件夹：点 `×` 后列表回到「还没有添加歌词文件夹」，DataStore 不再含 URI；再播放 `夜曲(剪辑)` 显示「无歌词」，确认实时生效 ✅。
    6. 行尾对齐像素核验：3 行歌单的删除图标中心全部 `x=1800.5`、拖拽手柄中心全部 `x=1877.5`（完全一致）✅；播放页返回箭头左端 x≈42px，明显左移 ✅。
    7. 测试数据已清理（MyFav 恢复仅含 `-2`，`lyricPath` 保持原状，播放统计恢复，`Music/LyricLib` 目录删除，`lyric_folders` DataStore 删除）。
  - 修改文件：新增 `data/prefs/LyricFolderSettings.kt`；修改 `lyric/LyricFinder.kt`、`ui/library/LibraryViewModel.kt`、`ui/library/LibraryScreen.kt`、`MainActivity.kt`、`ui/player/PlayerScreen.kt`、`README.md`、`docs/DESIGN.md`。备份于 `C:\Users\ADXYX\.dsh\备份\通用\xplayer-m43-lyric-folders-20261225\`。
- **M44 音乐设置改为左侧滑出抽屉（修正 M43 拖不出与形态理解偏差）**：
  - 问题 1（M43 用户真机反馈「为什么我拖动时拖不出来设置页面？」）：M43 只在右边缘 28dp（约 49px）放透明热区，正常人左滑起点在屏幕中间或离右缘 30~150dp 处，落不进窄条，手势被 `HorizontalPager` 拿去切到视频页；真人手指贴最右物理边缘滑又被系统「右边缘返回手势」抢占。M43 自测用 `input swipe 1910 ...` 起点正好在窄条内所以侥幸通过。实测从 x=1500 与 x=1850 左滑均切到了视频页。
  - 问题 2（需求理解澄清）：用户补充 APlayer 左侧抽屉截图并说明「应该是在音乐页面的最左，也就是在歌单页时让我可以拉出设置」「大概3/4覆盖」指的是**抽屉宽占屏幕约 3/4、全高**的左侧边栏（不是底部弹出的 3/4 高度卡片）。
  - 实现（全部在 `LibraryScreen.kt`，替换 M43 右缘热区与 `ModalBottomSheet`）：
    - 外层容器：`BoxWithConstraints(Modifier.fillMaxSize())` 包住 `Scaffold`，`totalWidthPx = constraints.maxWidth`、`drawerWidthPx = totalWidthPx * 0.75f`；`var drawerOffset by remember(drawerWidthPx) { mutableFloatStateOf(-drawerWidthPx) }` 驱动抽屉水平位移；`drawerPage`（0=菜单页，1=设置子页）。
    - 左缘手势手柄 `LeftEdgeDrawerHandle`（`BoxScope` 扩展，`align(Alignment.CenterStart)`）：宽 `56.dp`、高 `200.dp`（Android 系统单侧边缘 `systemGestureExclusion` 上限 200dp 总高），`Modifier.size(...)` 放在最前（避免 `fillMaxSize()` 覆盖 `size`）再 `.systemGestureExclusion().pointerInput(drawerWidthPx)`。仅在**音乐歌单列表页**（`isAudio && selectedPlaylist == null && !selection.active`）显示。
      - 手势循环：`awaitPointerEventScope` 内用公开的 `awaitPointerEvent()` 等首个 `pressed` 指针（不用 `androidx.compose.foundation.gestures.awaitFirstDown`：Kotlin 元数据标记 internal，Kotlin 编译器不可见）；累计 `dx` 超过 `viewConfiguration.touchSlop` 后，**只有向右（`totalDx > 0`）**才 `change.consume()` 并跟手更新 `drawerOffset = (cur + dx).coerceIn(-drawerWidthPx, 0f)`；向左滑直接结束循环不消费（不影响 Pager 左滑切视频）。松手时用 `VelocityTracker` 算速度：`vx > 600px/s` 或位移过半且 `vx > -600px/s` → 展开到 `0f`，否则收回 `-drawerWidthPx`；动画用非受限 `androidx.compose.animation.core.animate(start, target, 0f, tween(220)) { v, _ -> drawerOffset = v }` 在 `drawerScope.launch` 执行（不用 `Animatable.snapTo`：在 `@RestrictsSuspension` 的 `awaitPointerEventScope` 内不允许调用外部挂起函数）。
    - **关键坑（自测抓出）**：手柄初版显示条件写了 `!drawerIsOpen`，而 `drawerIsOpen = drawerOffset > -drawerWidthPx + 2f`——手指刚拉出 15px 手柄就从组合中消失，`pointerInput` 协程被取消，抽屉永远卡在 15px。修正：手柄只要处于音乐歌单列表页就常驻组合（抽屉打开后上层的抽屉 Surface 与遮罩自然盖住手柄接管触摸），回调通过 `rememberUpdatedState` 持有避免重组干扰。
    - 抽屉视觉与交互（`MusicDrawerContent`）：宽 75% 屏宽、`fillMaxHeight()`、`Surface` + `shadow(16.dp)`；头部 `primaryContainer` 色块（`statusBarsPadding()`，音符图标 + 「音乐」+ 圆角小卡显示「正在播放：歌名」或「歌词与曲库设置」，呼应 APlayer 参考图），下方菜单项「设置」（⚙ 图标 + 副标题「歌词文件夹检索」+ `›`）→ 点击进入设置子页（`← 设置` 顶栏 + 「歌词文件夹」计数 + 文件夹列表带 `×` + 「添加歌词文件夹」按钮 + 底部「完成」按钮）。右侧剩余区域画 `Color.Black.copy(alpha = 0.5f * fraction)` 遮罩（`offset { IntOffset(drawerRightPx, 0) }` 让遮罩只在抽屉右边区域绘制），点击遮罩关闭；抽屉上向左滑超过 60px 也关闭。
    - `BackHandler(enabled = drawerIsOpen)`（声明在其它 BackHandler 之后）：在设置子页先退回抽屉菜单页，在菜单页再关闭抽屉。
    - 歌单列表页底部居中显示一行浅提示「从左侧边缘右滑打开音乐设置」（半透明 `onSurfaceVariant`）。
  - 实测（#1 测试机，横屏 1920×1080，density 280）：
    1. 左边缘 `input swipe 30 600 960 600` 与靠内起点 `input swipe 70 650 900 650` 均能跟手拉出并展开到 0；抽屉右边界实测在 x≈1440（正好 75% 屏宽），右侧 480px 显示压暗的原页面 ✅。
    2. 点「设置」进入子页显示歌词文件夹列表/0 个/添加按钮；点「添加歌词文件夹」拉起 `com.android.documentsui.picker.PickActivity`，取消授权返回后抽屉仍在设置子页 ✅。
    3. 系统返回键两级：子页 → 菜单页 → 关闭抽屉 ✅；抽屉上左滑收回 ✅；点遮罩关闭 ✅。
    4. 左边缘往左滑不触发抽屉；屏幕中间左滑仍正常切到「视频」页（Pager 保留）✅；进入 MyFav 歌单详情后左缘右滑不弹抽屉 ✅。
    5. 测试未添加任何新文件夹/文件（选择器均取消），DataStore 仅有原有 `song_display` 与 `video_display`，`playlist_song` 与测试前一致（`1|-2`、`3|129`、`4|125`），已恢复自动旋转横屏 ✅。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m44-left-drawer-20261225\`。
- **M45 精简：歌词检索只认 `.lrc`，移除手势提示文字**：
  - 用户反馈：① 「这个 lyr 是我当时的错误称呼，不用加进去」——歌词文件夹检索不再支持 `.lyr`；② 歌单列表页底部「从左侧边缘右滑打开音乐设置」提示文字不需要，用户自己知道即可。
  - 修改：`LyricFinder.lyricExts` 由 `setOf("lrc", "lyr")` 改回 `setOf("lrc")`；`LibraryScreen` 删除 Pager Box 内的提示 `Text` 块；抽屉设置页说明文字改为「从这些文件夹（含子文件夹）自动检索 .lrc 歌词，按歌名匹配」；`MusicDrawerContent` 注释同步。
  - 实测（#1 测试机）：`Music/LyricLib` 只放 `夜曲剪辑.lyr`（无 `.lrc`）时播放 `夜曲(剪辑)` 显示「无歌词」（`.lyr` 被忽略）✅；补放 `夜曲剪辑.lrc`（内容 `LRC 仍然正常检索第一行` / `M45 验证第二行`）重启应用后播放同曲，歌词两行正常显示且随进度高亮 ✅（注：adb 直写的新文件需等系统 MediaProvider 收录或重启应用后才对 SAF 目录查询可见，属测试环境特性，非 App 回归——用户通过文件管理器/电脑复制文件不受影响）；歌单列表页底部已无提示文字 ✅；抽屉设置页说明为「自动检索 .lrc 歌词」✅。
  - 测试数据已清理：`playlist_song` 恢复（仅 1|-2、3|129、4|125），播放统计恢复基线（-3|9、-2|15、-1|16），`Music/LyricLib` 删除，`lyric_folders` DataStore 删除。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m45-remove-lyr-hint-20261225\`。
- **M46 抽屉单页化（去掉状态卡片与二级菜单）**：
  - 用户反馈：头部「歌词与曲库设置」卡片没用，且「整个页面都可以单独作为设置页面，不用拉出来后再点设置进二级菜单」。
  - 修改（`LibraryScreen.kt`）：删除 `drawerPage` 状态与 `MusicDrawerContent` 的菜单页/设置子页两级结构，`BackHandler(enabled = drawerIsOpen)` 直接关闭抽屉；`MusicDrawerContent` 重写为单页——头部 `primaryContainer` 色块改为单行（音符图标 + 「音乐」标题 + **右侧 × 关闭按钮**），正文直接是「歌词文件夹」设置区块（计数、列表带 × 移除、添加按钮、底部「完成」）；删除 `DrawerMenuRow` 组件与 `Icons.Default.Settings` import；调用处移除 `drawerPage/onPageChange/nowPlayingTitle` 参数。
  - 实测（#1 测试机）：左缘右滑拉出即直接显示歌词文件夹设置单页（头部「音乐」+×，正文歌词文件夹 0 个/添加按钮/完成）✅；关闭方式全部生效：头部 ×、系统返回键、点右侧遮罩、抽屉上左滑、底部「完成」✅；歌单列表与播放等其它功能不受影响。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m46-drawer-single-page-20261225\`。
- **M47 拉出触发范围放宽（「别死死卡在边缘」）**：
  - 用户反馈：拉出设置抽屉的触发范围不要死死卡在左边缘。
  - 中间尝试：先把触发区从 56dp×200dp 扩到 96dp×全屏高——实测 density 280 下 96dp 仅 168px，起点 x=250/180 仍落在外面，拉不出；最终改为**歌单列表页全页热区**（`fillMaxSize` + `pointerInput`），任意位置向右滑都能拉出；移除 `systemGestureExclusion`（全页超出系统单侧 200dp 排除区上限，且中部滑动不涉及系统返回手势）；组件更名 `PlaylistPageSwipeHandle`。
  - 手势判定：位移超过 `viewConfiguration.touchSlop` 后判主方向——横向主导且 `dx>0` → consume 并跟手拉抽屉；竖向（滚动列表）或向左不消费照常交给下层。主方向为左时调用新增的 `onSwipeLeft` → `drawerScope.launch { pagerState.animateScrollToPage(1) }` 程序化切视频页（全页热区会先于 Pager 拿到事件，向左滑必须显式委托切页；`pagerState` 相应提升到 BoxWithConstraints 作用域）。
  - 打开判定放宽：抬手时 `open = vx > 400f || offset > -drawerWidthPx * 0.6f`（拉出 40% 即展开）。旧阈值「过半（50%）」实测会差一点被收回：模拟器 `input swipe` 的 MOVE 帧稀疏，`VelocityTracker` 末速度常为 0（日志 `settle vx=0.0 offset=-740.0 open=true`，-740/−1424 仅 48%，旧判定 `vx>600 || offset>-712` 均不满足 → 收回）。
  - 实测（#1 测试机，横屏）：页面中部（x=900）、右部（x=1500）、靠内（x=400）右滑均稳定拉出 ✅；左滑切视频页（日志 `pager page=1`）✅；点击歌单行正常进入详情（日志 `down→up dragging=false`，穿透无误触）✅；抽屉 ×/遮罩/返回键/完成 关闭正常（模拟器 `input tap` 的 up 事件延迟数秒属模拟器 input 特性，真机无此问题）✅。
  - 测试插曲（记录避免误判）：本轮曾出现「视频页右滑切不回音乐页」的假象——根因是模拟器 `input tap` 对 SegmentedButton 的点击偶发失效，页面从未切到视频页，后续滑动全部落在音乐页手柄/抽屉上；以日志 `pager page` 与截图核对页面状态后排除 App 回归（视频页无手柄，Pager 行为与 M44~M46 一致）。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m47-wider-edge-zone-20261225\`。
- **M48 抽屉设置页极简化**：
  - 用户反馈：① 截图圈出的说明文字（「从这些文件夹（含子文件夹）自动检索…」）与空态文字（「还没有添加歌词文件夹」）全部去掉，保留「歌词文件夹」标题即可；② 「添加歌词文件夹」按钮与「歌词文件夹」标题放同一行；③ 底部「完成」按钮去掉——设置各项默认立即生效；④ 设置各项之间用符合风格的分隔符隔开；⑤ 调完设置的退出：点右侧空白处 或 在抽屉内空白处按住从右向左滑。
  - 实现（`MusicDrawerContent`）：删除说明 Text 与空态 Text；标题行改为「歌词文件夹」(weight 1f) + 「N 个」计数 + `TextButton(＋ 添加)` 同一行；删除底部 `HorizontalDivider + 完成 TextButton`；分隔符使用与列表 `RowSeparator` 同风格的 0.5dp `outlineVariant` 细线（alpha 0.5）——头部色块与正文之间一条、标题行与文件夹列表之间一条、每个文件夹行之后各一条；设置项（添加/移除文件夹）本就即时写 DataStore 并通过 Flow 刷新 UI，无需确认按钮。
  - 退出方式不变且全部实测：点右侧遮罩空白处 ✅、抽屉内空白处从右向左滑 >60px ✅（原有 `detectHorizontalDragGestures` 逻辑）、头部 × ✅、系统返回键 ✅。
  - 实测（#1 测试机，横屏）：空态时仅显示标题行（「歌词文件夹 · 0 个 · ＋添加」）+分隔线，无任何提示文字 ✅；添加 `Music/测试集` 后标题行计数变「1 个」，列表行「📁 Music/测试集 + ×」且行后细分隔线 ✅；点遮罩关闭 ✅；抽屉空白处右→左滑关闭 ✅；行 × 移除后恢复空态，DataStore 清空（最后连空文件一并删除，设备恢复原状；playlist_song/playCount 均为基线值）✅。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m48-drawer-minimal-20261226\`。
- **M49 去掉抽屉头部色块横幅**：
  - 用户反馈：头部「🎵 音乐 + ×」没必要用一个（primaryContainer）色块横幅。
  - 实现（`MusicDrawerContent` 头部 Row）：删除 `.background(primaryContainer)`；「音乐」字号 headlineSmall→titleLarge、颜色 onPrimaryContainer→默认 onSurface；音符图标 36dp→28dp（tint 保持 primary）；× tint 改 onSurfaceVariant；内边距 start 24/end 8/top-bottom 20 → start 24/end 12/top-bottom 8；保留 `statusBarsPadding()`（避开状态栏时钟）与头部分隔线（HorizontalDivider）。
  - 实测（#1 测试机，横屏）：头部与正文风格一致、无色块；标题行下分隔线仍分隔头部与「歌词文件夹」设置区；遮罩点击关闭正常 ✅。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m49-no-banner-20261226\`。
- **M50 歌词文件夹设置：去数量 + 移除前确认弹窗**：
  - 用户反馈：① 标题行不用写数量（截图中的「1 个」）；② 删除某个歌词文件夹要发弹窗确认。
  - 实现（`LibraryScreen.kt`）：`MusicDrawerContent` 标题行删除 `Text("${lyricFolders.folders.size} 个")`，仅保留「歌词文件夹」+「＋ 添加」；新增状态 `var lyricFolderRemoveTarget by remember { mutableStateOf<String?>(null) }`，抽屉回调 `onRemoveFolder = { lyricFolderRemoveTarget = it }` 不再直接删除；在弹窗区新增 `lyricFolderRemoveTarget?.let { AlertDialog(...) }`：标题「移除歌词文件夹」，正文「确定将「Music/测试集」从歌词文件夹中移除吗？只会取消该文件夹的歌词检索，不会删除手机里的文件。」，按钮「取消 / 移除」；点「移除」才调 `viewModel.removeLyricFolder(uriStr)` 并清空状态，取消/点外部仅清空状态。目录名用 `lyricFolderDisplayName(uriStr)` 解码后显示。
  - 实测（#1 测试机本地 Windows + MuMu，本次本地重新实现并 build 装机）：标题行只显示「歌词文件夹 … ＋ 添加」无数量 ✅；点 `Music/测试集` 行尾 × 弹出确认框 ✅；点「取消」后文件夹仍在、DataStore 仍有该 URI ✅；再点 × →「移除」后列表变空、DataStore 仅剩空 `folders` 键 ✅；随后通过界面把测试前设备上已有的 `Music/测试集` 重新添加恢复，DataStore 回到原 URI，playlist_song / playCount 基线未变 ✅。
  - 备注：M50 曾先在云端沙盒里写过补丁但未编译/未装机（未落盘到本地工程）；本次在本地 Windows 环境从 M49（`2d6fa2c`）重新实现并提交。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m50-drawer-count-confirm-20261226\`。
- **M51 抽屉右侧遮罩支持向左滑关闭**：
  - 用户反馈：抽屉拉出后，在右侧空白处向左滑也希望有反应（像点击那样关闭），不能没反应。
  - 实现（`LibraryScreen.kt` 抽屉右侧遮罩 Box）：除 `.clickable { animateDrawerTo(-drawerWidthPx) }` 外，新增 `.pointerInput(Unit) { detectHorizontalDragGestures(...) }`：状态 `scrimDraggedLeft` 记录拖动方向；左滑时 `change.consume()`、`scrimDraggedLeft = true` 并让 `drawerOffset` 跟手减小（`drawerOffset + dragAmount * 0.9f`，clamp 到 `[-drawerWidthPx, 0f]`）；松手时只要 `scrimDraggedLeft` 为真就 `animateDrawerTo(-drawerWidthPx)` 关闭（**不设最小距离门槛**），否则（向右拖）`animateDrawerTo(0f)` 回弹保持打开；`onDragCancel` 也回弹。遮罩偏移仍由 `drawerRightPx = drawerWidthPx + drawerOffset` 推导，跟手时遮罩同步向左铺开；抽屉 Surface 在遮罩之后绘制，始终位于上层。
  - 调优记录：初版设「左滑 >40px 才关闭」，实测模拟器 `input swipe 1850→1830`（20px）和快速轻扫 `1700→1660`（40px/100ms，扣掉 touchSlop 后剩余位移不足 24dp）都被判回弹，表现为「滑了没反应」；加入速度判定后仍受 touchSlop 影响，最终改为**任意向左拖动即关闭**（位移过 touchSlop 被识别为水平拖动、只要方向向左就关），只有纯点击（未形成拖动）走 clickable 同样关闭。
  - 实测（#1 测试机本地装机，最终构建）：拉出抽屉后在右侧空白处 ① 快速轻扫 40px/100ms（`1700→1660`）→ 关闭 ✅；② 慢速短滑 20px/800ms（`1850→1830`）→ 关闭 ✅；③ 长左滑 300px（`1850→1550`）→ 关闭 ✅；④ 点击右侧空白 `1750,700` → 关闭 ✅；⑤ 向右拖（`1500→1850`）→ 回弹保持打开，不停在半开位置 ✅；关闭后歌单页状态正常无副作用 ✅。测试未改动任何数据（歌词文件夹仍为 `Music/测试集`）。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m51-scrim-swipe-20261226\`。
- **M52 抽屉拖拽双向对称 + 去掉空白处白雾水波纹（另尝试真机 USB 调试）**：
  - 用户反馈：① 向外拉到一半时可以选择往回推，但向内推到一半时不能往回拉，操作体验不对称；② 点击或按住空白处时不需要显示白雾蒙层；③ 想用 USB 连接真机让我直接调试。
  - 真机检查与最终真机验证：起初 `adb devices -l` 只有 3 个 MuMu 模拟器；Windows PnP 能看到 `iQOO Z9 Turbo 长续航版` 但只暴露 MTP/大容量存储接口，无 ADB 接口。用户开启 USB 调试后设备以 `unauthorized` 出现，用户点「一律允许」授权后 adb 识别为真机 `iQOO V2352GA`（Android 16，物理 1260×2800，density 560，USB transport）。随后将同一份 M52 APK `adb install -r` 到真机（24 秒，Success，`lastUpdateTime=2026-12-26 15:44:20`，保留原数据）并启动；真机为竖屏 360dp 宽，抽屉实测宽 945px = 75% 屏宽。真机 `input motionevent` 注入正常，完成全套实测（见下方真机实测），手机端原为空白调试包（无歌单/无歌词文件夹），测试未改动其数据。安装命令与记录：`adb -s 10CF640KLG002H9 install -r XPlayer-debug-20261226-m52.apk`；APK 与 MuMu 验证版为同一文件。
  - 实现（`LibraryScreen.kt`）：
    - 抽屉状态新增 `drawerAnimJob`，`animateDrawerTo` 先取消旧动画再启动，`cancelDrawerAnimation` 在任一拖动开始时调用，避免收尾动画与手指拖动打架；`PlaylistPageSwipeHandle` 的 `onOffsetChange` 也先取消动画。
    - 双判定规则：`settleDrawerByPosition(vx)`（抽屉本体松手：`vx>400` 展开、`vx<-400` 收起，否则 `drawerOffset > -drawerWidthPx*0.5` 展开）；`settleDrawerFromScrim(startOffset, vx)`（右侧空白遮罩松手：`drawerOffset < startOffset-4px` 或 `vx<-400` 关闭，否则保持展开——保留 M51「空白处左滑=点击关闭」语义，同时支持左推后拉回起点保持展开）。
    - 右侧遮罩：`detectHorizontalDragGestures` 记录 `scrimStartOffset`，水平拖动无论方向都 `change.consume()` 并 `drawerOffset = (drawerOffset + dragAmount).coerceIn(-drawerWidthPx,0f)`（双向跟手，比例 1:1）；`onDragEnd` 按 scrim 规则 settle；`onDragCancel` 也 settle。点击保留 `.clickable(...)` 但传 `interactionSource=MutableInteractionSource(), indication=null` → 无涟漪/白雾。
    - 抽屉本体：原 `MusicDrawerContent` 内的单向 `closeDragDx`（只认 `dragAmount<0`、>60px 才关）删除；改为在父级 `Surface` 的 modifier 上挂 `pointerInput`，同样双向跟手 `drawerOffset += dragAmount` + VelocityTracker + `settleDrawerByPosition`。子组件（添加/移除按钮、列表）点击不受影响。
    - 外拉手柄 `PlaylistPageSwipeHandle` 原本在 `dragging=true` 后就是 `offset += dx` 双向跟手，松手 `open = vx>400 || offset > -0.6*drawerWidthPx`，本轮补上拖动开始取消旧动画。
  - 实测（MuMu #1，1920×1080，`input motionevent` 分步按住/反向拖动并截图）：
    - 外拉：`DOWN 300→MOVE 800`（拉出 500px 停机截图：抽屉半开）→ 不松手 `MOVE 800→320` 推回 → `UP`：抽屉关闭回歌单页 ✅；外拉 `300→900` 松手 → 展开 ✅。
    - 抽屉本体：`DOWN 900→MOVE 500`（左推 400px，截图抽屉左移）→ 不松手 `MOVE 500→900` 拉回 → `UP`：展开 ✅；慢速左推 400px 松手（速度不足、位置未过半）→ 回弹展开 ✅；左推 800px（过半）松手 → 关闭 ✅。
    - 右侧遮罩：`DOWN 1750→MOVE 1150`（左推 600px，抽屉左移截图）→ 不松手 `MOVE 1150→1750` 拉回 → `UP`：展开 ✅；遮罩慢速短滑 20px、快速轻扫 40px、长左滑 300px → 均关闭 ✅（保留 M51 语义）。
    - 白雾水波纹：抽屉展开后截屏 before，再 `input motionevent DOWN 1750 700` 按住 700ms 截屏；右侧遮罩区域（x1450-1900,y120-1000）与按住前 **逐像素差异为 0**；抽屉内部空白（x300-1300,y400-1000）按住 vs before 差异也为 0 → 无白雾/涟漪 ✅。
    - 按钮可用性：点「添加」正常拉起系统目录选择器（返回后抽屉保持展开）；点文件夹行 × 弹出「移除歌词文件夹」确认框，点取消后抽屉保持展开、DataStore 仍为 `Music/测试集` ✅。
    - 测试未修改任何数据（歌词文件夹仍为 `Music/测试集`，歌单/播放统计基线不变）。
  - **真机实测（iQOO V2352GA，Android 16，1260×2800 竖屏，density 560；本次 ADB 直连装机实测）**：
    - 启动后歌单页右滑 `200→900`（y=1500）→ 抽屉拉出，宽约 945px（75%）✅；点击右侧空白 `1100,1500` 关闭 ✅。
    - 外拉半程再推回：`DOWN 150→MOVE 650`（拉出 500px，截图抽屉半开约 495px）→ 不松手 `MOVE 650→160` → `UP`：抽屉关闭回歌单页（截图 `m52_phone_out_half.png` / `m52_phone_out_pushback_closed.png`）✅。
    - 抽屉本体左推中途拉回：展开后 `DOWN 700→MOVE 400`（左移 300px，截图抽屉左边缘到 x≈675）→ 不松手 `MOVE 400→700` → `UP`：恢复全展开（`m52_phone_body_pushed.png` / `m52_phone_body_back_open.png`）✅。
    - 右侧遮罩左推中途拉回：`DOWN 1150→MOVE 850`（左推 300px，截图抽屉左移）→ 不松手 `MOVE 850→1150` → `UP`：保持全展开（`m52_phone_scrim_pushed.png` / `m52_phone_scrim_back_open.png`）✅。
    - 白雾水波纹：展开后截屏 before → `input motionevent DOWN 1150 1400` 按住 700ms 截屏 → 右侧遮罩区域（x=960..1250,y=300..2500）逐像素差异 **max=0、changed=0 / 638000 像素**；松手后抽屉关闭 ✅。
    - 测试后真机停在歌单页、抽屉关闭；未添加/修改任何曲库或设置数据。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m52-symmetric-drag-20261226\`。
- **M53 修复全页右滑手势拦截歌单页点击 + 真机补充「我的华语」歌词文件夹（169 首）并实测歌词显示**：
  - **问题一（M47 回归 bug）**：M47 把右滑拉抽屉的手势从左侧窄条改成全页后，`PlaylistPageSwipeHandle` 变成了 `BoxWithConstraints` 里盖在 `Scaffold` 之上的全屏透明 `Box.pointerInput` 兄弟节点。Compose 命中测试只把事件派给最上层命中的 pointerInput 节点（即使没有 consume），导致音乐根页的**新建歌单 FAB、歌单行点击、顶栏「音乐/视频」分段、右上排序/⋮ 菜单全部无响应**（M52 之前只在抽屉/遮罩自身内点过按钮，未覆盖到底层页面，所以直到 M53 真机建歌单导入歌词时才暴露）。MuMu 复现：点 FAB 与 MyFav 行截图完全无变化。
  - **修复**：删除全屏覆盖 `PlaylistPageSwipeHandle`；新增 `@Composable rememberPlaylistPageSwipeModifier(...)` 返回 `Modifier.pointerInput(drawerWidthPx)`，挂到包住 `Scaffold` 的 `Box(Modifier.fillMaxSize().then(playlistSwipeModifier))` 上——手势节点成为正常命中链路的**祖先**：普通点击/按钮/列表竖向滚动先到子节点并正常工作，本节点不消费；手指按下时读 `enabled`（`isAudio && selectedPlaylist == null && !selection.active`）不满足则完全忽略、等所有手指抬起后再继续；位移过 touchSlop 判主方向：横向右拉抽屉（consume 跟手）、横向左切视频页、竖向放行；手势逻辑与 M52 一致。
  - **MuMu #1 回归（M53 装机）**：点新建歌单 FAB → 弹出「新建歌单」输入框 ✅；返回后点 MyFav 行 → 进入歌单详情（带封面的测试歌）✅；从 MyFav 行上起手右滑 → 抽屉正常拉出且未误触歌单行 ✅；点遮罩关闭 → 左滑切到「视频」页（Misc/Speech 视频播放单）✅；点顶栏「音乐」→ 回到音乐根页 ✅；抽屉内「添加」→ 正常拉起系统目录选择器（返回后仍停在抽屉）✅。
  - **问题二（用户需求）**：手机连上 USB 后，为 `/storage/emulated/0/3/音乐/歌词/` 补充对应 `/3/音乐/我的华语/`（170 个音频文件）的 `.lrc` 歌词。
    - 来源：① 手机旧播放器缓存 `Android/data/remix.myplayer/lyric/` 的 175 个 lrc（tar 拉回，按归一化歌名匹配）；② 网易云官方歌词（cloudsearch + song/lyric 接口，按 歌名+歌手+时长 评分）；③ LRCLIB 社区同步歌词（繁→简）。对自动匹配可疑的做人工核对；拉取 4 首疑难音频用 Shazam 声纹识别确认版本：《指纹》=杜宣达版、《梦回还》=呦猫UNEKO（王权篇 OP）、《沦陷》=王靖雯原版、**《鸳鸯戏》文件实际内容为英文歌《Blood Moon》(VANTABLACK) 与歌名不符**。
    - 成品：`D:\DSH\音视频播放器\m53_lyrics\output\我的华语\` **169 个 .lrc**（UTF-8 无 BOM、简体、≥5 行时间轴、时间戳单调；来源约：网易云 110、LRCLIB 44、旧播放器缓存 15）。唯一缺 **《鸳鸯戏》**（文件与歌名不符，跳过错配）；《爱人错过》本地 4:52 但 LRCLIB 时间轴只到 3:28（已有部分同步正常）。
    - 推送手机：PC tar 打包（USTAR，中文名 UTF-8）→ `adb push /sdcard/_m53_lrc.tar` → 手机 `tar xf ... -C '/storage/emulated/0/3/音乐/歌词'` → `/storage/emulated/0/3/音乐/歌词/我的华语/` 169 个文件 692K。手机端目录选择器添加 `3/音乐/歌词` 并授权 → DataStore `files/datastore/lyric_folders.preferences_pb` 写入 `content://com.android.externalstorage.documents/tree/primary%3A3%2F%E9%9F%B3%E4%B9%90%2F%E6%AD%8C%E8%AF%8D`；抽屉显示「3/音乐/歌词」。
    - **真机实测（iQOO V2352GA，Android 16，1260×2800，density 560）**：`install -r` M53 43.6 秒 Success。新建临时歌单 `LyricTest` → 添加歌曲 → 选择文件（vivo 系统文件选择器）→ 勾选《爱错》《爱人错过》《爱我还是他》→ 完成导入（3 首入库，封面缓存生成 -2.img/-3.img）→ 点播进入播放页：
      - 《爱我还是他》陶喆（网易云官方）：0:20 高亮「黑暗中的我们都没有说话」、1:53 高亮「这是不是命运对我的惩罚」，与进度吻合 ✅
      - 《爱错》王力宏（LRCLIB）：0:03 起显示「北风毫不留情 把叶子吹落 …」及后续行 ✅
      - 《爱人错过》告五人（LRCLIB）：0:04 显示歌词；0:52 高亮「走过 路过 没遇过」对应时间轴 [00:47.99]→[00:52.59] ✅
      - 证明：SAF 持久授权在真机 Android 16 生效、`collectLyricFiles` 递归子目录「我的华语」生效、归一化歌名匹配与歌词解析/滚动高亮正常。
    - **测试数据已完全清理**：导入前用设备 `sqlite3 databases/xplayer.db ".dump"` 备份（413,406 字节）；测试后 `am force-stop` → 删除 `files/covers/-2.img`、`-3.img`、删除 DB/WAL/SHM → 将备份 SQL 通过 stdin 导入 → `pragma integrity_check`=ok、`media_track`=1167、`sum(length(title))`=19233、`sum(length(filePath))`=64749、`max(id)`=1000103925、`playlist`=0、`playlist_song`=0、`sqlite_sequence` 空、covers 空；删除空 `files/lyrics` 目录；重启后显示「还没有歌单」，歌词文件夹配置保留。MuMu #1 歌单/曲库基线未改动。
  - 涉及文件：`app/src/main/java/io/github/xyxio/xplayer/ui/library/LibraryScreen.kt`（仅此一个源码文件）。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m53-lyrics-and-swipe-fix-20261226\`（改前 LibraryScreen.kt、README.md、DESIGN.md）。交付 APK：`XPlayer-debug-20261226-m53.apk`。
- **M54 抽屉视觉层级：去掉「🎵 音乐」大标题 + 分隔线加深并分两级**：
  - 用户反馈：① 设置界面的分隔符太浅；② 大项与小项之间的分隔符样式长得一样；③ 「音乐界面的大标题」之前说好了不需要，也没删干净。
  - 定位：`MusicDrawerContent`（`LibraryScreen.kt`）头部仍是 🎵 音符图标 + 「音乐」`titleLarge` 大标题 + ×；分隔线三处中，头部下为 `HorizontalDivider()`（1dp、outlineVariant #2B3A4C、通栏），「歌词文件夹」下与文件夹条目之间都是 `0.5dp outlineVariant.copy(alpha=0.5f)`、缩进 20dp。真机截图取色：抽屉底 `(26,38,50)`；改前头部线 4px `(43,58,76)`（仅比底亮 ~20）、分组线与条目线 2px `(35,48,63)`（仅亮 ~10，几乎看不见）→ 三类线在视觉上都像很淡的细线，层级无区分。
  - 修改（仅 `MusicDrawerContent`）：
    - 头部：删除 `Icons.Default.MusicNote` 图标与「音乐」`titleLarge` 大标题；头部 Row 改为 `Arrangement.End`，只保留右侧 × `IconButton`（`statusBarsPadding` + 上下 padding 4dp，比原来更紧凑）；无障碍描述「关闭」不变。
    - 新增局部配色：`sectionDividerColor = outline.copy(alpha=0.9f)`、`itemDividerColor = outline.copy(alpha=0.5f)`（`outline=#5A7189`）。
    - 大项分隔线（2 处：头部 Row 下；「歌词文件夹」分组标题 Row 下）：`HorizontalDivider(thickness=1.5.dp, color=sectionDividerColor)`，通栏不缩进。
    - 小项分隔线（文件夹条目之间）：`HorizontalDivider(modifier=padding(start=20.dp,end=20.dp), thickness=0.75.dp, color=itemDividerColor)`，细、较淡、左右缩进。
  - 实测（真机 iQOO V2352GA 1260×2800 + MuMu #1）：
    - 真机 M54 装机 `lastUpdateTime=19:59:02`，右滑拉出抽屉截图 `m54_phone_drawer_after.png`：头部不再有「🎵 音乐」大标题，仅右上 ×；「歌词文件夹 ＋ 添加」行头尾各一条明显粗亮通栏线；文件夹行「3/音乐/歌词 ×」下为细淡缩进线。
    - 像素取色对比（x=700 列）：大项线 **6px `(84,106,129)`**（比底亮 +58/+68/+79），小项线 **3px `(58,76,94)`**（比底亮 +32/+38/+44）；改前分别为 4px `(43,58,76)` 与 2px `(35,48,63)`。大项线通栏 945px，小项线左右缩进 70px（x≈70..875）。
    - MuMu #1（1920×1080）：装机后右滑拉出抽屉，同样无大标题、大/小两级线清晰；临时添加 `Music` 文件夹后两条文件夹行之间的分隔线为细淡缩进线、与上方两条大项线明显不同（截图 `m54_mumu_two_folders.png`）；确认弹窗移除该临时文件夹后 DataStore 恢复为仅 `Music/测试集`；点右上 × 关闭抽屉回到歌单页（`m54_mumu_after_x.png`）、右滑重新拉出正常、长拖 > 半宽关闭正常（`m54_mumu_after_drag_close2.png`），歌单/曲目基线（3 歌单/6 曲目）未变。
    - 真机测试后抽屉保持打开状态展示新界面；歌词文件夹配置仍为 `3/音乐/歌词`；未改动用户数据。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m54-drawer-hierarchy-20261226\`（改前 `LibraryScreen.kt`、README.md、DESIGN.md）；交付 APK：`XPlayer-debug-20261226-m54.apk`。
- **M55 抽屉只保留滑动开合：去掉头部（含仅剩的 ×），取消遮罩轻点关闭**：
  - 用户反馈：M54 去掉「音乐」大标题后头部只剩一个 ×「更丑了」，建议只保留滑动作为抽屉唯一的开关方式。
  - 修改（`LibraryScreen.kt`）：
    - `MusicDrawerContent`：删除整个头部 Row（原 `IconButton(onClose)` ×），并删除 `onClose` 参数及调用处 `onClose = { animateDrawerTo(...) }`；顶部直接是「歌词文件夹 ＋ 添加」分组标题行；`statusBarsPadding()` 从头部移到内容滚动 Column（`Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())`），保持避开状态栏时钟；大项分隔线（标题下 1.5dp 亮线）与小项分隔线（条目间 0.75dp 缩进淡线）保留。
    - 右侧遮罩：删除 `.clickable(interactionSource = scrimInteraction, indication = null) { animateDrawerTo(-drawerWidthPx) }` 与 `scrimInteraction`；遮罩只剩横向拖动手势（左拖跟手关闭 / 中途右拉可拉回 / 松手按 `settleDrawerFromScrim` 结算）。点按遮罩不消费也不关闭（detectHorizontalDragGestures 只识别横向拖动，不会把事件传给底层页面）、无涟漪无波纹。
    - 保留：歌单页任意位置右滑拉出（M53 祖先节点方式）、遮罩/抽屉左滑关闭（M52 双向跟手）、系统返回键 `BackHandler` 收起抽屉（系统默认返回行为，避免返回键直接退出应用）。
  - 实测（真机 iQOO V2352GA 1260×2800，`lastUpdateTime` 本次装机）：
    - 右滑拉出：抽屉顶部直接是「歌词文件夹  ＋ 添加」，下方大项亮线、文件夹行「3/音乐/歌词 ×」、小项细线；无标题、无 × 按钮（`m55_phone_drawer.png`）。
    - 点遮罩中心 `input tap 1120 1500`：前后截图 **md5 完全一致**（`49d750f4…`）→ 点按不再关闭 ✅。
    - 遮罩左滑 `input swipe 1150 1400 850 1400 250`：抽屉关闭回歌单页（`m55_phone_after_scrim_swipe.png`）✅。
    - 抽屉本体拖动：`DOWN 800 1600 → MOVE 700/600/500` 时截图抽屉右边缘从 945px 跟手移到 ~675px（`m55_phone_drag_hold.png`）✅；连续一次拖到 200（600px > 半宽 472.5px）松手 → 抽屉关闭（`m55_phone_after_drag3.png`）✅。（其间一次在按住拖动中间插入 `screencap` 后松手回到全开，为注入时序被截图命令打断的假象；连续拖动与 MuMu 上多次验证均正常，拖动/结算逻辑未改。）
    - 系统返回键：右滑打开后 `input keyevent 4` → 抽屉收起回歌单页（`m55_phone_after_back.png`）✅。
    - 点遮罩不穿透：在遮罩区域正对底层 FAB 的位置 `input tap 1120 2590`，前后截图 md5 一致（`19dc5280…`），无「新建歌单」弹窗、无其他动作 ✅。
    - 文件夹行 × 仍正常：点「移除」→ 弹「移除歌词文件夹 / 确定将「3/音乐/歌词」…」确认框，点取消后抽屉仍展开、DataStore 仍为 `…3%2F%E9%9F%B3%E4%B9%90%2F%E6%AD%8C%E8%AF%8D` ✅；真机 `media_track`=1167、`playlist`=0 未被改动。
    - 真实机最终停在抽屉展开的新界面（`m55_phone_final.png`）。
  - MuMu #1 回归（M55 装机）：右侧遮罩左滑 `1700 700→1300 700` 关闭（截图与根页 md5 相同）✅；遮罩轻点前后截图 md5 相同（不关闭）✅；关闭后点「新建歌单」FAB 正常弹出弹窗（`m55_mumu_fab_dialog.png`）✅；抽屉为无头部新样式（`m55_mumu_drawer.png`）✅；歌单/曲目基线未变。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m55-swipe-only-drawer-20261226\`（改前 `LibraryScreen.kt`、README.md、DESIGN.md）；交付 APK：`XPlayer-debug-20261226-m55.apk`。
- **M56 图标列对齐 + 迷你播放条新增「循环方式 / 上一首」+ 右侧按钮边距收紧**：
  - 用户反馈（3 张截图）：① 歌单详情的 icon 纵向对齐（截图里顶栏「✓≡、⚌」与下方行尾「🗑、≡」没上下对成列）；② 底部迷你播放条再加两个按钮：「循环方式」「上一首」；③ 根页右侧的 ≡、⋮、新建歌单 FAB、迷你条播放/下一首这几枚按钮右边距太大，收紧一点。
  - 实现（`LibraryScreen.kt`、`MiniPlayerBar.kt`、`PlaybackUi/PlayerViewModel` 无需改动）：
    - 顶栏图标列对齐：`PlaylistDetailTab` 与 `VideoPlaylistDetailTab` 顶栏 Row 的 `end` padding 8dp→4dp（与行尾 `TrackRow` end padding 4dp 一致）；把「多选 Checklist」「显示设置 Tune」两个 IconButton 换成 `Row(Modifier.width(88.dp), CenterVertically)` 图标组：Checklist 仍用默认 48dp IconButton（占 48dp 槽位，与行尾 `TrailingIcons` 里 48dp 的 🗑/⋮ 同列）；Tune 改为 40dp 圆形可点 `Box`（占 40dp 槽位，与行尾 40dp `DragHandle` 同列）；列表为空不显示 Checklist 时用 `Spacer(48.dp)` 占位，保证 Tune 仍与下方 ≡ 同列。`TrailingIcons(88dp=48+40)` 与 `TrackRow` 未改。
    - 迷你条（`MiniPlayerBar.kt` 重写右侧控制区，M56 起 4 键）：从左到右 `循环方式` → `上一首` → 44dp 圆形描边 `播放/暂停` → `下一首`。循环方式图标/高亮与播放页一致：顺序=`Repeat` + 次要灰 #9FB3C8，随机=`Shuffle` + primary #7CC4FF，单曲循环=`RepeatOne` + primary。函数新增 `playMode: PlayMode`、`onCycleMode`、`onPrev` 参数；`LibraryScreen` 用 `playerVm?.playMode?.collectAsState() ?: remember { mutableStateOf(PlayMode.SEQUENTIAL) }` 取 `miniPlayMode`，回调 `playerVm.cyclePlayMode()` / `playerVm.prev()`。按钮改用紧凑自绘 `MiniIconButton(onClick, size=36.dp)`（圆角 clip + clickable + 居中图标），避免 M3 IconButton 48dp 最小占位 ×4 把歌名挤没；Row padding 改 `start=12dp, end=4dp, vertical=8dp`；封面仍 56dp，歌名/歌手列 weight(1f)。
    - 右缘统一收紧到 4dp：① `PlaylistListTab`、`VideoPlaylistListTab` 的 ListItem `trailingContent` Row 加 `Modifier.offset(x = 12.dp)`（ListItem 默认 end padding 16dp → 有效 4dp）；② Scaffold `floatingActionButton` 各分支（新建歌单 / 添加歌曲 / 新建播放单+最近播放 / 添加视频）全部加 `Modifier.offset(x = 12.dp)`（16dp → 4dp）；③ 迷你条 `end` padding 16dp→4dp。
  - 实测（真机 iQOO V2352GA，1260×2800，density 560；手机库现有用户歌单「华语」18 首、media_track 1185 条）：
    - 装机：`adb install -r` 本次触发 vivo「超级守护」外部来源安装拦截（`com.android.packageinstaller/PackageInterceptActivity`，提示「此应用未经vivo人工亲测…您可授权本次安装」），点弹窗内嵌「授权本次安装」后 Success（`lastUpdateTime=2026-12-27 17:30:05`），数据保留。
    - 图标对齐（顶栏 vs 行尾图标中心 x）：改前 Checklist 979.5 / Tune 1147.5，行尾 🗑 1021.5 / ≡ 1175.5（错位 42px、28px）；改后 Checklist **1021.5**、Tune **1175.5**，与 🗑 1021.5、≡ 1175.5 **完全同列（0px 偏差）**；垂直中线：顶栏图标 425~426.5、文字「18 首」426~426.5、行尾图标 640.5，行内一致（`m56_phone_detail.png`）。
    - 根页右缘：≡ 中心 x=1007.5（旧 966，+41.5px）、⋮ 中心 x=1161.5（旧 1119.5，+42px）；「新建歌单」FAB 右缘 x=1245 → 距屏右 15px≈4dp（旧 56px/16dp）；根页最终截图 `m56_phone_final_root.png`。
    - 迷你条四键（`m56_phone_minibar.png` 及放大 crop）：循环 769.5｜上一首 895.5｜播放圆 1042.5｜下一首 1182.5（中心 x）；下一首图标右缘 1207 → 距屏右 52px≈15dp（旧 124px/35dp）；歌名「我不难过」/「孙燕姿」完整显示不截断；播放/暂停圆仍 44dp。
    - 循环方式连点 3 次（取循环图标区主色）：顺序=灰 (159,179,200) `Repeat` → 随机=(124,196,255) `Shuffle` → 单曲循环=(124,196,255) `RepeatOne` → 再点回 `Repeat` 灰 ✅（`m56_loop_modes_zoom.png`），验证后已回到顺序播放。
    - 上一首/下一首（`m56_prevnext_compare.png`）：我不难过 →（下一首）爱我还是他·陶喆 →（下一首）背叛·曹格 →（上一首）爱我还是他 ✅；播放中暂停图标、暂停后播放图标正常。测试结束已暂停并返回根页（minibar 保留，显示播放键）。测试播放使《我不难过》播放次数 +1（正常播放行为），未改动歌单/曲库。
    - MuMu #1（1920×1080）：根页 ≡ 1793.5 / ⋮ 1870.5、FAB 右缘 1912（距 7px）；音乐详情与视频详情顶栏图标均与行尾完全同列（Checklist 1800.5=🗑/⋮、Tune 1877.5=≡）；视频根页两行 ≡/⋮ 与两个 FAB 同样收紧；点 FAB 仍正常弹出「新建歌单 / 添加视频」等弹窗（offset 后点击区域同步）；迷你条 4 键显示正常（`m56_mumu_minibar.png`、`m56_mumu_video_detail.png`）。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m56-icon-align-minibar-margins-20261227\`（改前 LibraryScreen.kt、MiniPlayerBar.kt、README.md、DESIGN.md）；交付 APK：`XPlayer-debug-20261227-m56.apk`。
- **M57 通知栏 / 通知中心媒体控件新增「循环方式」按钮（MediaSession customLayout + 自定义命令）**：
  - 用户需求（附通知中心媒体卡片截图，卡片里只有 上一首｜播放/暂停｜下一首）：在通知栏媒体控件的控制行加一个「循环方式」按钮（截图上用红字标注在「下一首」右侧）。
  - 现状与方案：应用播放走 `XPlayerService : MediaSessionService` + `MediaSession`（ExoPlayer）；通知栏/通知中心的媒体卡片由系统根据 MediaSession 的媒体按钮生成。Media3 1.9.0 的 `MediaSession.Builder.setCustomLayout(List<CommandButton>)` 可声明自定义按钮：`CommandButton` 的默认槽位是 overflow(6)，`DefaultMediaNotificationProvider.getMediaButtons()` 会把它追加在默认的 上一首/播放暂停/下一首 之后（反编译 media3-session 1.9.0 核对过 `getMediaButtons` / `getCustomLayoutFromMediaButtonPreferences` 逻辑）；点击动作通过自定义 `SessionCommand` 回到 `MediaSession.Callback.onCustomCommand`。
  - 实现：
    - `PlayerViewModel.kt`：把播放模式循环逻辑抽成顶层扩展 `fun Player.cyclePlayMode()`（顺序 → 随机 → 单曲循环 → 顺序，原样搬移）；`PlayerViewModel.cyclePlayMode() = withController { it.cyclePlayMode() }` 保持播放页/迷你条行为不变，XPlayerService 复用同一函数。
    - `XPlayerService.kt`：
      · 新增 `cycleModeCommand = SessionCommand("io.github.xyxio.xplayer.CYCLE_PLAY_MODE", Bundle.EMPTY)`；
      · `MediaSession.Callback.onConnect`：在 `ConnectionResult.DEFAULT_SESSION_COMMANDS` 基础上 `add(cycleModeCommand)` 开放给所有控制器（含系统媒体控件/通知控制器），并通过 `AcceptedResultBuilder.setCustomLayout(listOf(buildCycleModeButton()))` 下发按钮；
      · `MediaSession.Builder(...).setCallback(sessionCallback).setCustomLayout(listOf(buildCycleModeButton()))`；
      · `onCustomCommand`：`customAction == CYCLE_PLAY_MODE` → `player?.cyclePlayMode()`，返回 `SessionResult(RESULT_SUCCESS)`；
      · `buildCycleModeButton()`：按当前播放器状态取图标/名称 —— 随机=`ICON_SHUFFLE_ON`/"随机播放"、单曲循环=`ICON_REPEAT_ONE`/"单曲循环"、顺序=`ICON_REPEAT_ALL`/"顺序播放"；`CommandButton.Builder(icon).setDisplayName(label).setSessionCommand(cycleModeCommand).build()`；
      · 监听 `Player.Listener.onShuffleModeEnabledChanged / onRepeatModeChanged` → `refreshCycleModeButton()`（`session.setCustomLayout(listOf(...))`），无论模式是从通知栏、播放页还是迷你条切换，通知按钮图标都即时刷新；`onDestroy` 移除 listener。
      · 未改通知渠道/图标/其他命令；标准 上一首/播放暂停/下一首 仍由系统按播放器命令生成。
  - 真机实测（iQOO V2352GA，Android 16 / OriginOS，1260×2800，density 560）：
    - 装机 `adb install -r`：再次触发 vivo「超级守护」外部来源安装拦截，自动点弹窗内嵌「授权本次安装」后 `Success`；启动 → 进「华语」歌单 → 点播《我不难过》→ 播放中通知正常出现。
    - `adb shell cmd statusbar expand-notifications` 展开通知中心截图（`m57_phone_notif_center.png`）：媒体卡片《我不难过 / 孙燕姿》控制行出现 **4 个按钮** —— 上一首、暂停、下一首、**循环方式**（在「下一首」右侧，正是红字标注位置）；无障碍节点：`跳转到上一项 [105,783][189,867]`、`暂停 [346,783][430,867]`、`跳转到下一项 [587,783][671,867]`、**`顺序播放 [828,783][912,867]`**（自定义按钮带 displayName 描述）。
    - 点 `(870,825)` 连点 3 次 → uiautomator 读取第 4 个按钮描述依次为 **顺序播放 → 随机播放 → 单曲循环 → 顺序播放**；截图放大（`m57_notif_3modes.png`）确认图标依次为 循环双箭头（Repeat）→ 交叉箭头（Shuffle）→ 带 1 的循环箭头（RepeatOne）✅（系统通知图标固定白色 (200,198,199)，靠图形区分）。
    - 与 App 内状态同步：通知栏点 1 次（随机播放）→ 返回 App 截图（`m57_sync_shuffle_app.png`）：迷你条循环图标变浅蓝 Shuffle（取色 (124,196,255)）；再点 → 单曲循环：迷你条变浅蓝 RepeatOne（同色，1087 明亮像素与之前单曲循环一致）；再点 → 顺序播放：迷你条回灰 Repeat（(159,179,200)）✅。暂停态通知卡片同样显示 4 个按钮（`m57_notif_paused.png`：播放三角 + 顺序播放）。
    - App 内迷你条循环按钮本身回归（抽共用函数后）：点一下 → 蓝 Shuffle；再点两下 → 回灰 Repeat ✅。MuMu #1（1920×1080）装 M57 后点播 MyFav 歌曲：4 键迷你条正常、无 FATAL（桌面模拟器无手机通知中心媒体卡片，本功能以真机验证为准）。
    - 测试结束：模式恢复 顺序播放、已暂停、应用停在根页（通知中心收起）；测试点播《我不难过》使该曲播放次数 +1（正常播放行为），未改歌单/曲库数据。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m57-notification-cycle-20261227\`（改前 XPlayerService.kt、PlayerViewModel.kt、README.md、DESIGN.md）；交付 APK：`XPlayer-debug-20261227-m57.apk`。
- **M58 锁屏媒体卡片（与通知中心同款，含 4 个控制按钮）**：
  - 用户需求：「另外添加上锁屏时的通知,可以和现在通知中心用同款通知卡片」。
  - 排查：锁屏时 XPlayer 的通知不显示。查系统状态：通知本身没有问题 —— `dumpsys notification --noredact` 显示 `NotificationRecord(... xyxio ...): channel=default_channel_id ... category=transport groupKey=media3_group_key actions=4 vis=PUBLIC`、Flags `ONLY_ALERT_ONCE|NO_CLEAR|FOREGROUND_SERVICE`（Media3 默认已 `setVisibility(PUBLIC)`、MediaStyle、4 个动作、含 M57 的循环方式自定义按钮）；但 vivo 的应用通知设置里 `AppSettings: io.github.xyxio.xplayer.debug (10450) importance=DEFAULT ... isShowKeyguard=false` → **系统里本应用的「锁屏通知」开关是关闭的**（vivo 的每应用门控，对照系统里 473/614 个应用为 true，侧载新应用默认关）。另：媒体通知渠道 `default_channel_id`（名称「正在播放」、IMPORTANCE_LOW）`mLockscreenVisibility=-1000`（未指定）。
  - 处理：
    1. **系统设置（关键）**：在真机「设置 → 通知与状态栏 → 锁屏通知」列表里找到 XPlayer（原显示「已关闭锁屏通知」）→ 点进去打开「显示锁屏通知」开关（详情保持「跟随系统（始终）」）。`dumpsys notification` 确认变为 `isShowKeyguard=true`；`adb install -r` 覆盖升级后该权限保持（M58 重装后仍为 true）。
    2. **App 侧（`XPlayerService.kt`，M58 代码改动）**：新增 `ensureLockscreenVisibleMediaChannel()`，在 `onCreate()` 构建 ExoPlayer/MediaSession 之前先建好（或更新）Media3 所用的 `default_channel_id` 渠道（名称「正在播放」、IMPORTANCE_LOW、无角标），并把 `lockscreenVisibility = Notification.VISIBILITY_PUBLIC` 显式声明（Media3 自己创建的渠道未指定此项）。这样全新安装时渠道自带锁屏可见声明。实测已存在渠道的该字段系统不允许更新（重装后 `mLockscreenVisibility` 仍为 -1000），本机锁屏显示实际由 vivo 的 `isShowKeyguard` 权限门控（已打开）。
  - 真机实测（iQOO V2352GA，Android 16 / OriginOS，1260×2800；M58 装机 `lastUpdateTime=2026-12-27 18:21:26`，安装时自动点掉 vivo 超级守护「授权本次安装」）：
    - 打开「显示锁屏通知」后：回 App 点播《我不难过》→ `input keyevent 26` 熄屏 → `input keyevent 224` 亮屏 → 锁屏截图 `m58_lockscreen.png`：**锁屏出现与通知中心同款的媒体卡片**（XPlayer 图标封面、我不难过/孙燕姿、折叠箭头、4 个按钮：上一首 ▶/暂停 下一首/循环双箭头），与通知中心卡片样式一致。
    - 锁屏 UI 树（`m58_lock_ui2.xml`，com.android.systemui）：XPlayer 卡片 `[56,2020][1204,2372]`，按钮节点 `跳转到上一项 [105,2239][189,2323]`、`播放 [346,2239][430,2323]`、`跳转到下一项 [587,2239][671,2323]`、**`顺序播放 [828,2239][912,2323]`**（M57 自定义循环方式按钮，clickable）。
    - 锁屏上按钮可点：保持亮屏（`svc power stayon true`，测后恢复 0）后亮屏锁屏状态点击循环按钮 → 截图 `m58_lock2_shuffle.png`：播放中（⏸）且第 4 个按钮变为 **Shuffle 交叉箭头**，`dumpsys media_session` 的 custom action 由「顺序播放」→「随机播放」✅；随后在锁屏上继续点击该按钮，UI 树依次读到 `随机播放 → 单曲循环 → 顺序播放` ✅（锁屏上可直接切换，无需解锁）。注：期间有一条微信通知插入使锁屏媒体卡片上移（按钮 y 2239→1972），按旧坐标点击会点到卡片外（曾出现指纹/密码提示界面），已按实时 UI 树的坐标操作。
    - 截图证据：`m58_lockscreen.png`（锁屏媒体卡片，暂停态）、`m58_lock2_shuffle.png`（锁屏上点循环方式后变随机播放）、`m58_xplayer_lock_setting.png`（系统 XPlayer 锁屏通知开关已开）。
    - 测试结束后收尾：模式已在锁屏上点回 **顺序播放**、播放已暂停（`dumpsys media_session`：state=PAUSED，custom action=顺序播放）、`svc power stayon false` 还原（`stay_on_while_plugged_in=0`）、屏幕熄灭锁屏；未改歌单/曲库数据。MuMu 实例本轮已关闭（16416 拒绝连接）故未在模拟器重复验证；M57 时 MuMu 已回归。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m58-lockscreen-notification-20261227\`（改前 `XPlayerService.kt`、README.md、DESIGN.md）；交付 APK：`XPlayer-debug-20261227-m58.apk`。
- **M59 播放页右下角「编辑标签」按钮（把旧的音乐标签编辑功能放到播放页）**：
  - 用户需求（附播放页截图，红圈圈住控制行最右侧的「⋯」占位按钮）：「之前我们做过一个简单的音乐标签编辑功能，现在我想了想可以放在这里」。
  - 现状：`PlayerScreen` 控制行五槽布局最后一槽是占位 `IconButton(onClick = {})` + 半透明 `MoreHoriz`（contentDescription「占位」）；旧的「编辑标签」弹窗是 `LibraryScreen.kt` 里的私有 `EditTagsDialog(track, …)`，由歌曲 ⋮ 菜单 `TrackMenu(onEditTags=…)` 触发——但当前代码里 `TrackMenu` 已无任何调用点（`editTagsTarget` 也从不被赋值），旧入口实际不可达，弹窗被闲置。
  - 实现：
    - **抽出共用弹窗** `app/src/main/java/io/github/xyxio/xplayer/ui/EditTagsDialog.kt`（新文件，包 `io.github.xyxio.xplayer.ui`）：`EditTagsDialog(initialTitle: String, initialArtist: String?, initialAlbum: String?, onDismiss, onConfirm)`——同一个「编辑标签」AlertDialog（歌名/歌手/专辑三个 OutlinedTextField，歌名为空时「保存」禁用，取消/保存按钮），初值用 `remember(initialTitle, initialArtist, initialAlbum)`；`LibraryScreen.kt` 删除原私有实现并改为调用共用版（传 `track.title/artist/album`）。
    - `PlayerScreen.kt`：新增 `var showTagEditor by remember { mutableStateOf(false) }`；`BackHandler` 把 `showTagEditor` 计入「弹窗打开先关弹窗」优先逻辑；控制行第 5 槽由占位改为 `IconButton(onClick = { if (ui.hasMedia) showTagEditor = true }, enabled = ui.hasMedia)` + `Icons.Default.Edit`（contentDescription「编辑标签」，tint onSurfaceVariant / 无媒体时 35% 透明度，28dp；删除 MoreHoriz 及其 import）；在 SpeedDialog/TimerDialog 之后渲染 `EditTagsDialog(initialTitle = ui.title, initialArtist = ui.artist.takeIf{…}, initialAlbum = ui.album.takeIf{…}, onDismiss = { showTagEditor = false }, onConfirm = { title, artist, album -> viewModel.updateCurrentPlayingTags(title, artist, album); showTagEditor = false })`。
    - `PlayerViewModel.kt`：`PlaybackUi` 新增 `album: String = ""`（来自 `md?.albumTitle`）；新增 `updateCurrentPlayingTags(title, artist, album)`：trim/空转空 → `repo.updateTrackTags(currentTrackId, …)` 写库（与旧功能同一 DAO：`UPDATE media_track SET title,artist,album WHERE id=:id AND uploaded=1`）→ `refreshPlayingMetadata(...)` → `Toast「标签已保存」`。`refreshPlayingMetadata`：`withController` 取队列全部 `MediaItem`（`mediaItemCount/getMediaItemAt`），仅对当前 index 且 `mediaId.toLongOrNull()==trackId` 的条目用 `mediaMetadata.buildUpon().setTitle(title).setArtist(artist).setAlbumTitle(album).build()` 替换元数据（`item.buildUpon().setMediaMetadata(md).build()`），再 `setMediaItems(items, index, currentPosition)` + `prepare()` + 恢复 `playWhenReady` + 重新应用倍速 → 播放页标题/歌手、迷你条、通知栏/锁屏媒体卡片（都读同一 MediaMetadata）立即变新标签；传入当前进度，进度不跳。
  - 真机实测（iQOO V2352GA，Android 16；M59 装机 `lastUpdateTime=2026-12-27 18:35:12`，vivo 超级守护拦截自动点「授权本次安装」，随后出现 BiometricPrompt 并 Success）：
    - 播放页（`m59_player.png`）：控制行最右原来的半透明「⋯」占位已变为可用的铅笔「编辑标签」按钮（灰蓝色，与循环图标同系）。
    - 点击铅笔 → 弹出「编辑标签」（`m59_dialog_open.png`；UI 树三个 EditText 值）：歌名「我不难过」、歌手「孙燕姿」、专辑「未完成」全部正确回填 ✅。
    - 修改：点歌名输入框键盘弹出、弹窗上移（字段 y 531/783/1035，保存按钮 y≈1427）；清空后 `adb input text` 依次输入 `TEST_TITLE`、`TEST_ARTIST`、`TEST_ALBUM`（`input text` 只支持 ASCII，中文原值随后用 SQL 还原）；UI 树三字段均显示测试值。
    - 点「保存」（`m59_after_save.png`）：播放页标题立即变 **TEST_TITLE**、歌手 **TEST_ARTIST**，屏幕出现 Toast「标签已保存」，进度从保存前 128054ms(2:08) 继续到 **2:12**（未跳回 0、仍播放、歌词继续滚动）→ 元数据重建成功、播放不被中断 ✅。
    - 数据库核对：`media_track` id=-1 由 `我不难过|孙燕姿|未完成|playCount 4` 变为 `TEST_TITLE|TEST_ARTIST|TEST_ALBUM|playCount 5` → 写库成功 ✅。
    - 还原：force-stop 后 `UPDATE media_track SET title='我不难过', artist='孙燕姿', album='未完成' WHERE id=-1` → 查回原值 `我不难过|孙燕姿|未完成`；重启 App 再进播放页显示原中文标题/歌手与铅笔按钮（`m59_restored_player.png`）。数据库 `media_track`=1185、`playlist`=1、`playlist_song`=18 未变；测试点播使《我不难过》playCount 4→6（正常播放行为）。测试结束已暂停并返回根页（`m59_phone_final.png`）。
    - 说明：旧 `TrackMenu`（含编辑标签/裁剪歌曲菜单项）及 `LibraryScreen` 里 `editTagsTarget` 分支保留未删（已无入口，历史代码）；`EditTagsDialog` 现由两处共用（LibraryScreen 传 track 字段，PlayerScreen 传 PlaybackUi 字段）。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m59-player-tag-edit-20261227\`（改前 LibraryScreen.kt、PlayerScreen.kt、PlayerViewModel.kt、README.md、DESIGN.md；新增 `ui/EditTagsDialog.kt`）；交付 APK：`XPlayer-debug-20261227-m59.apk`。
- **M60 编辑标签精简：只保留「歌名」「歌手」，移除「专辑」编辑**：
  - 用户需求：「编辑标签这个功能只需要保留歌名和歌手的编辑就好，不需要保留专辑的编辑」。
  - 实现：
    - `ui/EditTagsDialog.kt`：删除「专辑」`OutlinedTextField` 及 `initialAlbum` / `album` 参数；签名改为 `EditTagsDialog(initialTitle: String, initialArtist: String?, onDismiss, onConfirm: (title: String, artist: String?) -> Unit)`（歌名必填、歌手可空，歌名为空「保存」禁用不变；`remember(initialTitle, initialArtist)`）。
    - `PlayerScreen.kt`：弹窗调用只传 `initialTitle = ui.title`、`initialArtist = ui.artist.takeIf { it.isNotBlank() }`，`onConfirm = { title, artist -> viewModel.updateCurrentPlayingTags(title, artist); showTagEditor = false }`。
    - `PlayerViewModel.kt`：`updateCurrentPlayingTags(title, artist)`、`refreshPlayingMetadata(trackId, title, artist)` 去掉 album 参数；元数据改为 `item.mediaMetadata.buildUpon().setTitle(title).setArtist(artist).build()`（**不再调用 setAlbumTitle**，`buildUpon` 保留原有 albumTitle）；移除 M59 为回填专辑而加的 `PlaybackUi.album` 字段及其映射（不再需要）。
    - `MediaTrackDao.kt`：`updateTags(id,title,artist,album)` → `updateTitleArtist(id, title, artist)`，SQL 改为 `UPDATE media_track SET title = :title, artist = :artist WHERE id = :id AND uploaded = 1`（不再触碰 album 列）。
    - `MediaRepository.updateTrackTags(id, title, artist)`、`LibraryViewModel.updateTrackTags(id, title, artist)`、`LibraryScreen` 里 `EditTagsDialog` 的调用同步改为两参（保存后依然写库并重启播放队列元数据 → 播放页/迷你条/通知栏/锁屏标题即时刷新、进度不跳，与 M59 一致）。
  - 真机实测（iQOO V2352GA，Android 16；M60 装机 `lastUpdateTime=2026-12-27 18:48:37`，vivo 超级守护拦截自动点「授权本次安装」后 Success）：
    - 播放《我不难过》→ 点播放页铅笔「编辑标签」→ 弹窗（`m60_dialog.png`）：**只有「歌名」「歌手」两个输入框**，回填 我不难过 / 孙燕姿；UI 树只有 2 个 `EditText`、无「专辑」文本/输入框 ✅。
    - 键盘弹出后把歌名改为 `TEST_TITLE2`、歌手改为 `TEST_ARTIST2` → 点保存（`m60_after_save.png`）：播放页标题 **TEST_TITLE2** / 歌手 **TEST_ARTIST2**、Toast「标签已保存」、进度继续（54.5s→55.5s、仍 PLAYING）。
    - **专辑未被改动**：保存后 `dumpsys media_session` metadata = `TEST_TITLE2, TEST_ARTIST2, 未完成`；数据库行 `-1|TEST_TITLE2|TEST_ARTIST2|未完成|playCount 7`（原 album=未完成）→ 数据库 SQL 与播放元数据都只改歌名/歌手 ✅。
    - 还原：force-stop 后 `UPDATE media_track SET title='我不难过', artist='孙燕姿' WHERE id=-1`（不碰 album）→ 行恢复 `我不难过|孙燕姿|未完成|8`；重启 App 后播放页打开弹窗仍只有歌名/歌手两字段且回填 我不难过 / 孙燕姿（`m60_restored_dialog.png`）；`media_track`=1185、`playlist`=1、`playlist_song`=18 未变；测试点播使 playCount 6→8（正常播放行为）。最终暂停并返回根页（`m60_phone_final.png`）。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m60-tag-title-artist-only-20261227\`（改前 EditTagsDialog.kt、PlayerScreen.kt、PlayerViewModel.kt、LibraryScreen.kt、LibraryViewModel.kt、MediaRepository.kt、MediaTrackDao.kt、README.md、DESIGN.md）；交付 APK：`XPlayer-debug-20261227-m60.apk`。
- **M61 视频手势/指示条/进度大号时间 + 设置面板重做（循环方式、打开设置自动暂停、点空白仅关面板不穿透）**：
  - 用户需求（附 4 张参考图：黑底大号「12:44」+「[-00:09]」；右侧竖向指示条「66%」+ 灰轨下段蓝色填充 + 底部扬声器图标；旧「⚙ 视频设置 ×」面板被红线划掉、红框示意可多项同行）：「左半屏用于调节亮度,亮度示意显示在右侧,右半屏则是音量,并对称,显示条样式模仿我图中的形式,然后进度的拖动也模仿,然后补充一个视频循环方式进设置项,不选的时候默认结束了之后暂停视频,另外设置项的上方视频设置这个信息显示不需要了,想要退出设置界面就点设置上方的空白处,现在点空白处会穿透到视频播放页面,不合适,点了设置之后整个视频应该自动暂停比较合适然后就是设置项不需要一个占一行,太浪费,多个占一行没什么问题」。
  - 实现：
    - `video/VideoPlayerViewModel.kt`：新增 `enum class VideoLoopMode(val label: String) { OFF("不循环"), ONE("单个循环"), ALL("列表循环") }`；`VideoUiState.loopMode`（默认 OFF）；`_state` 初始化与 `release()` 重置都读 `xplayer_video` 偏好 `loop_mode`；`setLoopMode` / `cycleLoopMode`（OFF→ONE→ALL→OFF）写偏好。`startPolling()` 的 EOF 分支改为按循环方式：OFF=只记 `eofHandledFor`，保持 keep-open 停在最后一帧（`isPlaying=false`、不切下一个）；ONE=`seek 0 absolute+exact` + 取消 pause 从头重播；ALL=下一个（末尾回到 index 0）`loadCurrent()`；EOF 解除时清 `eofHandledFor`。
    - `video/VideoScreen.kt`：
      - 竖滑手势按触点 x 分半屏：`x < width/2` → 亮度（`gesture.brightness - dy/height`，coerce 0.01–1，`setWindowBrightness(context,b)` 写入宿主窗口 `LayoutParams.screenBrightness`，并更新 `brightness`）；否则 → 音量（`gesture.volume - dy/height*130`，coerce 0–130，`viewModel.setVolume`）。拖动时只显示对应指示条，onDragEnd/Cancel 清空；面板打开时 `gesture.side=null`。
      - 新增 `VerticalAdjustIndicator(percent, volume, modifier)`：宽 84dp 深色圆角胶囊（`0x99000000`，圆角 18dp）：顶部百分比 22sp 粗体 → Spacer → Canvas 20×168dp 竖条（9dp 圆角灰轨 `0xFF8A8A8A` + 自底向上蓝色 `0xFF3B9EFF` 填充，最小可见填充）→ 底部 26dp 图标（亮度 `BrightnessMedium` / 音量 `VolumeUp`）。亮度条 `Alignment.CenterEnd + padding(end=44.dp)`，音量条 `Alignment.CenterStart + padding(start=44.dp)`（左右镜像对称）。
      - 亮度：进入页面 `originalWindowBrightness = hostActivity?.window?.attributes?.screenBrightness ?: -1f`；`readInitialBrightness(context)` 窗口亮度在 0.01–1 用它，否则 `Settings.System.SCREEN_BRIGHTNESS/255f`（默认 128→0.50）；`DisposableEffect.onDispose` 退出时还原 `lp.screenBrightness = originalWindowBrightness`。删除旧的 `adjustWindowBrightness` 与叠加小字「音量 x%」。
      - 进度拖动大号预览：状态 `seekPreviewMs: Long?`；`VideoProgressBar` 新增 `onDragPreview: (Long?) -> Unit = {}`（onDragStart/onHorizontalDrag 回调 `fraction*durationMs`，onDragEnd/Cancel 回 null），调用处 `onDragPreview = { seekPreviewMs = it }`；画面横滑 `detectHorizontalDragGestures` 记录 `seekStartMs = state.positionMs`、`seekActive = 面板全关`，拖动中 `seekPreviewMs = (seekStartMs + seconds*1000).coerceIn(0, dur)`（seconds = `seek/width*dur/1000*2`），onDragEnd 仍按 `|seek|>20` 调 `seekBy(seconds.toInt())` 并清预览。叠加层 `seekPreviewMs?.let { Column(Center) { Text(formatBarTime(target), 56sp Bold 白+阴影); Spacer(2dp); Text("[-${formatBarTime(remain)}]", 34sp SemiBold) } }`；去掉旧的 `+Xs` 小字 overlayText（seek 不再显示）。
      - 设置面板：删除顶部「视频设置」标题行与 × 关闭按钮及 `onDismiss` 参数；`VideoSettingsPanel(state, onOpenSpeed, onToggleNightMode, onOpenSubtitles, onCycleLoopMode)`；Surface 底部圆角 20dp 色 `0xF216202B`；`BoxWithConstraints` `wide = maxWidth >= 520.dp`：wide 一行 4 个 `SettingTile`（`Surface(onClick, 圆角 14dp, 0xFF223040, 高 62dp)` + `TileRow(icon,label,active,value,arrow,trailing)`，项：固定倍速（Speed，值 formatFixedSpeed，arrow）、夜间模式（DarkMode，trailing=Switch，整卡切换）、字幕（Subtitles，值「AI 字幕」或「N 行」，arrow）、循环方式（Repeat，值=state.loopMode.label，active=非 OFF，点击 cycleLoopMode））；窄屏 2×2 且 `TileRow(..., stacked = true)`：名称/箭头一行、当前值另起一行（夜间模式窄屏值显示「开/关」）——修复竖屏 ~160dp 卡片「循环方式 + 列表循环」被截断的问题。
      - 遮罩：`val scrimInteraction = remember { MutableInteractionSource() }`；subtitle/speed/settings 三个面板各自先画全屏 `Box(fillMaxSize().background(0x73000000).clickable(interactionSource=scrimInteraction, indication=null){ 对应=false })`，再画面板（面板本体在遮罩之上可点）；点面板上方空白只把对应面板置 false，不再穿透到画面手势。外层 `detectTapGestures` 的 onTap/onDoubleTap/onLongPress 全部加 `if (!showSettingsPanel && !showSpeedPanel && !showSubtitlePanel)` 门控；竖滑/横滑在面板打开时短路（side=null / seekActive=false）。
      - ⚙ 点击：先关 speed/subtitle；若设置已开则关；否则 `if (viewModel.state.value.isPlaying) viewModel.togglePause()` 再 `showSettingsPanel = true`（打开设置自动暂停）。
      - 注释/KDoc 同步更新。
  - 真机实测（iQOO V2352GA，Android 16，1260×2800 / 横屏 2800×1260，density 560；M61 装机 `lastUpdateTime=2026-12-28 19:18:37`，修复窄屏样式后重装 `19:43:48`；vivo 超级守护自动点「授权本次安装」）：
    - 测试数据：`m61_tools/m61_a.mp4`、`m61_b.mp4`（ffmpeg testsrc2 640×360、6s、含 440Hz 音、带大号 A/B 与时间码）push 到 `/sdcard/Movies/`；App 内新建临时视频播放单 `M61Test` 导入两个视频。手机数据库先 `.dump` 快照到 `m61_tools/db_backup.sql`（428158 字节，含用户真实数据）。
    - 设置面板（`m61_settings_open1.png`）：点 ⚙ 打开 → 无「视频设置」标题/×（UI 树无该文本）；4 个 tile 一行：固定倍速 1.0x / 夜间模式（Switch 关）/ 字幕 AI 字幕 / 循环方式 不循环；打开前正在播放，打开后相隔 2 秒截图像素差仅状态栏时钟（画面冻结 00:00:01.800、时间 00:01/00:06）→ 自动暂停 ✅。
    - 点面板上方空白 (1400,300)（`m61_after_blank1.png`）：面板关闭、控制栏仍在（播放键 ▶、时间 00:01/00:06）、之后 2 秒画面无变化 → 只关面板不穿透且仍暂停 ✅。面板打开时在空白横滑（`m61_scrim_drag.png`）→ 面板仍开、进度不变；再点空白关闭（`m61_after_scrim_drag_close.png`）。
    - 循环方式（`m61_loop_1..3.png`）：点 tile 三次 → 不循环(OFF) → 单个循环(ONE) → 列表循环(ALL) → 不循环(OFF)；`shared_prefs/xplayer_video.xml` 的 `loop_mode` 同步为 ONE/ALL/OFF ✅。
    - 不循环（默认，`m61_eof_off_1.png`）：播完停在结尾 —— 播放键变 ▶、时间 `00:05/00:06`、画面冻结在 `00:00:05.967`（相隔 2 秒两截图视频区域像素差 None）、标题仍 `m61_a` 未切到 `m61_b` ✅。
    - 单个循环（`m61_one_s2.png` 00:00:04.300 播放中 → `m61_one_s3.png` 回到 00:00:00.000 → `m61_one_s4.png` 00:00:01.833 播放键 ⏸）：到结尾自动从头重播当前视频、保持播放 ✅。
    - 列表循环（`m61_all_1..12.png`，拼图 `m61_all_sheet.png`）：m61_b → 结尾切 m61_a（00:00 起播）→ 结尾切 m61_b → 结尾再回 m61_a，连续循环；切下一视频时约 ≤0.5s 的一帧内标题已更新但时间/播放键仍是旧值（下一次 500ms 轮询即恢复），整体正常 ✅。
    - 亮度手势（左半屏）：按住上滑（`m61_bright_hold.png`）→ 屏幕**右侧**出现竖向指示条：顶部「69%」、灰轨下段蓝色约 69% 填充、底部太阳图标；松手消失（`m61_bright_after.png`）。`dumpsys window windows` 中 app 窗口 `mAttrs ... sbrt=0.6887956`。继续下滑到最低（`m61_bright_low_hold.png`）→ `sbrt=0.012605175`、`dumpsys display` 的 `Display Brightness=0.0044872845`；再上滑到 100%（`m61_bright_max_hold.png`，满格蓝条「100%」）→ `sbrt=1.0`、`Display Brightness=0.3892295`；随后 58.6% → 0.2340。确认窗口亮度覆盖确实驱动屏幕亮度（vivo 的 Display Brightness 与 sbrt 约 0.4 倍映射；基线 0.278 对应 sbrt≈0.69，所以 100% 比基线亮约 1.4 倍）。临时关/开自动亮度做过对照（已恢复 `screen_brightness_mode=1`；`settings get system screen_brightness` 始终 70，未改系统设置）。
    - 音量手势（右半屏）：按住下滑（`m61_vol_down_hold.png`）→ 屏幕**左侧**镜像位置出现同款指示条：顶部「41%」、蓝条约 41%、底部扬声器图标；上滑到 100%（`m61_vol_up_hold_crop.png`）→ 满格「100%」；松手消失（`m61_vol_down_after.png` 与无指示条截图左侧区域像素差 None）✅。左右条像素范围镜像（亮条 x≈2352–2582，音条 x≈196–448，同宽同高、距两侧边相同 44dp）。注：音量条在左侧会覆盖左上角标题/返回（对称摆位所致，松手即消失）；松手后音量值保留在 `VideoUiState.volume`（下一次手势以当前值为起点）。
    - 画面横滑拖动（`m61_seek_hold.png`）：从 x=1200 拖到 2000（+800px）按住 → 画面中央大号白字「00:03」+ 下一行「[-00:02]」；松手（`m61_seek_after.png`）→ 时间文本由 `00:00/00:06` 变为 `00:03/00:06`（实际 seek 生效）✅。
    - 底部进度条拖动（`m61_pbar_hold.png`）：按住从左拖到 x=2000 → 画面中央「00:05」+「[-00:00]」、滑块跟随到接近末尾；松手（`m61_pbar_after.png`）→ `00:05/00:06` ✅。
    - 竖屏 2×2（修复后）：暂停后点旋转按钮切竖屏（`m61_re_portrait.png` 1260×2800）；点 ⚙（`m61_n_settings.png`）→ 2×2 卡片，每个卡片两行：图标+名称 / 当前值（固定倍速 1.0x、夜间模式 关、字幕 AI 字幕、循环方式 列表循环），无截断；点「循环方式」卡片（`m61_n_after_loop_tap.png`）→ 值变「不循环」，`loop_mode` 变 OFF ✅。注：旋转按钮中心 (2702,1169) 落在 vivo 右缘手势区内点不动，点按钮靠左 (2640,1160) 正常 —— 与 M61 改动无关的既有按钮/系统边缘行为。另：列表循环处于播放中时切到下一个视频会按既有设计「切到下一个视频恢复自动横竖屏」转回横屏。
    - 退出视频页：返回播放单详情（`m61_n_back_detail.png` 1260×2800）；`dumpsys window windows | grep sbrt` 为空（窗口亮度已还原 `-1`，`Display Brightness` 交回系统自动亮度）✅。
    - 清理/还原（`m61_tools/cleanup.sh`、`verify_final.sh`）：force-stop → 删除 `databases/xplayer.db*` 并从 `db_backup.sql` 重新导入 → `media_track=1198`、`playlist=2`、`playlist_song=49`、`select id,name,type from playlist` = `1|华语|0`、`2|电吉他|1`、`pragma integrity_check`=ok；删除 `shared_prefs/xplayer_video.xml`（shared_prefs 目录回到空）与 `/sdcard/Movies/m61_a.mp4`、`m61_b.mp4`（Movies 只剩 `.thumbnails` 与 `QQ`，缩略图目录无 2026-12-28 新增）；`files/covers/` 6 个封面与 `covers_before.txt` diff 一致；MediaStore 查询 `_data LIKE '%m61%'` = No result found；重启 App：视频页仅「电吉他 31 个视频」（无 M61Test）、音乐页「华语 18 首歌曲」，无 FATAL 日志 ✅。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m61-video-gesture-settings-20261228\`（改前 VideoScreen.kt、VideoPlayerViewModel.kt、README.md、DESIGN.md）；交付 APK：`XPlayer-debug-20261228-m61.apk`。
- **M62 视频控制栏抽出设置项（月亮/字幕/倍速/循环图标）+ 音量与亮度跟系统同步 + 随机循环 + 倍速右侧抽屉**：
  - 用户需求（附参考图：①视频页左上角音量指示条 123% 压住标题「爱如潮水(电)」，红字「重叠了，音量和亮度都可以设置小一点，其次是音量显示超过100疑似bug」；②控制栏布局草图：右下角竖排「月亮icon」「循环方式icon」，底栏「留空的设置icon 字幕icon 倍速 横竖屏切换」；③Bilibili 倍速抽屉截图：右侧滑出竖列 3.0X/2.0X/1.5X/1.25X/1.0X/0.75X 选中高亮；④Bilibili 底栏局部「字幕 选集 1.25X 1080P」）：「首先就是需要你把视频中设置的音量和亮度和系统音量亮度同步一下,其次循环这里缺少了一个随机循环,设置项感觉都可以抽出来,按图中的布局来,倍速点击之后要从右边拉出一个抽屉,选择后收回或点击左侧空白处收回,并且具体倍速会显示在倍速icon的位置,至于月亮图标则是简单的蓝光填充的情况下就是开启了夜间模式,字幕和月亮图标同理,循环方式的话也可以通过icon的切换表示各种不同的循环状态」。
  - 实现：
    - `app/src/main/AndroidManifest.xml`：新增 `android.permission.WRITE_SETTINGS`（亮度手势写系统亮度需要；普通安装需在系统设置中允许「修改系统设置」）。
    - `video/VideoPlayerViewModel.kt`：`VideoLoopMode` 新增 `RANDOM("随机循环")`；`cycleLoopMode()` 顺序改为 OFF→ONE→ALL→RANDOM→OFF；EOF 分支新增 `RANDOM`：播完随机选一个 **不是当前** 的 index（`while (nextIdx == index) nextIdx = Random.nextInt(queue.size)`）并 `loadCurrent()`；`queue.size <= 1` 时 `seek 0 + pause=false` 重播自己。移除 `VideoUiState.volume`、`setVolume()`、`adjustVolume()`（音量改走系统 `STREAM_MUSIC`）；`ensureMpv()` 里 `setPropertyDouble("volume", 100.0)` 固定 mpv 自身音量，实际响度由系统媒体音量控制。
    - `video/VideoScreen.kt`：
      - **音量**：`AudioManager` 的 `STREAM_MUSIC`；竖滑 onDragStart 读 `getStreamVolume/getStreamMaxVolume` 作为起点，拖动中 `setStreamVolume(step, 0)`，指示条 = `step*100/max`（最高 100%，不再 >100%）；与系统音量条/音量键同一音源。
      - **亮度**：移除 M61 的窗口亮度（`window.attributes.screenBrightness`）与退出还原逻辑；改为写系统亮度 `Settings.System.SCREEN_BRIGHTNESS`（0–255）：onDragStart 读 `readSystemBrightness()`（系统当前值）起步，拖动中每变化 1 级写一次（`lastWrittenBrightness` 去重）；`writeSystemBrightness()` 若 `SCREEN_BRIGHTNESS_MODE` 为自动先切 `SCREEN_BRIGHTNESS_MODE_MANUAL` 再写亮度（实测自动亮度下 `mAppliedAutoBrightness=true` 时仅写 SCREEN_BRIGHTNESS 实际显示亮度不变，切手动后即时生效：adb 对照 mode=0 下 31→0.0338、150→0.2490、60→0.0484）；首次切换自动→手动 Toast「已切换为手动亮度（自动亮度已关闭）」。未授权 `Settings.System.canWrite` 时拖动只弹 `AlertDialog` 引导去 `ACTION_MANAGE_WRITE_SETTINGS`（`showBrightnessPermDialog`）。退出视频页不再还原亮度（系统亮度保持，即与系统同步）。
      - **指示条缩小/避标题**：`VerticalAdjustIndicator` 宽 84→**64dp**、圆角 18→16dp、百分比 22→**16sp**、Canvas 20×168→**16×112dp**（条宽 9→7dp）、图标 26→**20dp**、上下间距 10→6dp；位置 `CenterEnd/CenterStart + padding(start/end=64.dp, top=24.dp)`（整体下移约 12dp；左右各内收 64dp、保持镜像对称，避开右下角新增的月亮/循环图标列 —— 首版用 16dp 时真机发现右侧亮度条与月亮/循环图标重叠，已改 64dp 并复测 `m62c_bright_up_hold.png`）。实测竖屏/横屏下顶部标题区不再被音量条遮挡。
      - **控制栏重排**：删除 ⚙「视频设置」面板（`VideoSettingsPanel/SettingTile/TileRow`）与旧底部倍速面板（`FixedSpeedPanel`）；`showSettingsPanel` 状态及手势门控全部去掉（改为 `showSpeedPanel || showSubtitlePanel`）。`controlsVisible` 时：中间 `Box(weight 1f)` 右下角 `Column(BottomEnd, padding end=10.dp, bottom=6.dp)` 竖排两个 44dp `IconButton`：月亮（`DarkMode`，`tint = if (state.nightMode) VideoAccent else White`，contentDescription `夜间模式：开/关`，点击 `toggleNightMode()`）、循环方式（`loopModeIcon(state.loopMode)`：OFF/ALL=`Repeat`、ONE=`RepeatOne`、RANDOM=`Shuffle`；OFF 白色、其余浅蓝；desc `循环方式：${label}`；点击 `cycleLoopMode()`）。底部 `Row`：播放/暂停(42dp) + `VideoProgressBar(weight 1f)` + 时间文字 + **⚙ 留空占位**（`IconButton(onClick = {})`，desc「设置（留空占位）」）+ **字幕 icon**（`Subtitles`，`tint = if (state.subtitleVisible) VideoAccent else White`，desc `字幕：开/关`，点击 `showSpeedPanel=false; showSubtitlePanel=true`）+ **倍速文字**（`Box` 显示 `formatFixedSpeed(state.speed)`，`!=1.0` 时浅蓝；点击打开抽屉 `showSpeedPanel = true`）+ **横竖屏旋转**（40dp，整行右内边距 8dp）。底栏按钮由 48dp 收紧为 40/42dp 以适配竖屏宽度。
      - **倍速抽屉**：`AnimatedVisibility(visible = showSpeedPanel, enter = slideInHorizontally { it } + fadeIn(), exit = slideOutHorizontally { it } + fadeOut(), modifier = Modifier.align(Alignment.CenterEnd))` + `SpeedDrawer(current, landscape, onPick)`：`Surface` 深色 `0xF2141B23`、宽横屏 270dp / 竖屏 236dp、满高；竖排 8 个 `Surface(onClick)`（0.5x–4.0x），当前倍速浅蓝底深字高亮、其余半透明白 18% 底浅字；横屏项高 33dp/间距 2dp、竖屏 52dp/间距 8dp；`onPick` 调 `viewModel.setSpeed` 后 `showSpeedPanel = false`（收回）。打开时 `if (showSpeedPanel) Box(fillMaxSize().background(0x73000000).clickable(scrim){ showSpeedPanel=false })` 点击左侧空白收回；返回键由 `BackHandler(anyPanelOpen)` 关闭；打开抽屉不暂停视频；手势（单击/双击/长按/竖滑/横滑）在 `showSpeedPanel || showSubtitlePanel` 时全部让位。
      - 顶部 KDoc 同步更新（M62 说明）。
  - 真机实测（iQOO V2352GA，Android 16，1260×2800 / 横屏 2800×1260，density 560；测试使用临时播放单 `M62Test` 导入 ffmpeg 生成的 6 秒测试视频 m62_a/b/c，测试前 DB `.dump` 快照 `m62_tools/db_backup.sql` 428158 字节、用户视频偏好基线 `m62_tools/video_prefs_before.xml`（night_mode=false、loop_mode=OFF））：
    - **安装**：M62 首次装机 `lastUpdateTime=2026-12-29 01:38:15`；后续两次重装：`11:56:14`（含亮度自动→手动修正；vivo 超级守护 → 点授权链接 (640,1185) → BiometricPrompt 指纹验证，用户按指纹后 Success）与 `12:10:45`（含指示条内收 64dp 修复；点授权链接后直接 Success，无需再次指纹）。`WRITE_SETTINGS` 通过 `cmd appops set io.github.xyxio.xplayer.debug WRITE_SETTINGS allow` 与 `cmd appops set --uid io.github.xyxio.xplayer.debug WRITE_SETTINGS allow` 授权成功（uid 级与包级都设置，否则撤销不彻底；vivo 设置页「修改系统设置 → 允许修改系统设置」开关同样可授权，已实测）。
    - **控制栏布局**（`m62_video1.png`，横屏）：右下角竖排 `夜间模式：关` (desc bounds [2643,795][2734,886])、`循环方式：不循环` ([2643,956][2734,1047])；底栏 `播放/暂停` [33,1125][145,1237]、`时间 00:02/00:06`、`设置（留空占位）` [2219,1138][2303,1222]、`字幕：关` [2359,1138][2443,1222]、倍速文字 `1.0x` [2502,1145][2602,1215]、`切换为竖屏` [2660,1138][2744,1222] —— 与参考图布局一致 ✅。
    - **夜间模式**（`m62_night_on.png`）：点月亮 → `night_mode=true`、desc `夜间模式：开`、图标区域出现浅蓝像素 (124,196,255)=#7CC4FF、视频区域平均亮度 147.4→80.9（暗色遮罩生效）；再点恢复 `night_mode=false`、desc 回 `夜间模式：关` ✅。
    - **留空 ⚙**：点击后 UI 树无新面板、前后截图像素差 None（无任何反应/无波纹）✅。
    - **字幕 icon**：点按打开底部字幕面板（`m62_subtitle_panel.png`，含「AI 识别字幕」等），点面板上方空白 (1400,300) 只关闭面板（时间文本仍在、控制栏未被穿透切换）；静态验证：`字幕：关` 为白色（无缓存字幕的测试视频）✅（蓝光=开启逻辑与夜间模式同款 `subtitleVisible`，未单独用有字幕视频验证蓝态）。
    - **倍速抽屉**（`m62_speed_open.png`）：点 `1.0x` → 右侧滑出 270dp 深色抽屉（左侧 (0,0)-(1855,1260) 为遮罩），竖列 8 档 0.5x/1.0x/1.5x/2.0x/2.5x/3.0x/3.5x/4.0x，当前 1.0x 浅蓝高亮；视频仍在播放（⏸、时间前进）✅。选 1.5x（`m62_speed_15.png`，tap (2328,490)）→ 抽屉收回、`fixed_speed=1.5`、底栏倍速文字变 `1.5x`；随后点播放从 0 起播，4.5 秒后截图（`m62_speed15_now.png`）播放键与暂停态像素一致（已停在结尾 00:05/00:06，说明 6s 视频约 4s 播完，1.5x 实际生效）✅。点左侧空白 (900,600) → 抽屉关闭、倍速仍 1.5；按返回键 → 抽屉关闭且仍在视频页；再打开选 1.0x → `fixed_speed=1.0` 并收回 ✅。
    - **循环方式**（`m62_loop_icons_sheet.png`）：点循环 icon 4 次：pref `ONE → ALL → RANDOM → OFF`；图标依次 白 Repeat → 蓝 RepeatOne → 蓝 Repeat → 蓝 Shuffle → 白 Repeat ✅。
    - **随机循环**（`m62_rand_sheet_1..4.png` 连续采样）：RANDOM 下播完自动切到「非当前」的随机视频，观察到的标题序列（连续段）：`a → c → b → a → c → b`、之后 `c → a → c → a → b → a`、`a → b → a`，既有 `a→c`、`c→b`、`b→a`，也有 `a→b`、`c→a` —— 非固定顺序，随机生效 ✅（切换瞬间同样有 ≤0.5s 的一帧「标题已变、时间/播放键为旧值」过渡）。
    - **单个循环/列表循环回归**（`m62_one_sheet.png` / `m62_all_sheet.png`）：ONE：`m62_b` 00:04→00:05→00:00→00:02→00:03→00:05→00:00→00:01，标题始终 `m62_b` 自动重播 ✅；ALL：`m62_b`→EOF 自动切 `m62_c` 00:00→播放→EOF 切 `m62_a` 00:00 ✅。
    - **音量手势与系统同步**（`m62_vol_up_hold.png` / `m62_vol_down_hold.png` / `m62_vol_max_hold.png`）：右半屏上滑：系统 `STREAM_MUSIC` 6→13（`dumpsys audio`），下滑 13→7，大幅上滑→15/15（上限 100%）；指示条在屏幕左侧、宽 64dp、显示 `87%`、竖条/图标更小、顶部位于标题下方（不再压住 `m62_c` 标题）✅。手机当前连蓝牙耳机（bt_a2dp），音量步进与系统一致。最终版复测（12:10:45 构建）：`STREAM_MUSIC` 4→7/15，`m62c_vol_up_hold.png` 显示 47% 在左侧、窄条更小、不压标题、与右侧亮度条镜像对称 ✅（重连后系统音量被用户调为 4/15，测试后已用播放中音量键恢复 0→4）。
    - **亮度手势（首版问题 + 修正版实测）**：首版（01:38 构建）左半屏上滑/下滑确实写入系统 `screen_brightness`（71→187→31）✅，但手机处于自动亮度时 `mAppliedAutoBrightness=true`，`Display Brightness` 不跟随（0.064963244 不变）—— 发现 **自动亮度模式下仅写 SCREEN_BRIGHTNESS 不改变实际显示亮度**；adb 对照：`settings put system screen_brightness_mode 0` 后写 150/60/31 → Display Brightness 0.2490/0.0484/0.0338 即时生效。修正版增加「自动→先切手动再写亮度 + Toast 提示」；**最终版（12:10:45 装机）复测**：进入视频页时 `setting=71, mode=1(自动), Display Brightness=0.06765972`；左半屏上滑（按住）→ `setting=187, mode=0(手动), Display Brightness=0.3269982`（真实变亮、`win_sbrt=[]` 无窗口亮度）；松手后保持 187/0/0.327；另一次测试 78→194→Display 0.3534、194→58→0.0481、58→154→0.2553；**退出视频页后仍为 154 / mode 0 / Display 0.2553**（`m62b_back_detail.png`，不再还原亮度，即与系统亮度同步）✅。注：首次自动→手动时会 Toast「已切换为手动亮度（自动亮度已关闭）」（adb motionevent 单步较慢，截图时 Toast 已消失，未截到画面；逻辑在首次写入分支）。
    - **后续复测（最终版 12:10:45 装机，手机 11:54 重连后完成）**：① 亮度手势（自动→手动、Display Brightness 跟随、退出后保持）✅（见上）；② 权限弹窗：撤销 WRITE_SETTINGS（uid+package 均 default）后、在视频页左半屏滑动 → 弹出「需要『修改系统设置』权限」对话框（`m62b_perm_dialog.png`），系统亮度不变（126/0 不变）；点「去授权」→ 打开 vivo 设置「修改系统设置」XPlayer 专属页（`m62b_p4_after_grant.png`，含「允许修改系统设置」开关）；打开开关后 appops=allow，返回视频页后亮度手势恢复生效 ✅（此前一次误判「去授权无效」是因为当时 App 实际落在 M62Test 详情页、并未在视频页触发弹窗；在视频页复测正常）；③ 竖屏新底栏/倍速抽屉（`m62b_portrait_video.png` / `m62b_portrait_drawer.png`）：底栏 7 项在 360dp 宽度下排下（播放/进度条/时间/⚙/字幕/1.0x/旋转），右下角竖排月亮/循环；进度条约 51dp 较短但仍可点按/拖动（另可横滑画面调进度）；倍速抽屉宽 236dp、8 档竖排、1.0x 高亮、点左侧空白收回 ✅；④ 指示条与右下角图标重叠修复：内收 64dp 后 `m62c_bright_up_hold.png`（亮度 73% 右侧、与月亮/循环分离）、`m62c_vol_up_hold.png`（音量 47% 左侧、不压标题）✅。
  - 清理/还原结果（2026-12-29 12:14 执行 `m62_tools/cleanup.sh`，**定向清理**而非整库覆盖，不会误伤用户 01:24 之后的新数据）：force-stop → 删除 `M62Test` 的 playlist_song 与 playlist 行、`kind=2 and title in ('m62_a','m62_b','m62_c')` 的 media_track 行（含扫描补入的 1000104344–1000104346，共 6 行）→ `media_track=1198`、`playlist=2`、`playlist_song=49`、`select id,name,type from playlist`=`1|华语|0`、`2|电吉他|1`、`integrity_check`=ok；删除 `/sdcard/Movies/m62_a.mp4 m62_b.mp4 m62_c.mp4` 与 `/data/local/tmp/m62.apk`（Movies 仅 `.thumbnails`、`QQ`；MediaStore `_data LIKE '%m62_%'` = No result found）；`shared_prefs/xplayer_video.xml` 写回基线（night_mode=false、loop_mode=OFF、无 fixed_speed）；`files/covers/` 6 个与 `covers_before.txt` 一致；系统状态恢复：媒体音量 **4/15**（用户重连时基线；测试 4→7 后播放中用音量键调回 0→4）、自动亮度 `mode=1`（测试中切手动后已恢复，自动值 setting=71、adj=-0.44388694）、`WRITE_SETTINGS` appop 保持 allow（亮度功能所需）；重启 App：视频页仅「电吉他 31 个视频」（无 M62Test）、音乐页「华语 18 首歌曲」、无 FATAL 日志（`m62_phone_final.png`）。
  - 交付/备份：`m62_tools/cleanup.sh`（定向清理+验证）、`m62_tools/db_backup.sql`（01:24 快照）、`m62_tools/video_prefs_before.xml`（用户偏好基线）、`m62_tools/install2.sh`；备份目录 `C:\Users\ADXYX\.dsh\备份\通用\xplayer-m62-video-controls-sync-20261229\`（改前 VideoScreen.kt、VideoPlayerViewModel.kt、AndroidManifest.xml、README.md、DESIGN.md）；交付 APK：`XPlayer-debug-20261229-m62.apk`（最终版：含亮度自动→手动修正、指示条内收 64dp 修复；手机已安装，`lastUpdateTime=2026-12-29 12:10:45`）。
- **M63 视频播放单详情的视频行加序号**：
  - 用户需求：「播放单里的视频要加序号」。
  - 现状：`LibraryScreen.kt` 的 `TrackRow` 已支持 `index: Int?`（非空时在标题左侧显示序号，多选模式被 Checkbox 替代）；音乐歌单详情调用时传了 `index = i + 1`（第 1320 行），但视频播放单详情 `VideoPlaylistDetailTab` 的非多选 `TrackRow` 调用没有传 `index`；README 旧说明也写着「视频列表不加序号」。
  - 实现：`ui/library/LibraryScreen.kt` 的 `VideoPlaylistDetailTab` 非多选分支 `ReorderItem(reorder, i) { TrackRow(...) }` 增加 `index = i + 1`（一行改动 + 注释）；序号取重排后的显示位置 `i`，因此长按拖动排序后序号随位置自然刷新，移出视频后也自动重排；多选模式分支不传 index（行首仍为 Checkbox，与歌单详情一致）；视频「最近播放」`RecentVideosTab` 不传 index（不是播放单，按需求仅播放单加序号）。行布局/行高（76dp）/行尾 ⋮ 与 ≡ 均未改动；序号沿用 `TrackRow` 既有样式（`titleMedium`、`onSurfaceVariant`、`textAlign = End`、`widthIn(min = 26.dp)` + `Spacer(10.dp)`），与音乐歌单序号一致。
  - 真机实测（iQOO V2352GA，Android 16，1260×2800；M63 装机 `lastUpdateTime=2026-12-29 12:30:39`，vivo 超级守护 → 点授权链接 → BiometricPrompt 指纹验证后 Success；本次只打开「电吉他」播放单（31 个视频）查看，未修改任何数据，测试后 DB 仍 `media_track=1198`、`playlist=2`、`playlist_song=49`）：
    - 播放单详情顶部（`m63_playlist_top.png`）：每行视频标题左侧显示序号 `1`、`2`、`3` … `10`，与标题/时长/行尾 ⋮ ≡ 对齐正常（UI dump 中数字节点 `1` [28,599][119,683]、`2` [28,825][119,909] … 每个视频行前均有纯数字序号节点）。
    - 滚到底部（`m63_playlist_bottom.png`）：显示 `24` … `31`，最后一行序号 `31` 对应「Duvet(电)」0:46 —— 31 个视频序号连续 1–31 完整 ✅。
    - 多选模式仍显示 Checkbox（沿用 `TrackRow` 的 `selectionMode` 分支，未改）；拖动排序后序号随位置刷新（序号取 `reorder.displayIds` 的位置 i，与音乐歌单同一机制，未单独真机拖动验证以免改动用户「电吉他」播放单顺序）。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m63-video-playlist-index-20261229\`（改前 LibraryScreen.kt、README.md、DESIGN.md）；交付 APK：`XPlayer-debug-20261229-m63.apk`。
- **M64 视频播放进度记录 + 续播 + 最近播放进度显示（含扫描同步保留播放记录的修复）**：
  - 用户需求：「现在的播放记录只记了播放过哪个视频,但是并没有记录这个视频的播放具体播放到哪了」。
  - 现状/根因：`media_track.lastPositionMs` 列与 `MediaTrackDao.savePosition()` / `MediaRepository.savePosition()` 已存在但**全项目无调用点**；`MainActivity.onPlay` 仅 `libraryVm.markVideoPlayed(id)` → `bumpPlayCount`（`playCount+1, lastPlayedAt=now`）→ `videoVm.play(tracks,index)`，起播总是从 0 开始，「最近播放」仅按 `lastPlayedAt>0` 列出视频。**另发现既有 bug**：`MediaTrackDao.sync()` 用 `upsertAll`（`OnConflictStrategy.REPLACE`）写入扫描结果，扫描构造的 `MediaTrack` 用户字段全为默认 0，导致**每次启动扫描都会把已有扫描行的 `playCount/lastPlayedAt/lastPositionMs/isFavorite` 清零**——真机复现：测试前「最近播放」原有记录「爱我还是他（电）」`playCount=3, lastPlayedAt=1798532012495`，装包重启（触发 `repo.scan()`）后变成 0/0，「最近播放」只剩 1 条。不修它 M64 保存的位置也会在下次扫描被清掉。
  - 实现：
    - `video/VideoPlayerViewModel.kt`：
      - 构造签名加 `repo: MediaRepository? = null`（`MainActivity` 传 `repo`）；`VideoUiState` 加 `resumeNoticeMs: Long? = null`（续播提示，UI Toast 后 `clearResumeNotice()` 清空）；新增 `@Volatile pendingResumeMs`、`currentLoadPath`、`lastSaveAtMs`、`lastSavedPosMs`。
      - **续播**：`loadCurrent()` 里 `pendingResumeMs = computeResumeMs(track).takeIf { it > 0 }`，并重置节流/清 `resumeNoticeMs`；`computeResumeMs`：`saved = track.lastPositionMs`，`saved < RESUME_MIN_MS(1000)` 或 `saved >= dur - RESUME_TAIL_GUARD_MS(2000)`（已看完/近结尾）→ 0（从头），否则返回 saved。轮询里先判断新文件已加载（`mpv` 的 `"path"` 属性 == `currentLoadPath`，读不到 path 时不阻塞；`dur>0 && !eof`），然后 `seek` 到 `resume.coerceIn(0, dur-300)` 一次、清 `pendingResumeMs`、`positionMs=target`、`resumeNoticeMs=target`，记日志 `resume seek to <ms>`。`loadfile` 前记录 `currentLoadPath = path`（`attachSurface` 的 `pendingPath` 分支同样同步）。
      - **保存**：轮询里当已加载、`!eof && pos>0`：播放中按 `SAVE_INTERVAL_MS(1500)` 节流（首帧 pos>0 立即保存一次，之后约每 1.5s 一次）调用 `savePositionAsync(trackId, pos)`；暂停时位置有变化也立即保存；EOF 分支（`index != eofHandledFor`，每个视频每次播完只一次）把该视频保存为 `dur`（看完＝时长）。`release()` 在关闭 mpv 前优先读 mpv 实时 `time-pos`/`duration` 与 `state.positionMs` 取大者保存（`>= dur-300` 记为 `dur`），然后才 cancel/close。`savePositionAsync` 用 `CoroutineScope(Dispatchers.IO).launch { runCatching { repo.savePosition(id, ms) } }`。
      - 常量：`RESUME_MIN_MS=1000L`、`RESUME_TAIL_GUARD_MS=2000L`、`SAVE_INTERVAL_MS=1500L`（在 companion 中，前两个 public 供列表显示「已看完」复用）。
    - `video/VideoScreen.kt`：新增 `LaunchedEffect(state.resumeNoticeMs) { state.resumeNoticeMs?.let { ms -> Toast.makeText(context, "已从上次位置 ${formatBarTime(ms)} 继续播放", LENGTH_SHORT).show(); viewModel.clearResumeNotice() } }`。
    - `ui/library/LibraryScreen.kt`（`RecentVideosTab`）：每行 `TrackRow(trailing = { ... })` 增加进度徽标 —— `watched = saved.coerceAtMost(dur)`；`finished = dur>0 && watched >= dur - RESUME_TAIL_GUARD_MS`；当 `dur>0 && saved>0 && (finished || watched >= RESUME_MIN_MS)` 时显示「已看完」（`onSurfaceVariant`）或「看到 ${formatDuration(watched)}」（`primary`）；旧记录（lastPositionMs=0）不显示；import `VideoPlayerViewModel`。
    - `data/db/MediaTrackDao.kt`：新增 `@Query("SELECT * FROM media_track WHERE uploaded = 0") suspend fun allScanned()`；`sync()` 改为：`tracks` 空则 `deleteAllScanned()`；否则先 `allScanned().associateBy { it.id }`，对每个新扫描行若已有同 id 行则 `copy(playCount=e.playCount, lastPlayedAt=e.lastPlayedAt, isFavorite=e.isFavorite, lastPositionMs=e.lastPositionMs, uploaded=e.uploaded||t.uploaded, lyricPath=e.lyricPath?:t.lyricPath, coverPath=e.coverPath?:t.coverPath, sortOrder=e.sortOrder, contentUri=e.contentUri?:t.contentUri)`，再 `upsertAll(merged)` + `deleteMissing(...)`（M64 修复扫描清零）。
  - 真机实测（iQOO V2352GA，Android 16；测试对象：用户「电吉他」播放单里的真实视频「爱如潮水(电)」42.027s；首版装机 `16:20:54`，含扫描修复的最终版装机 `16:27:04`；测试前记录行 `1000070726|爱如潮水(电)|duration=42027|playCount=0|lastPlayedAt=0|lastPositionMs=0`，原有最近播放 `1000072210|爱我还是他（电）|playCount=3|lastPlayedAt=1798532012495|lastPositionMs=0`，全库快照 `m64_tools/db_backup.sql` 428158 字节）：
    - **周期保存 + 退出保存**：进入播放单点「爱如潮水(电)」播放约 5.6s：库中 `lastPositionMs=4400`（定时落库）、`playCount=1`、`lastPlayedAt=1798532597649`；按返回退出后 `lastPositionMs=5620`（release 读实时位置）✅。
    - **最近播放显示进度**：打开「最近播放」→ 行右侧出现「看到 0:05」（`m64_recent2.png`；UI 树 `看到 0:05` [1049,606][1246,662]，标题 `爱如潮水(电)`、时长 0:42）✅。
    - **扫描清零 bug 复现与修复**：首版装机后 `am start` 触发 `repo.scan()`，库中「爱我还是他（电）」从 `playCount=3,lastPlayedAt=1798532012495` 变成 `0,0`（`最近播放` 只剩 1 条）→ 复现根因；装载 DAO 合并修复的最终版（16:27:04）后启动扫描，「爱如潮水(电)」的 `playCount=1,lastPlayedAt=1798532597649,lastPositionMs=5620` 全部保留，且「最近播放」仍显示「看到 0:05」✅。
    - **续播**：在「最近播放」点「爱如潮水(电)」→ 0.9s 截图见 Toast「已从上次位置 00:05 继续播放」（`m64_resume_toast.png`，底部时间 00:05/00:42）；约 2s 后 UI 时间 `00:10/00:42`，库 `lastPositionMs=10200`、`playCount=2` ✅（不是从 0 开始）。
    - **看到结尾 → 已看完**：播放中点进度条（x=1751）跳到 `00:38/00:42`；注：不循环播完停在结尾时 mpv `pause=true`，此时 seek 会停在 00:38 且库被暂停保存为 `38267` → 最近播放显示「看到 0:38」（`m64_recent_finished.png`，既有暂停 seek 行为）；再从最近播放点入续播（从 00:38 开始）→ 播到结尾 EOF → 库 `lastPositionMs=42026`（≈时长 42027，EOF 分支保存 dur）→ 返回最近播放显示 **「已看完」**（UI 树 `已看完` [2655,606][2786,662]，`m64_recent_finished2.png`）✅。
    - **已看完后再打开从头播**：在最近播放再点「爱如潮水(电)」→ 1.5s 后时间 `00:03/00:42`（从头，未续播 38/40s）✅。
    - **还原测试数据**：`am force-stop` 后定向 SQL：`UPDATE media_track SET playCount=0,lastPlayedAt=0,lastPositionMs=0 WHERE id=1000070726`；`UPDATE media_track SET playCount=3,lastPlayedAt=1798532012495,lastPositionMs=0 WHERE id=1000072210` → 行恢复基线；`media_track=1198`、`playlist=2`、`playlist_song=49`、`lastPositionMs>0` 行数=0、`integrity_check=ok`；`files/covers/` 6 个；`shared_prefs/xplayer_video.xml` 仍 night=false/loop=OFF；重启 App（扫描）后两行仍为还原值；「最近播放」恢复为 1 条「爱我还是他（电）」2:11（无进度徽标，`m64_recent_final.png`）；无 FATAL 日志 ✅。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m64-video-resume-position-20261229\`（改前 VideoPlayerViewModel.kt、VideoScreen.kt、MainActivity.kt、LibraryScreen.kt、MediaTrackDao.kt、README.md、DESIGN.md）；交付 APK：`XPlayer-debug-20261229-m64.apk`（手机已安装 16:27:04 最终版）。
  - 备注：音乐仍不保存进度（仅视频，按 M64 需求）；`lastPositionMs` 列原已存在，无数据库版本迁移。
- **M65 播放历史（最近播放）加视频序号 + 上次播放进度条**：
  - 用户需求：「那播放历史里面没有显示上次播放到哪(用进度条表示吧),而且还没有视频序号」。
  - 背景：M64 在最近播放行右侧用文字显示「看到 0:05 / 已看完」，但用户希望用**进度条**表示上次播放位置；且 M63 的序号只加在播放单详情，「最近播放」列表仍无序号（用户手机当前唯一一条历史记录还是 M64 之前的旧数据 `lastPositionMs=0`，所以文字徽标也不显示）。
  - 实现（`ui/library/LibraryScreen.kt`）：
    - `TrackRow` 新增参数 `progressFraction: Float? = null`（默认 null，播放单/歌单/音乐行不传 → 行为不变）：在标题列（标题 + 副信息）之后画进度条 —— `Spacer(6.dp)` + 外层 `Box(fillMaxWidth().height(5.dp).clip(RoundedCornerShape(2.5.dp)).background(onSurfaceVariant.copy(alpha=0.22f)))` 作灰色底轨；`frac > 0f` 时内层 `Box(fillMaxWidth(frac).fillMaxHeight().clip(same).background(primary))` 作浅蓝填充（0f 只显示空轨，1f 满条）。
    - `RecentVideosTab` 的 `TrackRow` 增加：`index = i + 1`（按当前最近播放列表顺序 1、2、3…，与播放单详情同款序号样式）；`progressFraction = if (dur > 0) (saved.coerceIn(0L, dur).toFloat() / dur.toFloat()) else null`（`saved = video.lastPositionMs`）；保留 M64 右侧文字徽标（`saved>0 && (finished || watched ≥ RESUME_MIN_MS)` 时「看到 0:0x / 已看完」；旧记录无位置时只有空轨、无文字）。
  - 真机实测（iQOO V2352GA，Android 16；M65 装机 `lastUpdateTime=2026-12-29 16:41:36`；测试对象：原有历史记录「爱我还是他（电）」2:11 与「电吉他」播放单里的「爱如潮水(电)」0:42；测试前记录行 `1000070726|爱如潮水(电)|playCount=0|lastPlayedAt=0|lastPositionMs=0`、`1000072210|爱我还是他（电）|playCount=3|lastPlayedAt=1798532012495|lastPositionMs=0`；全库快照 `m65_tools/db_backup.sql` 428158 字节）：
    - 初始「最近播放」（`m65_recent_initial.png`，竖屏）：行首序号 `1`（UI 树 text `1` [28,612][119,696]）、标题「爱我还是他（电）」、时长 2:11、下方一条灰色空进度条（旧记录 `lastPositionMs=0`，右侧无文字）✅ —— 序号 + 进度条已可见。
    - 点该记录播放约 6 秒后返回（`m65_recent_progress.png`，横屏）：右侧显示「看到 0:05」（UI 树 [2589,626][2786,682]），进度条左端出现浅蓝填充（约 5.7s / 131.9s ≈ 4.3% 长度），DB `lastPositionMs=5692`、`playCount=4`、`lastPlayedAt` 更新 ✅。
    - 再播放「爱如潮水(电)」并跳到接近结尾播完（00:41/00:42 后 EOF，DB `lastPositionMs=42026`）→ 返回「最近播放」显示 2 条（`m65_recent_two.png`）：序号 `1`「爱如潮水(电)」0:42 + 「已看完」+ **满蓝进度条**；序号 `2`「爱我还是他（电）」2:11 + 「看到 0:05」+ **部分蓝色进度条**（UI 树序号 `1` [132,612][223,696]、`2` [132,863][223,947]）✅。
    - 测试数据还原：`am force-stop` 后定向 SQL `UPDATE media_track SET playCount=0,lastPlayedAt=0,lastPositionMs=0 WHERE id=1000070726`、`UPDATE media_track SET playCount=3,lastPlayedAt=1798532012495,lastPositionMs=0 WHERE id=1000072210` → 行恢复基线；`media_track=1198`、`playlist=2`、`playlist_song=49`、`lastPositionMs>0` 行数=0、`integrity_check=ok`；重启 App（扫描）后两行保持；「最近播放」回到 1 条（`m65_recent_final.png`：序号 1、空进度条、无文字）；`files/covers/` 6 个、`shared_prefs/xplayer_video.xml` 仍 night=false/loop=OFF；无 FATAL 日志；App 留在视频根页 ✅。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m65-history-progress-index-20261229\`（改前 LibraryScreen.kt、README.md、DESIGN.md）；交付 APK：`XPlayer-debug-20261229-m65.apk`（手机已安装 16:41:36 最终版）。
  - 备注：旧记录（M64 之前产生的历史）`lastPositionMs=0`，只能显示空轨（0%）；播放一次后即按实际位置填充。进度条只加在「最近播放」；播放单/歌单行仍只有序号、无进度条（如需也加可再加）。
- **M66 设为系统默认「音乐 / 视频播放器」+ 外部文件「打开方式」自动播放**：
  - 用户需求：「帮我把xplayer设置为手机的音乐和视频播放器的默认应用呗」。
  - 现状：`AndroidManifest.xml` 的 `MainActivity` 只有启动器 intent-filter（`android.intent.action.MAIN` + `android.intent.category.LAUNCHER`），没有任何「打开音/视频文件」的 VIEW filter → vivo「默认应用」候选列表里不会出现 XPlayer；App 也没有收到外部 intent 后播放的逻辑。
  - 实现：
    - `app/src/main/AndroidManifest.xml`：`MainActivity` 增加两个 intent-filter：
      ```
      <intent-filter><action android:name="android.intent.action.VIEW" /><category android:name="android.intent.category.DEFAULT" /><data android:mimeType="audio/*" /></intent-filter>
      <intent-filter><action android:name="android.intent.action.VIEW" /><category android:name="android.intent.category.DEFAULT" /><data android:mimeType="video/*" /></intent-filter>
      ```
      关键教训：第一版 data 写成 `<data android:mimeType="audio/*" android:scheme="content://" />`，编译/安装都成功、`dumpsys package` 也显示 `Full MIME Types: audio/*、video/*；Action VIEW；Category DEFAULT；Scheme content://`，但 vivo「默认应用 → 音乐」候选列表（滚动到底）没有 XPlayer。去掉 `android:scheme`（只限 mimeType）重新编译安装后，候选列表底部出现 **XPlayer** → 说明系统/厂商的默认应用解析按「不带 URI 的 action+type」查询，限定 scheme 的 filter 匹配不上。最终清单只留 mimeType。
    - `MainActivity.kt`（M66 外部文件播放）：
      - 新增 import：`android.app.Activity`、`android.content.Context`、`android.content.ContextWrapper`、`android.net.Uri`、`android.util.Log`、`io.github.xyxio.xplayer.data.db.MediaTrack`；helper `findHostActivity(context): android.app.Activity?`（沿 ContextWrapper 链找 Activity）。
      - 读取外部 intent：`findHostActivity(context)?.intent`（自研 API，已有 `action` / `data` / `type` 属性；先编译试探验证），JS 之前用 `Log.d("XPlayerM66", ...)` 打出 `action=android.intent.action.VIEW data=content://test/foo.mp3 type=audio/mp3` 确认。
      - `LaunchedEffect(Unit) { while (true) { ... kotlinx.coroutines.delay(700) } }`：取 `intent`，仅当 `"" + action == "android.intent.action.VIEW"` 且 `data` 非空、且 data 与上次处理的不同（`externalLastData`）时处理：
        - `mime = "" + it.type`；`isAudio = externalIsAudio(mime, data)`：mime 以 `audio/` 开头 → 音频；`video/` → 视频；都没有则按扩展名（substringAfterLast('.')）判断（mp3/wav/flac/aac/ogg/m4a/opos/wma/amr/mka/3gp/mp2/mid → 音频，其他 → 视频）。
        - `storeId = externalMediaStoreId(data)`：data 以 `content://media/external/` 开头且末段是数字（如 `content://media/external/video/media/1000070726`）→ 用 `runCatching { repo.track(storeId) }` 查库取真实 `title` / `artist` / `durationMs`；否则 `externalFileTitle(data)`（URI 末段 decode、去扩展名；为空用「外部文件」）。
        - 构造**临时 MediaTrack**（`id = EXTERNAL_TRACK_ID = -900001L`，不写库；`kind = AUDIO/VIDEO`，`contentUri = dataStr`，`mimeType = mime`，title/duration 来自上面）：
          - 音频 → `playerVm.playQueue(listOf(track), 0)`（`PlayerViewModel` 的 URI 选取逻辑 `!t.contentUri.isNullOrEmpty() -> android.net.Uri.parse(t.contentUri)`，直接播外部 URI；`repo.bumpPlay(-900001)` 无行无影响，歌词查无）。
          - 视频 → `videoVm.play(listOf(track), 0); showVideo = true`（`uriToMpvPath` 用 `contentResolver.openFileDescriptor(uri, "r")` → `fd://N` 播放；`recent`/`最近播放`不写）。
      - 附：`externalMediaStoreId`、`externalIsAudio`、`externalFileExt`、`externalFileTitle` 四个 helper；`EXTERNAL_TRACK_ID` 常量。
    - 说明：编译坑 —— KDoc 注释中写 `（audio/* / video/*）` 会因 Kotlin 嵌套块注释 `/*` 导致 "Unclosed comment"（已改写成“audio 或 video 前缀”）。
  - 真机实测（iQOO V2352GA，Android 16；装机：22:30:16 首版带 scheme；22:51:26 / 22:57:24 去掉 scheme；23:02:08 外部播放首版；23:06:03 轮询+标题查库最终版）：
    - **vivo 默认应用页**（`设置 → 应用 → 默认应用`，`com.vivo.permissionmanager/.activity.DefaultAppSettingCloneActivity`）：原「音乐：APlayer」「视频：MX 播放器」。
    - **候选列表出现 XPlayer**：去 scheme 前滚到底无 XPlayer；去 scheme 后重新进「默认应用 → 音乐」，候选弹窗（`DefaultAppResolveActivity`，列表底：MX 播放器 … WPS Office、**XPlayer**）出现 XPlayer（`m66_tools/l2_s2.xml`、`after_tap_xplayer.png`）。
    - **设为默认成功**：点 XPlayer 的单选框后返回默认应用页，显示 **「音乐：XPlayer」「视频：XPlayer」**（`m66_default_app_result.png`）✅（两项都改了；原 APlayer/MX 被替换）。
    - **外部音频 intent（冷启动）**：`am force-stop` 后 `am start -n …MainActivity -a android.intent.action.VIEW -d "content://com.android.providers.media.documents/document/audio%3A1000103761" -t audio/mp3` → 日志 `XPlayerM66: external play: audio=true mime=audio/mp3 data=…`；`dumpsys media_session` → `state=PLAYING(3)`, metadata description=`audio:1000103761`；App 在前台，媒体会话在播外部音轨 ✅（`m66_tools/ext_audio_home.png`）。
    - **外部视频 intent（冷启动）**：`-d "content://media/external/video/media/1000070726" -t video/mp4` → 打开横屏视频播放页并在播（`m66_tools/ext_video_open.png`：00:03/00:42、进度条、播放键 ⏸）；最终版日志 `external play: audio=false mime=video/mp4 title=爱如潮水(电) data=…` —— 标题已正确取库「爱如潮水(电)」而非 URI 数字 id ✅。
    - **已在前台时再次收到外部文件 intent（限制）**：在视频播放页时再 `am start … -a VIEW -d …audio… -t audio/mp3`，系统提示 `Warning: Activity not started, intent has been delivered to currently running top-most instance.`；`activity.intent` 仍是旧 intent，轮询未检测到新 data（无新 `XPlayerM66` 日志、媒体会话变 NONE）→ **未自动切播**。框架有 `androidx.core.app.OnNewIntentProvider.addOnNewIntentListener(Consumer<Intent>)` / `removeOnNewIntentListener`（core-1.18.0 字节码可见），后续可接它实现「已在运行时再点开另一文件」。
    - **数据核对**：外部播放使用临时 id -900001，不写库：测试后 `media_track=1198`、`playlist=2`、`playlist_song=49`、两条记录 `1000070726|爱如潮水(电)|0|0|0`、`1000072210|爱我还是他（电）|3|1798532012495|0` 与测试前一致；无负 id 视频行；`files/covers/` 6 个；`shared_prefs/xplayer_video.xml` 未变。已 `am force-stop` XPlayer，手机停在 vivo「默认应用」页（音乐/视频均 XPlayer）。
  - 备注/后续：① 已在运行时再点开文件自动切播（接 `OnNewIntentProvider`）；② 从文件管理器用其他 App 提供的临时 URI（含 grant 权限）实际点开未逐一测（真机只用 MediaStore content URI 与上传歌曲 content URI 验证）；③ 外部播放的临时曲目不出现在「最近播放」/曲库（未写库，符合「不改用户数据」原则）。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m66-default-player-20261230\`（改前 AndroidManifest.xml、MainActivity.kt、README.md、DESIGN.md）；交付 APK：`XPlayer-debug-20261230-m66.apk`（手机已安装 23:06:03 最终版）。
- **M67 长按倍速条（BoostSpeedBar）样式重做：仿参考图紧凑胶囊**：
  - 用户需求（附手机截屏对比：图 1 是我们的 3.5x 倍速条 —— 几乎撑满整屏宽、140dp 高、15/18sp 大字的大块深灰面板；图 2 是参考样式 —— 小而紧凑的深黑圆角胶囊，上方 0.5x…3.0x 小刻度、细线+小圆点、当前 2.0x 蓝色大圆点、下方小字「▶ 2.0x Speed Playing」）：「你对比一下这两个倍速播放条,无论样式层次还是占比大小都完全不合理,你还是尽可能的模仿图二的版本调试优化一下吧」。
  - 实现（`video/VideoScreen.kt` `BoostSpeedBar` 整段重写 + 调用处）：
    - 尺寸/位置：`Box` 由 `.widthIn(min = 340.dp)`（实为撑满父宽 → 整屏宽）改为 **`.width(320.dp)` 固定宽**；`barH` 140dp → **54dp**；外层调用 `padding(top = 72.dp)` → **22.dp**（贴顶级栏下方）。
    - 胶囊：`cornerRadius` 18dp → `h / 2f`（全药丸圆角）；背景 `0xB3333333` → **`0xD90A0B0D`**（深黑半透明）。
    - 轨道/点：`padH` 16→15dp、`trackInset` 26→11dp、`trackY` 58→**30dp**、线高 5→**2dp**（灰 0xFF8A8A8A 0.85，已选段 0xFFEDEDED）；普通点 4.5→**2dp** 白、当前档 10→**6dp** 浅蓝大圆点 + 深心（0xFF0A0B0D，3.6→2dp）。
    - 文字：标签 15sp→**9sp**（当前档 Bold 浅蓝、其余 Medium 白，labelY 12→5dp）；下排 18sp+15sp → **10sp**：「▶ 」+ 当前倍速（浅蓝 0xFF7CC4FF）+ 「 Speed Playing」（白 0xFFE4E4E4），居中在 y=37dp；全部 `measurer.measure` + `drawText`。
    - 行为不变：`xToSpeed` / `trackBounds` / `onGloballyPositioned` 更新 `BoostBarGeo`；点击或左右拖动吸附最近 0.5x 档位（0.5–4.0 共 8 档），松手 `endBoost` 恢复固定倍速。
    - 未做：参考图两端「0.25x」「4.0x」端点标/9 档（0.25x）；保持 0.5x–4.0x 八档（M15 的档位设定），仅模仿视觉层次与占比。
  - 真机实测（iQOO V2352GA，Android 16；M67 装机 `lastUpdateTime=2026-12-31 23:58:16`，vivo 超级守护自动点授权链接后 Success）：
    - 进入「电吉他 → 爱如潮水(电)」播放（横屏 2800×1260）→ 长按屏幕中间 → `m67_tools/boost_hold_2x.png`：紧贴顶部栏下方的紧凑深黑药丸胶囊（预览 2000×900 下约 x 590→1390 = 屏宽 40% ≈ 1120px = **320dp**，高约 49dp），上排 8 个 9sp 小标签 `0.5x 1.0x 1.5x 2.0x 2.5x 3.0x 3.5x 4.0x`（2.0x 蓝色），2dp 细白线 + 小圆点 + 当前 2.0x 6dp 浅蓝大圆点带深心，下方「▶ 2.0x Speed Playing」小字 —— 与参考图二层次/占比一致 ✅。
    - 按住向右拖到最右（MOVE 1880）→ `m67_tools/boost_hold_3x.png`：当前档变 **4.0x**（蓝色标签、最右蓝大圆点、已选段亮白一直到 4.0x），下方「▶ 4.0x Speed Playing」；松手后倍速条消失（`m67_tools/boost_released.png`）✅。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m67-boostspeedbar-compact-20261231\`（改前 VideoScreen.kt、README、DESIGN）；参考图存 `m67_tools/ref_speedbar_small.jpg`（图二）、`m67_tools/ref_speedbar_current.jpg`（图一）；交付 APK：`XPlayer-debug-20261231-m67.apk`（手机已安装）。
- **M68 视频页顶栏标题行上提（更贴近顶部状态栏）**：
  - 用户需求（附截图：红框框出状态栏与「← 爱如潮水(电)」标题行之间的空白，标题文字明显偏低）：「视频标题的行可以更贴上一点」。
  - 现状/原因：`VideoScreen.kt` 顶栏 `Row` 用 `.statusBarsPadding()`（本机状态栏高度 38dp ≈ 133px），行内 `IconButton(onClick = onBack)` 默认 48dp（168px）高、标题文字垂直居中 → 标题文字实际 ys 182..252（字形 192..240），距状态栏时钟（y 52..86）约 107px（30dp），看起来「空一大块」。
  - 实现（`video/VideoScreen.kt`）：
    - import 增加 `androidx.compose.foundation.layout.statusBars`。
    - 顶栏 Row 上方取 `val statusTopForTitle = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()`、`val titleBarTopPad = (statusTopForTitle - 10.dp).coerceAtLeast(0.dp)`；`Row` modifier 由 `.statusBarsPadding().padding(end = 12.dp)` 改为 `.padding(top = titleBarTopPad).padding(end = 12.dp)`（本机：38dp − 10dp = 28dp = 98px）。
    - 返回按钮改为 `IconButton(onClick = onBack, modifier = Modifier.size(40.dp))` + `Icon(..., modifier = Modifier.size(24.dp))`（由默认 48dp 按钮收紧至 40dp，行高 168→140px）。
    - 其余（标题样式 titleSmall、阴影、maxLines=1、weight(1f)、end padding 12dp）不变；M67 的倍速条（TopCenter、top 22dp）不变，两者横向不重叠（倍速条在屏幕中间、标题在左）。
  - 真机实测（iQOO V2352GA，Android 16，横屏 2800×1260 / 竖屏 1260×2800，density 560；M68 装机 `lastUpdateTime=2027-01-01 00:21:07`，vivo 超级守护自动点授权链接 + 指纹验证 Success）：
    - 改前 UI 树（`m68_tools/ui_before.xml`，横屏）：`返回` [42,175][126,259]、标题 `爱如潮水(电)` [168,182][2758,252]；亮像素扫描：状态栏时钟 y=51..85、标题字形 y=192..240 → 中间空白 107px。
    - 改后横屏（`m68_tools/d_video.png`，`d_video.xml`）：标题 [140,133][2758,203]（字形 y=142..193）、`返回` [28,126][112,210]；状态栏时钟仍 y=51..85 → 标题字形上移 **50px（≈14dp）**，时钟与标题间距 107px→57px（30dp→16dp），时钟/图标与标题无重叠、视觉更紧凑 ✅。
    - 竖屏（`m68_tools/e_portrait.png`，`e_portrait.xml`）：标题 [140,133][1218,203]、返回 [28,126][112,210] —— 与横屏同一组数值（状态栏高度一致），标题同样上提 14dp、未碰到状态栏/挖孔 ✅。
    - 返回按钮可点：在竖屏点新位置的返回箭头中心 (84,168) → 回到「电吉他」播放单详情页（`m68_tools/f_after_back.png`，标题栏「电吉他 31 个」、列表序号 1..10）✅。
    - 测试中正常播放了「爱如潮水(电)」→ 该行播放记录随之更新（`playCount=2`、`lastPlayedAt=1798734133859`、`lastPositionMs=20684`，属正常播放行为，未还原；其余曲库数据未变：`media_track=1198`、`playlist=2`、`playlist_song=49`）；手机停在「电吉他」播放单详情页（竖屏）。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m68-topbar-closer-20270101\`（改前 VideoScreen.kt、README、DESIGN）；截图与 UI dump 在 `m68_tools\`；交付 APK：`XPlayer-debug-20270101-m68.apk`（手机已安装）。
- **M69 拖动进度预览重做：缩略画面 + 目标时间卡片 + 进度条双点，右侧时间保持原时间（取代 M61 画面中央大号时间）**：
  - 用户需求（附两张截图：图 1 是 B 站样式 —— 进度条上方一块圆角缩略画面，画面底部居中显示目标时间「10:40」；进度条上同时有「白环点」（原位置）与「目标点」图标；进度条右侧时间文本仍是原时间「09:08/13:14」；图 2 是我们的旧样式 —— 画面中央大号「00:03」+「[-00:38]」，右侧时间「00:15/00:42」）：「旧版的左右拖动快进不知道是不是有bug,15跳到3显示负38,不过我打算放弃这个中央画面,改成我图一这种样式吧,不是颜色,而是逻辑,预览加双点(拖动前点和拖动后点),预览时间伴随预览画面,原时间保持在进度条右侧的时间中」。
  - 旧实现（M61）：`seekPreviewMs` 在画面中央显示大号 `formatBarTime(target)`（56sp）+ `"[-${formatBarTime(dur - target)}]"`（34sp）—— 用户把「目标 00:03 / 剩余 00:38」误认为时间跳跃异常；松手用 `viewModel.seekBy(seconds)` 相对 seek（播放中拖动时，拖动期间播放仍在前进，落点会比预览多走「拖动时长」）。
  - 实现：
    - `video/VideoPlayerViewModel.kt`：新增 `fun currentVideoUri(): Uri?`（当前曲目 `contentUri` 否则 `MediaScanner.videoUri(id)`，与 loadCurrent 同规则）—— 供预览取帧。
    - `video/VideoScreen.kt`：
      - 状态：`seekPreviewMs`（目标时间）+ 新增 `seekPreviewStartMs`（拖动前位置，拖前点与填充用）+ `seekBarGeo = remember { SeekBarGeo() }`（进度条几何：left/top/width/height，屏幕坐标）+ `previewUri = remember(state.hasMedia, state.index, state.title) { viewModel.currentVideoUri() }`。
      - 画面横滑（`detectHorizontalDragGestures`）：`onDragStart` 仍记 `gesture.seekStartMs = state.positionMs`，并 `controlsVisible = true; seekPreviewStartMs = state.positionMs`（拖动时露出进度条以显示双点）；拖动中 `seekPreviewMs = (seekStartMs + seconds*1000).coerceIn(0, dur)`；`onDragEnd/Cancel` 清 `seekPreviewMs` 与 `seekPreviewStartMs`。**松手改为绝对跳转**：若 `seekPreviewMs != null` → `viewModel.seekToFraction(target / dur)`（落点=预览目标，消除播放中拖动的偏移）；否则保留旧的 `seekBy(seconds)` 兜底；|seek|>20 阈值不变。
      - 删除画面中央大号时间/[-剩余] 的 `seekPreviewMs?.let { Column(...26sp/34sp...) }` 叠加层；新增预览卡片块：`seekPreviewMs?.let { target -> ... Box(Modifier.align(TopStart).offset { IntOffset(left, top) }) { SeekPreviewCard(previewUri, target) } }`：卡片 200×112dp（`SEEK_CARD_W/H`）；横向以 `targetX = barLeft + dotR + (barW - 2*dotR) * frac` 为中心，`leftPx = (targetX - cardW/2).coerceIn(margin, screenW - 56dp - margin - cardW)`（右侧留 56dp 给月亮/循环图标列，避免遮住）；`topPx = (barTop - 10dp - cardH).coerceAtLeast(8dp)`（浮在进度条上方 10dp）。
      - `SeekPreviewCard(uri, targetMs)`：`LaunchedEffect(uri, targetMs)` 在 `Dispatchers.IO` 用 `MediaMetadataRetriever` + `setDataSource(context, uri)` + `getFrameAtTime(targetMs*1000, OPTION_CLOSEST_SYNC)`，`bmp.asImageBitmap()` 显示为 `Image(ContentScale.Crop, fillMaxSize)`；卡片 `clip(RoundedCornerShape(10dp))`、深色底（无帧时占位）；画面底部居中：深色小圆角底 + `formatBarTime(targetMs)` 13sp Bold 白字（预览时间伴随预览画面，不再有 [-剩余]）。
      - `VideoProgressBar` 签名：`onDragPreview: (targetMs, startMs) -> Unit`、新增 `dragTargetMs/dragStartMs/geo`；`onGloballyPositioned` 写 `geo`（root 坐标）；`rememberUpdatedState(positionMs)` → `curPos`（pointerInput 闭包内取拖动开始时的当前播放位置）；自身拖动 `onDragStart`：`dragTargetFraction = f; onDragPreview(f*dur, curPos)`，move 同步，`onDragEnd`：`dragTargetFraction?.let { onSeek(it) }` + `onDragPreview(null, null)`，cancel 清空。绘制：拖动中（`targetFraction != null`）已播放段填到 `startFraction ?: realFraction`（停在拖动前位置）；**拖动前点** = `drawCircle(white, dotR+2.6dp)` + `drawCircle(0xEE111111, dotR+0.6dp)`（白色空心圆环）；**拖动后点** = 白边 `dotR+3.2dp` + 浅蓝 `VideoAccent` `dotR+2.0dp` + 深心 `2.2dp`；非拖动时与原先一致（白填充到当前位置 + 白色小圆点）。因拖动状态由上层 props 传入，画面横滑（不按进度条）时进度条同样显示双点。
  - 真机实测（iQOO V2352GA，Android 16，横屏 2800×1260；装机：`00:54:37` 首版、`01:05:53` 最终版（松手绝对 seek）；vivo 超级守护自动点授权链接后 Success）：
    - **画面横滑（暂停、向左拖 → 目标 00:12）**：`m69_tools/hold_left.png` —— 进度条上方浮出圆角缩略帧（画面为该视频 00:12 处）+ 底部居中目标时间「00:12」；进度条上蓝色目标点（左，约 00:12）+ 白色空心环「拖动前点」（右，约 00:25，距右端对应原位置 00:25）；已播放白线停在拖动前（白色环）处；**右侧时间仍为 00:25/00:42**（原时间，不显示预览时间）✅。
    - **画面横滑（播放中、向右拖 → 目标 00:41）**：`m69_tools/f_hold.png` —— 卡片「00:41」；白环在 00:29（拖动前）、蓝点在 00:41（目标）；右侧时间 00:29/00:42（播放继续，稍后为 00:34）；松手 0.4s 后 `m69_tools/f_after1.png` 显示 **00:41/00:42**（落点 = 预览目标；随后到结尾 EOF → `loop_mode=ONE`（用户设置）自动从 0 重播 → dump 显示 00:04/00:42）—— 验证「绝对 seek」修复了旧 relative seekBy 在播放中拖动落点多走拖动时长的问题 ✅。
    - **底部进度条拖动（暂停、00:26 → 拖到目标 00:22）**：`m69_tools/hold_bar.png` —— 卡片「00:22」、蓝点 00:22、白环 00:26、右侧时间仍 00:26/00:42 ✅；短按松手后跳转（另测：先 tap 到 00:20 再拖到 00:22 → 松手后 00:22/00:42 ✅）。
    - **点击进度条跳转**：tap x=1000 → 00:20/00:42（fraction≈0.49）✅；**非拖动时**进度条仍为旧的「白色填充 + 白色小圆点」样式。
    - **测试工具注意**：`uiautomator dump` 在按住（拖动中）执行约 2–3s 会让该次拖动在松手时不跳转（`diag_bar2/3` 复现；不运行 dump 的长按 4s 后松手正常跳到 00:22，`diag_bar4`）—— 属 uiautomator 副作用，真实手指操作不涉及；因此按住截图/取文字与松手跳转分开验证。
    - **数据**：测试只正常播放了既有视频「爱如潮水(电)」→ 该行 `playCount/lastPlayedAt/lastPositionMs` 随之更新（正常播放行为）；`media_track=1198`、`playlist=2`、`playlist_song=49`；`xplayer_video.xml` 中 `loop_mode=ONE` 为用户此前自行设置，未改动；未新增/删除任何数据。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m69-seek-preview-card-20270101\`（改前 VideoScreen.kt、VideoPlayerViewModel.kt、README、DESIGN）；参考图 `m69_tools/ref_thumbnail_seekbar.png`、旧样式 `m69_tools/before_center_time.jpg`；截图与测试脚本在 `m69_tools\`；交付 APK：`XPlayer-debug-20270101-m69.apk`（手机已安装）。
- **M70 固定倍速新增 0.25x 最低档（原最低 0.5x）**：
  - 用户需求：「现在固定倍速最低只能调0.5,加一个0.25的档位」。
  - 现状：`VideoPlayerViewModel.FIXED_SPEED_STOPS = listOf(0.5, 1.0, …, 4.0)`（8 档）；`setSpeed` 用 `snapBoostSpeed`（0.5 步进四舍五入、clamp 0.5–4.0）；`ensureMpv/loadCurrent/attachSurface` 把 `_state.value.speed` 夹在 `coerceIn(0.5, 4.0)`；`endBoost` 恢复用 `coerceIn(0.1, 4.0)`；`formatFixedSpeed` 固定 `%.1fx`（0.25 会显示成「0.2x」）。`_state` 初始化与 `release()` 用 `snapBoostSpeed(prefs fixed_speed)`（会把已保存的 0.25 压回 0.5）。倍速抽屉（`SpeedDrawer`）按 `FIXED_SPEED_STOPS` 渲染，横屏项高 33dp/间距 2dp。
  - 实现：
    - `video/VideoPlayerViewModel.kt`：
      - `FIXED_SPEED_STOPS` → `listOf(0.25, 0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5, 4.0)`（9 档；0.25 起步 + 0.5 步进）。
      - 新增 `snapFixedSpeed(value)`：在 `FIXED_SPEED_STOPS` 里取最近档位；`setSpeed(value)` 改用它（`snapFixedSpeed`），`_state` 初始化与 `release()` 的 speed 读取也改用它（保存的 0.25 重启后仍为 0.25）。
      - 速度下限 0.5→**0.25**：`ensureMpv`（新 mpv 实例）、`loadCurrent`（切视频/起播）、`attachSurface`（pendingPath）三处 `_state.value.speed.coerceIn(0.5, 4.0)` → `coerceIn(0.25, 4.0)`；`endBoost` 长按松手恢复 `coerceIn(0.1, 4.0)` → `coerceIn(0.25, 4.0)`。
      - `snapBoostSpeed`（长按临时倍速条 0.5–4.0 八档）保持原样；`beginBoost/setBoostSpeed` 不变（长按倍速条仍是 0.5–4.0 八档）。
      - 注释同步（speed 0.25–4.0、`< 9 档 >` 等）。
    - `video/VideoScreen.kt`：
      - `formatFixedSpeed(v)`：`if (abs(v - 0.25f) < 0.01f) "0.25x" else String.format(Locale.US, "%.1fx", v)`（底部倍速文字、抽屉项都用它，避免 0.25 → "0.2x"）。
      - `SpeedDrawer`：横屏 `itemH` 33dp→**30dp**、`gap` 2dp→**1dp**（9 档 = 9×30 + 8×1 = 278dp，与原来 8 档的 278dp 相同，横屏 360dp 高度内全部可见）；竖屏 52dp/8dp 不变（9 档 532dp，800dp 高度内充足）。
  - 真机实测（iQOO V2352GA，Android 16，横屏 2800×1260；M70 装机 `lastUpdateTime=2027-01-01 15:14:09`，vivo 超级守护自动点授权链接后 Success；测试前用户偏好：`fixed_speed=0.5`、`loop_mode=ONE`、`night_mode=false`，已备份 `m70_tools/prefs_before.xml`）：
    - 进入「电吉他 → 爱如潮水(电)」→ 点底部倍速文字（当时显示 `0.5x`）→ 倍速抽屉（`m70_tools/b_drawer.png`）：右侧竖排 **9 档** `0.25x 0.5x 1.0x 1.5x 2.0x 2.5x 3.0x 3.5x 4.0x`，全部可见、无截断；当前 `0.5x` 浅蓝高亮；`0.25x` 位于最顶 ✅。
    - 点 `0.25x`（drawer 项坐标 (2327,253)）→ 抽屉收回：底部倍速文字变 **`0.25x`**（蓝色非原速高亮，`m70_tools/c_after025.png`）；`shared_prefs/xplayer_video.xml` → `fixed_speed=0.25` ✅（持久化）。
    - **实际播放速度验证**：点进度条跳到 `00:06/00:42`（t0），等待 8.0 秒后 UI 文本为 `00:08/00:42` —— 8 秒推进约 2 秒 = **0.25×** ✅（0.5× 应为 4 秒、1× 应为 8 秒；另 0.25x 下画面/音频正常播放无报错）。
    - 还原：`am force-stop` 后用 `m70_tools/prefs_before.xml` 写回 `shared_prefs/xplayer_video.xml` → `fixed_speed=0.5 / night_mode=false / loop_mode=ONE` 与测试前一致；测试只正常播放了既有视频「爱如潮水(电)」（该行播放记录随之更新，属正常播放行为）；`media_track=1198`、`playlist=2`、`playlist_song=49` 未变。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m70-fixed-speed-025-20270101\`（改前 VideoPlayerViewModel.kt、VideoScreen.kt、README、DESIGN）；截图/脚本在 `m70_tools\`；交付 APK：`XPlayer-debug-20270101-m70.apk`（手机已安装）。
  - 备注：只加了「固定倍速」抽屉的 0.25x；长按临时倍速条（BoostSpeedBar）仍为 0.5x–4.0x 八档，如需同样加 0.25x 可再加。
- **M71 三处体验修复 + 两处仿 MX 优化（字幕/预览/长按倍速）**：
  - 用户需求（附 3 张截图）：「1 是字幕的显示在显示视频信息这种情况下会过高，可以再往下贴近进度条一点；2 是拖动进度条时预览画面没有正确显示，现在是全黑的；3 是倍速播放是在长按的情况下触发，初始1倍速，然后左右拖动换倍速，但是由于bug或者你的设计逻辑变成了根据此时手指在屏幕上长按的位置来决定倍速，导致经常跳到4倍速，而且没有模仿mxplayer的切换速度后微震动；4 是当长按倍速触发一段时间没切换倍速后，mxplayer会让切换倍速进度条的样式变换成这样（图三 292×58 小药丸「▶▶ 3.0x Speed Playing」），你也可以模仿一下」。
  - 现状（M70 基线，真机复现）：
    - 子 `bottomPad = if (controlsVisible) 96.dp else 28.dp`（横屏控制栏可见时字幕离底很远、悬在画面中下部，截图 y≈889 → 底部 79dp）。
    - `SeekPreviewCard` 每次 `targetMs` 变化都 `LaunchedEffect { withContext(IO) { MediaMetadataRetriever(); setDataSource; getFrameAtTime } }`：拖动里快速改 target，协程反复取消 + 每次新建 retriever/首帧解码约 1s，期间卡片只有 `0xCC000000` 占位底 —— 真机 `d2_hold_t0.png` 即全黑、`t1(约1s后)` 才出帧。
    - 长按 `onLongPress → beginBoost(2.0)`（初始 2x 而非用户要的 1x/固定倍速）；换档在 `PointerEventPass.Final` 里用 `barGeo.ratioFor(x)` 把「手指屏幕 x」映射成 0.5–4.0x：按在右侧（x=2400）立刻 4.0x（真机 `b_long_right.png`）。
    - 无任何震动调用；倍速条样式固定不变。
  - 实现（`video/VideoPlayerViewModel.kt` + `video/VideoScreen.kt` + `AndroidManifest.xml`）：
    - ① 字幕：`bottomPad` 横屏 `controlsVisible` 96dp→**42dp**（隐藏仍 28dp；竖屏不变）。真机横屏控制栏可见时字幕下缘落在进度条正上方约 16dp（贴进度条不压条、不碰右下时间/按钮）。
    - ② 预览：新增 `PreviewFrameSource`（同一个视频只建一次 `MediaMetadataRetriever`，`getScaledFrameAtTime(t, OPTION_CLOSEST_SYNC, 640, 360)`，`@Synchronized` + `release()` 随 uri 变化/离开页面释放）；`SeekPreviewCard` 改为 `LaunchedEffect(uri, targetMs)` 内 `withTimeoutOrNull(220ms)` + 主线程 `runCatching` 同步取帧（拖动就在主线程事件里，卡片出现那一帧即带画面）；取帧失败/超时回退为 null（仍显示深色底+目标时间，不崩）。
    - ③ 长按倍速：`beginBoost(initialSpeed = _state.value.speed)` —— 起点=当前固定倍速（`snapBoostSpeed` 取 0.5 档表内最近值，如固定 1.0x→1.0x，固定 0.25x→0.5x），只在起点与当前不同才写 mpv；倍速条不再接受触摸（去掉旧「按 x 比例换档」的 `onTap/onDrag` 映射），新建 `BoostGesture(downX, startSpeed, active)`：`onLongPress` 触发时 `reset(offset.x, 起始倍速)`；`PointerEventPass.Final` 监听里 `steps = ((x - downX) / stepPx).toInt()`（`stepPx = BOOST_STEP_DP(24dp) * density`），`speed = snapStop(startSpeed + steps*0.5f)` → `setBoostSpeed`；手指落在屏幕哪里都不影响（只影响位移零点）；松手/取消 `endBoost` 恢复固定倍速。`setBoostSpeed` 到顶/到底继续滑不改、不重置空闲计时。
    - ③ 微震动：`VIBRATE` 权限；`obtainVibrator(context)`（API31+ `VibratorManager.defaultVibrator`，否则旧 `VIBRATOR_SERVICE`）；`hapticBoostStep(v)` = `VibrationEffect.createOneShot(16ms, 90)`（旧系统 `vibrate(16)`），`runCatching` 兜底；在「长按触发」和「每次真正换档」调用（`boostSpeed` 变才震，30ms 节流）。不检查静音模式。
    - ④ 空闲样式：`VideoUiState.boostIdle` + `BOOST_IDLE_DELAY_MS=1200`；`beginBoost/setBoostSpeed` 重置计时（`uiScope` Main.immediate，`release()` 取消），1.2s 无换档 → `boostIdle=true`；`BoostSpeedBar(speed, idleOnly)`：idle 时画约 28dp 高深黑小药丸（`barBg 0xE60A0B0D`、圆角=h/2、宽随「▶ x.x」文字自适应 + 最小 88dp、单行居中无刻度无细线，当前倍速浅蓝 11sp），非 idle 仍是 M67 320×54 刻度胶囊；换档 `setBoostSpeed` → `boostIdle=false` 回大条重新计时。
  - 真机实测（iQOO V2352GA，Android 16，横屏 2800×1260，density 560；M71 装机 `lastUpdateTime=2027-01-01 20:49:31`，第二次装机时停在指纹验证、用户按指纹后 Success；测试前用户偏好 `fixed_speed=1.0`、`loop_mode=ALL`、`night_mode=false`，备份 `m71_tools/prefs_before.xml`）：
    - 字幕（临时挂载既有课程字幕缓存到 `爱如潮水(电)` 目录验证，测完删除、不影响原缓存 `-900001`）：`s_sub_t0.png` 横屏控制栏可见 → 字幕「三部分第一部分数理逻辑第二是稽核」底部 y≈1107（26dp），进度条 y≈1178，字幕下缘距进度条约 16dp；原 96dp 时底部约 79dp（y≈889）。字幕完整显示、未压进度条/时间/图标 ✅。
    - 预览：暂停后拖进度条（`v_drag_early.png` 拖动开始后 0.25s 截图）：卡片内已显示「00:39」对应画面（张信哲画面），非黑；1.2s 后（`v_drag_late.png`）同帧；再拖到 00:40（`d2_hold_left.png` 旧版对照可见原问题，新版 `s_*` 类似）；松手按目标 seek ✅。（`v_drag_early/late` 在 `m71_tools/`）
    - 长按倍速（`d_a_0750.png` 0.75s / `d_a_1650.png` 1.65s / `d_b_1500.png` / `d_d_2100.png`）：按住屏幕中央不动 0.75s → 完整 8 档胶囊高亮 **1.0x**、下方「▶ 1.0x Speed Playing」；1.65s（>1.2s 无换档）→ 收成小药丸「▶ 1.0x」；再右滑 100px（=24dp 档 ≈ 1 档）→ 回完整胶囊 **1.5x**；继续右滑到 2100（位移约 700px）→ **4.0x**；全程左下/右下倍速文字保持固定 1.0x，松手恢复 1.0x。按住屏幕**右侧**（x=2200）不动：初期仍是 **1.0x**（不再一按就 4x），空闲后小药丸「▶ 1.0x」（`b_right_down/b_right_idle`）✅。
    - 震动：`dumpsys vibrator_manager` 出现多条 XPlayer 记录 `usage: TOUCH | io.github.xyxio.xplayer.debug | played: TICK(STRONG) | original: Step=16ms(amplitude=0.35)`（时间点 20:50:52.365 长按触发、20:50:56.477 1.5x、20:50:58.938 3x、20:51:00.146 4x，共 4 次 = 触发 1 + 三次换档），系统实际以 TOUCH 档 STRONG 触发；手机为响铃静音模式仍震动成功 ✅。
    - 还原：临时字幕目录已删（`files/subtitles/` 只剩 `-900001` 原缓存）；`/data/local/tmp/q*.sql` 已删；prefs 保持 `fixed_speed=1.0 / night_mode=false / loop_mode=ALL`；测试只正常播放了既有视频（该行 lastPositionMs 随之更新，属正常播放行为）；`media_track=1199` 未变；测试后 App 停在视频列表详情页。
  - 备份：`C:\Users\ADXYX\.dsh\备份\通用\xplayer-m71-seek-preview-boost-subtitle-20270101\`（改前 VideoScreen.kt、VideoPlayerViewModel.kt、README、DESIGN、AndroidManifest.xml、app-build.gradle.kts）；截图/脚本在 `m71_tools\`；交付 APK：`XPlayer-debug-20270101-m71.apk`（手机已安装）。
  - 备注：长按倍速档位仍为 0.5–4.0 八档（0.25x 仅固定倍速抽屉）；空闲小药丸文字按用户图三保留「▶ x.x」（图三另有白色 Speed Playing 拖尾文字，未照搬全文以保持紧凑）；微震动系统层会按 TOUCH 强度的 STRONG 预置修正为约 32ms 的 TICK，听感/手感上是一次短促轻震。
