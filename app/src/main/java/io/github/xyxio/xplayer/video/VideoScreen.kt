package io.github.xyxio.xplayer.video

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.xyxio.xplayer.ui.formatDuration
import io.github.xyxio.xplayer.video.asr.AsrState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt
import java.util.Locale

/**
 * 视频播放页（libmpv）。手势（仿 B 站 / MX；M61 起左右半屏对称；M62 与系统亮度/音量同步）：
 * 单击=控制栏显隐；**双击=暂停/继续**；
 * **长按=临时 2.0x 倍速**（松手恢复，顶部显示「2.0x 倍速中」）；
 * **左半屏竖滑=系统亮度**（上滑变亮/下滑变暗，直接写系统亮度并保留；若当前为自动亮度会切到手动亮度并提示一次；需「修改系统设置」权限，未授权弹窗引导；指示条显示在屏幕**右侧**）；
 * **右半屏竖滑=系统媒体音量**（上滑变大/下滑变小，调系统 STREAM_MUSIC 音量步进，指示条最高 100%；指示条显示在屏幕**左侧**，与亮度条左右对称）；
 * 指示条样式（M61，仿参考图）：顶部百分比 → 中间竖向圆角条（灰色轨道、下段蓝色填充）→ 底部图标；
 * M62：指示条缩小并下移（宽 64dp / 竖条高 112dp），避开左上角标题（音量条不再压住标题）。
 * 横滑画面或拖动底部进度条=seek：M69 起不再在画面中央显示大号时间/剩余时间，改为仿参考图逻辑——
 * 拖动中进度条上方浮出「画面缩略预览 + 目标时间」卡片（预览时间伴随预览画面），进度条上标出
 * 「拖动前点」（白色空心圆环=原位置）与「拖动后点」（蓝色实心圆点=目标位置）；右侧时间文本保持显示原播放时间
 * （不随拖动变化）；松手后跳转到目标位置。
 * 控制栏（M62 按参考图把设置项全部抽出，**透明无蒙层**）：
 * 底部一行 = 播放/暂停 + 可拖动进度条 + 时间 + 设置⚙（留空占位，无功能）+ 字幕 icon + 倍速（直接显示当前倍速，如 1.0x）+ 横竖屏切换；
 * 右下角竖排 = 月亮 icon（夜间模式，蓝光填充=开）+ 循环方式 icon（不循环 Repeat 白 / 单个循环 RepeatOne 蓝 / 列表循环 Repeat 蓝 / 随机循环 Shuffle 蓝）；
 * 字幕 icon 蓝=字幕开启，点按打开字幕面板（AI 识别字幕等）；固定倍速点按从屏幕右侧滑出抽屉（SpeedDrawer），选择后/点左侧空白/返回键收回；
 * 无 ±10s 按钮、无弹幕。抽屉/字幕面板打开时画面手势全部让位、点空白只关面板不穿透。
 * 字幕面板可「AI 识别字幕」（离线 Vosk 中文模型），生成后自动显示并缓存。
 */
@Composable
fun VideoScreen(
    viewModel: VideoPlayerViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val asrState by viewModel.asrState.collectAsStateWithLifecycle()
    var controlsVisible by remember { mutableStateOf(true) }
    var overlayText by remember { mutableStateOf<String?>(null) }
    var showSubtitlePanel by remember { mutableStateOf(false) }
    var showSpeedPanel by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // 横竖屏切换：当前是否横屏（Configuration.orientation）
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    // 手势累计量：pointerInput 闭包内局部可变状态
    val gesture = remember { GestureState() }
    /** M71：长按倍速手势零点（onLongPress 触发那一刻的手指 x，跨 pointerInput 共享） */
    val boostGesture = remember { BoostGesture() }

    // ---- M62：亮度/音量手势直接改「系统亮度 / 系统媒体音量」并与之同步；指示条只显示百分比（音量最高 100%）----
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    /** 亮度/音量指示条显示值（null=不显示）；百分比（音量 = 系统 STREAM_MUSIC 当前步进 / 最大步进） */
    var brightnessIndicator by remember { mutableStateOf<Int?>(null) }
    var volumeIndicator by remember { mutableStateOf<Int?>(null) }
    // ---- M69：拖动进度预览（替代 M61 的画面中央大号时间）----
    /** 拖动目标时间（毫秒，null=未在拖动）：预览卡片上的目标时间 + 进度条「拖动后点」 */
    var seekPreviewMs by remember { mutableStateOf<Long?>(null) }
    /** 拖动前位置（毫秒，null=未在拖动）：进度条「拖动前点」+ 拖动中已播放段仍按原位置填充 */
    var seekPreviewStartMs by remember { mutableStateOf<Long?>(null) }
    /** 进度条几何（屏幕坐标）：预览卡片据此浮在目标点正上方 */
    val seekBarGeo = remember { SeekBarGeo() }
    /** 当前视频 Uri（取拖动预览帧） */
    val previewUri = remember(state.hasMedia, state.index, state.title) {
        if (state.hasMedia) viewModel.currentVideoUri() else null
    }
    /** 拖动预览帧源（M71）：同一个视频只建一次，拖动过程中同步取帧，避免 MediaMetadataRetriever 每次拖动重新打开+首帧解码导致的全黑/迟到 */
    val previewSource = remember(previewUri) { PreviewFrameSource() }
    DisposableEffect(previewUri) {
        onDispose { previewSource.release() }
    }
    /** M71：长按倍速条的震动器与「已换挡」节流时间（nx 模仿 MX Player 的微震动；无震动器/系统关闭时自动无效） */
    val boostVibrator = remember(context) { obtainVibrator(context) }
    var boostHapticAtMs by remember { mutableLongStateOf(0L) }
    fun boostHaptic(): Boolean {
        val now = System.currentTimeMillis()
        if (now - boostHapticAtMs < 30L) return false
        boostHapticAtMs = now
        hapticBoostStep(boostVibrator)
        return true
    }
    /** 亮度手势缺少「修改系统设置」权限时弹窗引导授权（M62） */
    var showBrightnessPermDialog by remember { mutableStateOf(false) }

    LaunchedEffect(overlayText) {
        if (overlayText != null) {
            delay(800)
            overlayText = null
        }
    }
    // 识别完成/失败时给出 Toast 提示（在 UI 线程）
    LaunchedEffect(asrState) {
        when (val s = asrState) {
            is AsrState.Done -> android.widget.Toast.makeText(context, "字幕已生成：${s.cueCount} 行", android.widget.Toast.LENGTH_SHORT).show()
            is AsrState.Failed -> android.widget.Toast.makeText(context, "识别失败：${s.message}", android.widget.Toast.LENGTH_LONG).show()
            else -> {}
        }
    }
    // M64：续播提示 —— 刚按上次保存位置继续播放时 Toast 一次（「已从上次位置 0:05 继续播放」）
    LaunchedEffect(state.resumeNoticeMs) {
        state.resumeNoticeMs?.let { ms ->
            android.widget.Toast.makeText(context, "已从上次位置 ${formatBarTime(ms)} 继续播放", android.widget.Toast.LENGTH_SHORT).show()
            viewModel.clearResumeNotice()
        }
    }

    // 返回键：字幕/倍速/设置面板打开时先关面板；否则退出播放页回到打开视频前所在的页面
    // （播放单详情 / 最近播放列表由媒体库保留的状态决定，这里不再改动媒体库层级）
    val anyPanelOpen = showSubtitlePanel || showSpeedPanel
    BackHandler(enabled = anyPanelOpen) {
        showSubtitlePanel = false
        showSpeedPanel = false
    }
    BackHandler(enabled = !anyPanelOpen) {
        onBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.release()
            // 退出视频页时恢复默认方向（媒体库等页面保持竖屏/系统默认）
            // M62：亮度直接写系统亮度设置，退出视频页后保持（与系统同步，不再还原窗口亮度）
            runCatching { findActivity(context)?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        }
    }

    // 默认横屏播放：根据视频帧宽高自动决定横/竖屏（横向视频→横屏、竖向视频→竖屏；宽高未知时先按横屏）
    // 用户手动点过切换按钮后 autoOrientation=false，尊重用户选择直到切到下一个视频
    LaunchedEffect(state.hasMedia, state.autoOrientation, state.videoLandscape, isLandscape) {
        if (!state.hasMedia || !state.autoOrientation) return@LaunchedEffect
        val activity = findActivity(context) ?: return@LaunchedEffect
        val wantLandscape = state.videoLandscape ?: true
        val target = if (wantLandscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        if (activity.requestedOrientation != target) {
            runCatching { activity.requestedOrientation = target }
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            // ① 单击=控制栏显隐；双击=暂停/继续；长按=临时 2.0x 倍速（松手由下面的观察器恢复）
            .pointerInput(Unit) {
                detectTapGestures(
                    // M62：倍速抽屉/字幕面板打开时，画面上的单击/双击/长按全部让位，避免穿透
                    onTap = { if (!showSpeedPanel && !showSubtitlePanel) controlsVisible = !controlsVisible },
                    onDoubleTap = {
                        if (!showSpeedPanel && !showSubtitlePanel) {
                            viewModel.togglePause()
                            overlayText = if (viewModel.state.value.isPlaying) "暂停" else "播放"
                        }
                    },
                    onLongPress = { offset ->
                        // M71：长按进入倍速条 —— 先以当前常规固定倍速为起点（如 1.0x，不直接跳到 2x/4x）；
                        // 之后按住左右滑动按「位移」换档（见下方手势），松手恢复固定倍速。
                        if (!showSpeedPanel && !showSubtitlePanel && viewModel.beginBoost()) {
                            boostGesture.reset(offset.x, viewModel.state.value.boostSpeed.toFloat())
                            boostHaptic()
                        }
                    },
                )
            }
            // ② M71：长按倍速换档 —— 只在长按触发后、按住期间生效；按手指相对长按触发点的「横向位移」换档，
            // 与按下点在屏幕上的绝对位置无关（旧实现按「手指 x 在倍速条轨道上的比例」映射，按在右侧就会立刻跳到 4x）。
            // 每滑动 BOOST_STEP_DP(dp) 换一档 0.5x（0.5–4.0），到最左/最右停住；真正换档时微震动。松手/取消 → 恢复固定倍速。
            .pointerInput(Unit) {
                val stepPx = VideoPlayerViewModel.BOOST_STEP_DP * density
                awaitPointerEventScope {
                    var lastAppliedX = -1f
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) {
                            if (viewModel.state.value.boosting) viewModel.endBoost()
                            boostGesture.active = false
                            lastAppliedX = -1f
                            continue
                        }
                                        if (viewModel.state.value.boosting && boostGesture.active) {
                            val x = pressed.first().position.x
                            if (abs(x - lastAppliedX) > 2f) {
                                // 按「相对长按触发点的横向位移」换档（与手指绝对位置无关）；档位内抖动/到顶继续滑不改速
                                val steps = ((x - boostGesture.downX) / stepPx).toInt()
                                val speed = snapStop(boostGesture.startSpeed + steps * 0.5f)
                                val before = viewModel.state.value.boostSpeed.toFloat()
                                viewModel.setBoostSpeed(speed.toDouble())
                                // 只有真正换档（倍速变了）才微震动；空闲计时也只在真正换档时重置（见 setBoostSpeed）
                                if (viewModel.state.value.boostSpeed.toFloat() != before) boostHaptic()
                                lastAppliedX = x
                            }
                        }
                    }
                }
            }
            .pointerInput(Unit) {
                // 长按期间消费事件，避免被横滑 seek 手势当成拖动进度
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (viewModel.state.value.boosting) {
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
            }
            .pointerInput(Unit) {
                // M62：左半屏竖滑=系统亮度（写 Settings.System.SCREEN_BRIGHTNESS，与系统同步）、
                //      右半屏竖滑=系统媒体音量（AudioManager STREAM_MUSIC，0%–100%，不再出现 >100%）；面板打开时不响应
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        if (showSpeedPanel || showSubtitlePanel) {
                            gesture.side = null
                        } else {
                            gesture.side = if (offset.x < size.width / 2f) "bright" else "vol"
                            if (gesture.side == "bright") {
                                // 起始值 = 系统当前亮度（0–255）；自动亮度改过也以最新值为准
                                gesture.brightness = readSystemBrightness(context).toFloat()
                                gesture.lastWrittenBrightness = -1
                            } else {
                                // 起始值 = 系统当前媒体音量步进 / 最大步进（与系统音量同步）
                                gesture.volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
                                gesture.volumeMax = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                    .coerceAtLeast(1).toFloat()
                            }
                        }
                    },
                    onDragEnd = {
                        gesture.side = null
                        brightnessIndicator = null
                        volumeIndicator = null
                    },
                    onDragCancel = {
                        gesture.side = null
                        brightnessIndicator = null
                        volumeIndicator = null
                    },
                ) { _, dy ->
                    when (gesture.side) {
                        "bright" -> {
                            // 上滑变亮、下滑变暗（满屏高度 = 0–255 全量程）。M62：写入系统亮度（需「修改系统设置」权限）
                            if (!Settings.System.canWrite(context)) {
                                if (!showBrightnessPermDialog) showBrightnessPermDialog = true
                                return@detectVerticalDragGestures
                            }
                            val b = (gesture.brightness - dy / size.height * 255f).coerceIn(1f, 255f)
                            gesture.brightness = b
                            val bi = b.roundToInt().coerceIn(1, 255)
                            if (bi != gesture.lastWrittenBrightness) {
                                val wasAuto = runCatching {
                                    Settings.System.getInt(
                                        context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                                    ) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                                }.getOrDefault(false)
                                writeSystemBrightness(context, bi)
                                gesture.lastWrittenBrightness = bi
                                // 自动亮度下手动调亮度 → 已切换手动模式（与系统亮度条手动拖动一致），提示一次
                                if (wasAuto) {
                                    android.widget.Toast.makeText(context, "已切换为手动亮度（自动亮度已关闭）", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                            brightnessIndicator = (bi * 100f / 255f).roundToInt().coerceIn(1, 100)
                            volumeIndicator = null
                        }
                        "vol" -> {
                            // 上滑变大、下滑变小：直接调系统媒体音量（STREAM_MUSIC 的 0..最大步进），指示条按步进换算百分比（最高 100%）
                            val max = gesture.volumeMax.coerceAtLeast(1f)
                            val v = (gesture.volume - dy / size.height * max).coerceIn(0f, max)
                            gesture.volume = v
                            val step = v.roundToInt().coerceIn(0, max.toInt())
                            runCatching { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0) }
                            volumeIndicator = (step * 100f / max).roundToInt().coerceIn(0, 100)
                            brightnessIndicator = null
                        }
                    }
                }
            }
            .pointerInput(Unit) {
                // 横滑=拖动进度（M69：拖动中在进度条上方浮出「画面缩略预览 + 目标时间」卡片，进度条上标拖动前/后两点；
                // 不再显示画面中央大号时间；右侧时间文本保持原播放时间；面板打开时不响应）
                detectHorizontalDragGestures(
                    onDragStart = {
                        gesture.seek = 0f
                        gesture.seekStartMs = state.positionMs
                        gesture.seekActive = !showSpeedPanel && !showSubtitlePanel
                        if (gesture.seekActive) {
                            // 拖动时让底部进度条露出来（双点标记要画在进度条上）
                            controlsVisible = true
                            seekPreviewStartMs = state.positionMs
                        }
                    },
                    onDragEnd = {
                        val dur = state.durationMs
                        val target = seekPreviewMs
                        if (gesture.seekActive && abs(gesture.seek) > 20 && dur > 0) {
                            if (target != null) {
                                // M69：松手按「绝对目标位置」跳转，与预览卡片 / 拖动后点一致；
                                // 旧实现用相对 seekBy(seconds) —— 播放中拖动时，拖动期间播放仍在前进，
                                // 落点会比预览多走「拖动时长」那一段；改为绝对 seek 后落点 = 预览目标。
                                viewModel.seekToFraction((target.toFloat() / dur.toFloat()).coerceIn(0f, 1f))
                            } else {
                                val seconds =
                                    (gesture.seek / size.width * dur / 1000.0 * 2).toInt()
                                viewModel.seekBy(seconds.toDouble())
                            }
                        }
                        gesture.seek = 0f
                        gesture.seekActive = false
                        seekPreviewMs = null
                        seekPreviewStartMs = null
                    },
                    onDragCancel = {
                        gesture.seek = 0f
                        gesture.seekActive = false
                        seekPreviewMs = null
                        seekPreviewStartMs = null
                    },
                ) { _, dragAmount ->
                    if (!gesture.seekActive) return@detectHorizontalDragGestures
                    gesture.seek += dragAmount
                    val dur = state.durationMs
                    if (dur > 0) {
                        val seconds = gesture.seek / size.width * dur / 1000.0 * 2
                        seekPreviewMs = (gesture.seekStartMs + (seconds * 1000).toLong()).coerceIn(0L, dur)
                    }
                }
            },
    ) {
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) = viewModel.attachSurface(holder.surface)
                        override fun surfaceChanged(holder: SurfaceHolder, f: Int, w: Int, h: Int) = viewModel.resizeSurface(w, h)
                        override fun surfaceDestroyed(holder: SurfaceHolder) = viewModel.detachSurface()
                    })
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // 夜间模式：画面加暗色遮罩降低亮度（放在视频层之上、字幕/控件之下，字幕与控件保持明亮）
        if (state.nightMode) {
            Box(Modifier.fillMaxSize().background(Color(0x73000000)))
        }

        // 字幕叠加层：AI 生成字幕按当前播放时间显示在画面下方（libmpv sub-add 也会渲染，这里兜底保证可见）
        val cue = viewModel.subtitleAt(state.positionMs)
        if (state.subtitleVisible && cue != null && !showSubtitlePanel) {
            // 字幕贴视频画面底边：竖屏时画面按 16:9 居中（上下黑边），横屏时贴屏幕底部。
            // M71：用户反馈「显示视频信息（控制栏）时字幕过高，可以再往下贴近进度条一点」——
            // 横屏控制栏可见时 bottomPad 96dp → 42dp（字幕下缘落在底部控制栏「播放/进度条/时间」这一行的正上方约 16dp，
            // 不压进度条也不碰右下角时间文字——字幕居中、时间和按钮都在最右侧）；隐藏控制栏时保持 28dp。
            val landscape = maxWidth > maxHeight
            val videoH = if (landscape) maxHeight else minOf(maxWidth * 9f / 16f, maxHeight)
            val bottomPad = if (landscape) {
                if (controlsVisible) 42.dp else 28.dp
            } else {
                (maxHeight - videoH) / 2f + 10.dp
            }
            Text(
                cue.text,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 24.dp, end = 24.dp, bottom = bottomPad)
                    .background(Color(0x99000000), RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }

        overlayText?.let {
            Text(
                it,
                color = Color.White,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        // ---- M69：拖动进度预览卡片（仿参考图逻辑，不套用其配色）----
        // 不再在画面中央显示大号「当前时间 + [-剩余]」；改为在进度条上方、随目标点横向浮出
        // 「圆角视频缩略画面（目标时间处的帧）+ 画面底部居中的目标时间」卡片；
        // 进度条上同时显示「拖动前点」（白环）和「拖动后点」（蓝点）；右侧时间文本保持显示原时间。
        // M71：卡片改用 PreviewFrameSource（同一个 MediaMetadataRetriever 复用 + 拖动中同步取帧），
        // 不再因每次拖动都重新 setDataSource/首帧解码而被「全黑占位底」盖住；取帧显示出来之前用视频主画面当占位（不再是一块黑底）。
        seekPreviewMs?.let { target ->
            val dur = state.durationMs
            if (dur > 0) {
                val density = LocalDensity.current
                val frac = (target.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                val dotR = with(density) { 4.5.dp.toPx() }
                val barLeft = seekBarGeo.left
                val barW = seekBarGeo.width
                val barTop = seekBarGeo.top
                val usable = (barW - 2f * dotR).coerceAtLeast(1f)
                val targetX = barLeft + dotR + usable * frac
                val screenW = with(density) { maxWidth.toPx() }
                val cardWpx = with(density) { SEEK_CARD_W.toPx() }
                val cardHpx = with(density) { SEEK_CARD_H.toPx() }
                val gapPx = with(density) { 10.dp.toPx() }
                val marginPx = with(density) { 8.dp.toPx() }
                // 右侧留出竖排月亮/循环图标的列宽，卡片不遮住它们
                val reservedRight = with(density) { 56.dp.toPx() }
                val maxLeft = (screenW - reservedRight - marginPx - cardWpx).coerceAtLeast(marginPx)
                val leftPx = (targetX - cardWpx / 2f).coerceIn(marginPx, maxLeft)
                val topPx = (barTop - gapPx - cardHpx).coerceAtLeast(marginPx)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) },
                ) {
                    SeekPreviewCard(uri = previewUri, targetMs = target, source = previewSource)
                }
            }
        }

        // ---- M61：竖直滑动手势指示条（仿参考图：百分比在上 → 竖条（下段蓝色填充）→ 图标在下）----
        // 左半屏调亮度 → 指示条显示在屏幕右侧；右半屏调音量 → 指示条显示在屏幕左侧；两者左右对称。
        // M62：指示条改小（宽 64dp、竖条 112dp 高）并整体下移，避开左上角标题（左侧音量条不再压住标题）；
        // 同时左右各内收 64dp（仍镜像对称），避开右下角新增的月亮/循环图标列（M62b 真机发现亮度条与月亮/循环图标重叠后调整）
        brightnessIndicator?.let { pct ->
            VerticalAdjustIndicator(
                percent = pct,
                volume = false,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 64.dp, top = 24.dp),
            )
        }
        volumeIndicator?.let { pct ->
            VerticalAdjustIndicator(
                percent = pct,
                volume = true,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 64.dp, top = 24.dp),
            )
        }

        // 长按倍速条（M67 仿参考图紧凑版：深黑药丸胶囊 ~320×54dp，上方 8 档小标签+细线圆点，下方「▶ 2.0x Speed Playing」小字；贴在顶部栏下方）
        // M71：用户反馈「长按倍速触发一段时间没切换倍速后，MX Player 会让切换倍速的进度条样式变成图三那样」——
        // 空闲 idleOnly（长按后 1.2s 没换过档）时，胶囊收成更小更矮的深黑小药丸：
        // 不再显示 8 档刻度/细线，只留「▶ 1.0x」单行文字横向居中；再次滑动真正换档时恢复刻度胶囊。样式见 BoostSpeedBar。
        if (state.boosting) {
            BoostSpeedBar(
                speed = state.boostSpeed.toFloat(),
                idleOnly = state.boostIdle,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 22.dp),
            )
        }

        if (controlsVisible) {
            Column(Modifier.fillMaxSize()) {
                // ---------- 顶栏（透明无蒙层）：返回 + 标题 ----------
                // M68：标题行整体上提（用户反馈视频标题行离顶部太远）——
                // 顶部内边距 = 状态栏高度 - 10dp（不再用 statusBarsPadding 全额），并把返回 IconButton
                // 由默认 48dp 收紧到 40dp，使标题行更贴近状态栏（状态栏时钟/信号/电量图标不被遮挡）。
                val statusTopForTitle = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                val titleBarTopPad = (statusTopForTitle - 10.dp).coerceAtLeast(0.dp)
                Row(
                    Modifier.fillMaxWidth()
                        .padding(top = titleBarTopPad)
                        .padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            "返回", tint = Color.White, modifier = Modifier.size(24.dp),
                        )
                    }
                    Text(
                        state.title,
                        color = Color.White,
                        maxLines = 1,
                        style = MaterialTheme.typography.titleSmall.copy(
                            shadow = Shadow(Color(0xB3000000), Offset(0f, 1.5f), 4f),
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }
                // ---------- M62：右下角竖排两个图标（按参考图：月亮在上、循环方式在下，位于底部控制栏右缘上方）----------
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 10.dp, bottom = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // 月亮图标：蓝光填充 = 已开启夜间模式（点按切换，持久化）
                        IconButton(
                            onClick = { viewModel.toggleNightMode() },
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                Icons.Default.DarkMode,
                                contentDescription = if (state.nightMode) "夜间模式：开" else "夜间模式：关",
                                tint = if (state.nightMode) VideoAccent else Color.White,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        // 循环方式图标：图标随状态切换（不循环=Repeat 白 / 单个循环=RepeatOne 蓝 / 列表循环=Repeat 蓝 / 随机循环=Shuffle 蓝）
                        IconButton(
                            onClick = { viewModel.cycleLoopMode() },
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                loopModeIcon(state.loopMode),
                                contentDescription = "循环方式：${state.loopMode.label}",
                                tint = if (state.loopMode == VideoLoopMode.OFF) Color.White else VideoAccent,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }
                // ---------- 底部控制栏（仿 B 站单行样式，透明无蒙层）----------
                // M62 按参考图布局：[播放/暂停] [进度条] [00:00/00:00] [设置⚙（留空占位，无功能）] [字幕] [倍速（直接显示当前倍速）] [横竖屏切换]
                // 固定倍速 → 点击从右侧拉出抽屉（SpeedDrawer）；夜间模式 / 循环方式 → 右下角竖排图标；无 ±10s 按钮、无弹幕
                Row(
                    Modifier.fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 4.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { viewModel.togglePause() }, modifier = Modifier.size(42.dp)) {
                        Icon(
                            if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            "播放/暂停", tint = Color.White, modifier = Modifier.size(32.dp),
                        )
                    }
                    VideoProgressBar(
                        positionMs = state.positionMs,
                        durationMs = state.durationMs,
                        onSeek = { fraction -> viewModel.seekToFraction(fraction) },
                        onDragPreview = { targetMs, startMs ->
                            seekPreviewMs = targetMs
                            seekPreviewStartMs = startMs
                        },
                        dragTargetMs = seekPreviewMs,
                        dragStartMs = seekPreviewStartMs,
                        geo = seekBarGeo,
                        modifier = Modifier.weight(1f).height(40.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "${formatBarTime(state.positionMs)}/${formatBarTime(state.durationMs)}",
                        color = Color.White,
                        maxLines = 1,
                        style = MaterialTheme.typography.labelMedium.copy(
                            shadow = Shadow(Color(0xB3000000), Offset(0f, 1.5f), 4f),
                        ),
                    )
                    // 留空的设置 icon（M62：原设置项已全部抽到控制栏/抽屉；⚙ 按参考图保留为占位，暂无功能）
                    IconButton(onClick = {}, modifier = Modifier.size(40.dp)) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = "设置（留空占位）",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    // 字幕 icon：蓝色填充 = 字幕开启（字幕和月亮图标同理）；点按打开字幕面板（AI 识别 / 显示开关 / 删除）
                    IconButton(
                        onClick = { showSpeedPanel = false; showSubtitlePanel = true },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            Icons.Default.Subtitles,
                            contentDescription = if (state.subtitleVisible) "字幕：开" else "字幕：关",
                            tint = if (state.subtitleVisible) VideoAccent else Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    // 倍速：具体倍速直接显示在原倍速 icon 的位置（当前固定倍速文本）；点击从右侧拉出倍速抽屉
                    Box(
                        modifier = Modifier
                            .height(40.dp)
                            .widthIn(min = 46.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showSubtitlePanel = false; showSpeedPanel = true }
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            formatFixedSpeed(state.speed.toFloat()),
                            color = if (abs(state.speed - 1.0) > 0.001) VideoAccent else Color.White,
                            maxLines = 1,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                shadow = Shadow(Color(0xB3000000), Offset(0f, 1.5f), 4f),
                            ),
                        )
                    }
                    // 横竖屏切换：固定在控制栏最右侧（整行右内边距 8dp，避开系统右缘手势区）
                    IconButton(
                        onClick = {
                            val activity = findActivity(context)
                            activity?.requestedOrientation = if (isLandscape) {
                                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            }
                            // 手动切换后不再按视频内容自动改方向（切到下一个视频时恢复自动）
                            viewModel.setAutoOrientation(false)
                        },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            Icons.Default.ScreenRotation,
                            contentDescription = if (isLandscape) "切换为竖屏" else "切换为横屏",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
        }

        // ---------- 面板共用的「点空白处关闭」遮罩（M61/M62）----------
        // 面板打开时，遮罩盖住整屏（面板本体绘制在遮罩之上）：
        // 点空白处只关闭该面板，且遮罩拦截所有触摸，不再穿透到视频页触发单击/双击/横竖滑。
        val scrimInteraction = remember { MutableInteractionSource() }

        // ---------- 字幕面板（底部弹出；由底部控制栏「字幕」icon 打开）----------
        if (showSubtitlePanel) {
            Box(
                Modifier.fillMaxSize().background(Color(0x73000000)).clickable(
                    interactionSource = scrimInteraction, indication = null,
                ) { showSubtitlePanel = false },
            )
            SubtitlePanel(
                viewModel = viewModel,
                state = state,
                asrState = asrState,
                onDismiss = { showSubtitlePanel = false },
                onCloseAll = { showSubtitlePanel = false; controlsVisible = true },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        // ---------- 倍速抽屉（M62：点击倍速文字 → 从屏幕右侧滑出；选择后收回，或点左侧空白处收回）----------
        if (showSpeedPanel) {
            Box(
                Modifier.fillMaxSize().background(Color(0x73000000)).clickable(
                    interactionSource = scrimInteraction, indication = null,
                ) { showSpeedPanel = false },
            )
        }
        AnimatedVisibility(
            visible = showSpeedPanel,
            enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            SpeedDrawer(
                current = state.speed.toFloat(),
                landscape = isLandscape,
                onPick = { v ->
                    viewModel.setSpeed(v.toDouble())
                    showSpeedPanel = false
                },
            )
        }

        // ---------- 亮度权限引导（M62：亮度手势写系统亮度，需「修改系统设置」权限）----------
        if (showBrightnessPermDialog) {
            AlertDialog(
                onDismissRequest = { showBrightnessPermDialog = false },
                title = { Text("需要「修改系统设置」权限") },
                text = {
                    Text("左半屏滑动调节的是系统亮度，需要允许 XPlayer「修改系统设置」。\n\n点「去授权」后在系统页面打开「允许修改系统设置」，返回视频页即可继续用左侧滑动调节系统亮度。")
                },
                confirmButton = {
                    TextButton(onClick = {
                        showBrightnessPermDialog = false
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_WRITE_SETTINGS,
                                    Uri.parse("package:${context.packageName}"),
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }) { Text("去授权") }
                },
                dismissButton = {
                    TextButton(onClick = { showBrightnessPermDialog = false }) { Text("取消") }
                },
            )
        }
    }
}

/** 控制栏时间显示：与 B 站一致的两位分钟 "00:03"（超过 1 小时为 "1:02:03"） */
private fun formatBarTime(ms: Long): String {
    if (ms <= 0) return "00:00"
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

/** 固定倍速显示：1.0 -> "1.0x"；M70：0.25 -> "0.25x"（其余一位小数） */
private fun formatFixedSpeed(v: Float): String =
    if (abs(v - 0.25f) < 0.01f) "0.25x" else String.format(Locale.US, "%.1fx", v)

/** M69：拖动进度预览卡片的尺寸（见 SeekPreviewCard） */
private val SEEK_CARD_W = 200.dp
private val SEEK_CARD_H = 112.dp

/** M69：进度条几何（屏幕坐标），用于把拖动预览卡片定位到目标点正上方 */
private class SeekBarGeo {
    var left = 0f
    var top = 0f
    var width = 1f
    var height = 1f
}

/**
 * M71：拖动进度预览的帧源。
 * M69 的实现每次 `targetMs` 变化都新建 `MediaMetadataRetriever` + `setDataSource` + `getFrameAtTime`，
 * 拖动中被不停取消的 LaunchedEffect 与首帧解码延迟叠在一起，「预览卡片」长时间只剩深色占位底（全黑）；
 * 现改为：同一个视频只打开一次 retriever（主线程同步取帧，见 [SeekPreviewCard]），拖动中按 targetMs 取帧；
 * 取不到帧时返回 null，卡片只显示深色底 + 目标时间（不会崩；解码失败通常说明该 Uri 不可读/非视频）。
 */
private class PreviewFrameSource {
    private var uri: Uri? = null
    private var retriever: MediaMetadataRetriever? = null

    @Synchronized
    private fun ensure(context: Context, uri: Uri): MediaMetadataRetriever {
        val existing = retriever
        if (existing != null && this.uri == uri) return existing
        runCatching { existing?.release() }
        val mmr = MediaMetadataRetriever()
        mmr.setDataSource(context, uri)
        this.uri = uri
        retriever = mmr
        return mmr
    }

    /** 取 targetMs（毫秒）处的帧；失败返回 null（调用方显示占位/时间） */
    @Synchronized
    fun frameAt(context: Context, uri: Uri?, targetMs: Long, maxWidth: Int = 640): ImageBitmap? {
        if (uri == null) return null
        return runCatching {
            val mmr = ensure(context, uri)
            val bmp = mmr.getScaledFrameAtTime(targetMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, maxWidth, maxWidth * 9 / 16) ?: return null
            bmp.asImageBitmap()
        }.getOrNull()
    }

    @Synchronized
    fun release() {
        runCatching { retriever?.release() }
        retriever = null
        uri = null
    }
}

/**
 * M69：拖动进度预览卡片（仿参考图逻辑，不套用其配色）：
 * 圆角视频缩略帧（目标时间处）+ 画面底部居中的目标时间文字（如 00:03）。
 * 由 VideoScreen 定位在进度条上方、随目标点横向移动；目标时间只在这里显示（不再显示中央大号时间 / [-剩余]）。
 * M71：改用共享的 [PreviewFrameSource]：拖动中同步取帧（主线程，带超时兜底），不再每次新建 retriever / 异步重解码；
 * 取帧失败/超时只保留深色底 + 目标时间，不崩；正常情况下卡片出现的第一帧就带画面。
 */
@Composable
private fun SeekPreviewCard(
    uri: Uri?,
    targetMs: Long,
    source: PreviewFrameSource,
) {
    val context = LocalContext.current
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    // 同步取帧：拖动本身就在主线程的触摸事件里，主线程取帧保证卡片出现的那一帧就带上画面；
    // 仍放 LaunchedEffect 里以便 uri 变化时重建，并在取帧失败时退回深色占位。
    LaunchedEffect(uri, targetMs) {
        if (uri == null) {
            frame = null
            return@LaunchedEffect
        }
        val bmp = withTimeoutOrNull(220L) {
            withContext(Dispatchers.Main) {
                runCatching { source.frameAt(context, uri, targetMs) }.getOrNull()
            }
        }
        frame = bmp
    }
    Box(
        modifier = Modifier
            .size(SEEK_CARD_W, SEEK_CARD_H)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xCC000000)),
    ) {
        frame?.let { img ->
            Image(
                bitmap = img,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // 画面底部居中的目标时间（预览时间伴随预览画面）
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 6.dp)
                .background(Color(0x99000000), RoundedCornerShape(4.dp))
                .padding(horizontal = 6.dp, vertical = 1.dp),
        ) {
            Text(
                formatBarTime(targetMs),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

/**
 * 视频进度条（仿 B 站控制栏细线样式）：透明底、半透明白色细轨道 + 白色已播放段 + 白色小圆点滑块；
 * 支持点击任意位置跳转、按住水平拖动（松手时跳转到对应位置）。
 * M69：拖动中不再把滑块移到目标位置，而是保留原位置并画两个点 —— 「拖动前点」（白色空心圆环，原位置）
 * 与「拖动后点」（蓝色实心圆点，目标位置）；已播放段仍按拖动前（原）位置填充，右侧时间文本也不变；
 * 目标时间与画面缩略图由上层 SeekPreviewCard 显示。拖动状态由上层 seekPreviewMs/seekPreviewStartMs 传入，
 * 因此画面横滑（不按进度条）时进度条上同样显示双点。
 */
@Composable
private fun VideoProgressBar(
    positionMs: Long,
    durationMs: Long,
    onSeek: (Float) -> Unit,
    onDragPreview: (targetMs: Long?, startMs: Long?) -> Unit = { _, _ -> },
    dragTargetMs: Long? = null,
    dragStartMs: Long? = null,
    geo: SeekBarGeo? = null,
    modifier: Modifier = Modifier,
) {
    var dragTargetFraction by remember { mutableStateOf<Float?>(null) }
    val curPos by rememberUpdatedState(positionMs)
    val realFraction = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    fun fracOf(ms: Long): Float = if (durationMs > 0) (ms.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val targetFraction = dragTargetMs?.let { fracOf(it) }
    val startFraction = dragStartMs?.let { fracOf(it) }
    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                val g = geo ?: return@onGloballyPositioned
                val pos = coords.positionInRoot()
                g.left = pos.x
                g.top = pos.y
                g.width = coords.size.width.toFloat()
                g.height = coords.size.height.toFloat()
            }
            .pointerInput(durationMs) {
                if (durationMs <= 0) return@pointerInput
                detectTapGestures { offset ->
                    onSeek((offset.x / size.width).coerceIn(0f, 1f))
                }
            }
            .pointerInput(durationMs) {
                if (durationMs <= 0) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val f = (offset.x / size.width).coerceIn(0f, 1f)
                        dragTargetFraction = f
                        // M69：目标位置 + 拖动前位置（当前播放位置）交给上层 → 预览卡片与双点
                        onDragPreview((f * durationMs).toLong(), curPos)
                    },
                    onDragEnd = {
                        dragTargetFraction?.let { onSeek(it) }
                        dragTargetFraction = null
                        onDragPreview(null, null)
                    },
                    onDragCancel = {
                        dragTargetFraction = null
                        onDragPreview(null, null)
                    },
                ) { change, _ ->
                    val f = (change.position.x / size.width).coerceIn(0f, 1f)
                    dragTargetFraction = f
                    onDragPreview((f * durationMs).toLong(), curPos)
                    change.consume()
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cy = size.height / 2f
            val trackH = 3.dp.toPx()
            val dotR = 4.5.dp.toPx()
            val maxX = (size.width - dotR).coerceAtLeast(dotR)
            fun px(f: Float): Float = dotR + (maxX - dotR) * f.coerceIn(0f, 1f)
            // 底轨（半透明白）
            drawRoundRect(
                color = Color(0x66FFFFFF),
                topLeft = Offset(0f, cy - trackH / 2f),
                size = Size(size.width, trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
            )
            if (targetFraction != null) {
                // ===== M69 拖动中：已播放段停在「拖动前（原）位置」 =====
                val startF = startFraction ?: realFraction
                val sx = px(startF)
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(0f, cy - trackH / 2f),
                    size = Size(sx, trackH),
                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
                )
                // 拖动前点（原位置）：白色空心圆环
                drawCircle(color = Color.White, radius = dotR + 2.6.dp.toPx(), center = Offset(sx, cy))
                drawCircle(color = Color(0xEE111111), radius = dotR + 0.6.dp.toPx(), center = Offset(sx, cy))
                // 拖动后点（目标位置）：白边 + 浅蓝实心 + 深心（与参考图里的「目标点」对应）
                val tx = px(targetFraction)
                drawCircle(color = Color.White, radius = dotR + 3.2.dp.toPx(), center = Offset(tx, cy))
                drawCircle(color = VideoAccent, radius = dotR + 2.0.dp.toPx(), center = Offset(tx, cy))
                drawCircle(color = Color(0xFF0A0B0D), radius = 2.2.dp.toPx(), center = Offset(tx, cy))
            } else {
                // 平时：已播放段（白）+ 当前位置小圆点（白）
                val x = px(realFraction)
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(0f, cy - trackH / 2f),
                    size = Size(x, trackH),
                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
                )
                drawCircle(color = Color.White, radius = dotR, center = Offset(x, cy))
            }
        }
    }
}

/** M62：高亮蓝（夜间模式/循环方式/字幕开启时的图标与倍速文字用） */
private val VideoAccent = Color(0xFF7CC4FF)

/** M62：循环方式图标 —— 不循环=Repeat（白） / 列表循环=Repeat（蓝） / 单个循环=RepeatOne（蓝） / 随机循环=Shuffle（蓝） */
private fun loopModeIcon(mode: VideoLoopMode): ImageVector = when (mode) {
    VideoLoopMode.OFF, VideoLoopMode.ALL -> Icons.Default.Repeat
    VideoLoopMode.ONE -> Icons.Default.RepeatOne
    VideoLoopMode.RANDOM -> Icons.Default.Shuffle
}

/**
 * M62：倍速抽屉（从屏幕右侧滑出，仿参考图）：
 * - 竖排 8 档固定倍速（0.5x–4.0x，每 0.5x 一档），当前倍速蓝色高亮，其余半透明浅色卡片；
 * - 点选某档 → 立即生效并收回抽屉（onPick 内 setSpeed + 关闭）；点左侧空白遮罩 / 返回键也会收回；
 * - 打开抽屉不暂停视频；打开期间画面手势全部让位；与长按临时倍速互不冲突（松手恢复此固定倍速）。
 */
@Composable
private fun SpeedDrawer(
    current: Float,
    landscape: Boolean,
    onPick: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxHeight().width(if (landscape) 270.dp else 236.dp),
        color = Color(0xF2141B23),
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = if (landscape) 6.dp else 20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // M70：固定倍速档位 8 → 9 档（新增 0.25x）；横屏抽屉高度有限，略收紧项高/间距让 9 档全部可见
            val itemH = if (landscape) 30.dp else 52.dp
            val gap = if (landscape) 1.dp else 8.dp
            val stops = VideoPlayerViewModel.FIXED_SPEED_STOPS
            stops.forEachIndexed { i, v ->
                val active = abs(v - current) < 0.01f
                Surface(
                    onClick = { onPick(v.toFloat()) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) VideoAccent else Color(0x2EFFFFFF),
                    contentColor = if (active) Color(0xFF062033) else Color(0xFFEAF1F8),
                    modifier = Modifier.fillMaxWidth().height(itemH),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            formatFixedSpeed(v.toFloat()),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                }
                if (i != stops.lastIndex) Spacer(Modifier.height(gap))
            }
        }
    }
}

@Composable
private fun SubtitlePanel(
    viewModel: VideoPlayerViewModel,
    state: VideoUiState,
    asrState: AsrState,
    onDismiss: () -> Unit,
    onCloseAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val busy = asrState is AsrState.LoadingModel || asrState is AsrState.ExtractingAudio || asrState is AsrState.Recognizing
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color(0xF216202B),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        tonalElevation = 3.dp,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Subtitles, contentDescription = null, tint = Color(0xFF7CC4FF), modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("字幕", color = Color(0xFFE4EDF6), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onCloseAll) { Icon(Icons.Default.Close, contentDescription = "关闭", tint = Color(0xFF9FB3C8)) }
            }
            val cues = state.subtitleCues
            when {
                busy -> {
                    val (label, prog, partial) = when (asrState) {
                        is AsrState.LoadingModel -> Triple("正在加载离线语音模型…", -1f, "")
                        is AsrState.ExtractingAudio -> Triple("正在提取音轨…", asrState.progress, "")
                        is AsrState.Recognizing -> Triple("正在识别语音并生成字幕…", asrState.progress, asrState.partial)
                        else -> Triple("", -1f, "")
                    }
                    Text(label, color = Color(0xFFCDE8FF), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    if (prog >= 0f) {
                        LinearProgressIndicator(
                            progress = { prog },
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                            color = Color(0xFF7CC4FF),
                            trackColor = Color(0xFF2B3A4C),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text("${(prog * 100).toInt()}%", color = Color(0xFF9FB3C8), style = MaterialTheme.typography.labelSmall)
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                            color = Color(0xFF7CC4FF),
                            trackColor = Color(0xFF2B3A4C),
                        )
                    }
                    if (partial.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(partial, color = Color(0xFFE4EDF6), style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { viewModel.cancelAsr() }) { Text("取消识别", color = Color(0xFF7CC4FF)) }
                    }
                }
                cues.isNotEmpty() -> {
                    Text(
                        "已生成 ${cues.size} 行字幕（离线识别 · 已缓存）",
                        color = Color(0xFF9FB3C8),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("显示字幕", color = Color(0xFFE4EDF6), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        androidx.compose.material3.Switch(
                            checked = state.subtitleVisible,
                            onCheckedChange = { viewModel.setSubtitleVisible(it) },
                            colors = androidx.compose.material3.SwitchDefaults.colors(
                                checkedThumbColor = Color(0xFF04263D),
                                checkedTrackColor = Color(0xFF7CC4FF),
                                uncheckedThumbColor = Color(0xFF9FB3C8),
                                uncheckedTrackColor = Color(0xFF2B3A4C),
                            ),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 150.dp).verticalScroll(rememberScrollState()),
                    ) {
                        cues.take(40).forEach { c ->
                            val active = state.subtitleVisible && state.positionMs in c.startMs..(c.endMs + 300)
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                Text(
                                    formatDuration(c.startMs),
                                    color = if (active) Color(0xFF7CC4FF) else Color(0xFF9FB3C8),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.width(44.dp),
                                )
                                Text(
                                    c.text,
                                    color = if (active) Color(0xFF7CC4FF) else Color(0xFFE4EDF6),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { viewModel.deleteSubtitles() }) { Text("删除字幕", color = Color(0xFF9FB3C8)) }
                        Spacer(Modifier.width(4.dp))
                        TextButton(onClick = { viewModel.generateSubtitles() }) { Text("重新识别", color = Color(0xFF7CC4FF)) }
                        Spacer(Modifier.width(4.dp))
                        TextButton(onClick = onDismiss) { Text("完成", color = Color(0xFF7CC4FF)) }
                    }
                }
                asrState is AsrState.Failed -> {
                    Text("识别失败", color = Color(0xFFFFB4AB), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(asrState.message, color = Color(0xFF9FB3C8), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = onDismiss) { Text("关闭", color = Color(0xFF9FB3C8)) }
                        Spacer(Modifier.width(4.dp))
                        TextButton(onClick = { viewModel.generateSubtitles() }) { Text("重试", color = Color(0xFF7CC4FF)) }
                    }
                }
                else -> {
                    Text(
                        "本视频还没有字幕。点击下方按钮，用内置离线中文语音模型自动识别视频语音并生成字幕（离线本地识别，不联网；通常几秒到几十秒，取决于视频长度与设备性能，首次使用需先解压模型）。",
                        color = Color(0xFF9FB3C8),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = onDismiss) { Text("关闭", color = Color(0xFF9FB3C8)) }
                        Spacer(Modifier.width(4.dp))
                        TextButton(onClick = { viewModel.generateSubtitles() }) { Text("AI 识别字幕", color = Color(0xFF7CC4FF)) }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

// ============ 长按倍速条（0.5x 分段档位） ============
/** 分段倍速档位：每 0.5x 一档，共 8 档（0.5 / 1.0 / 1.5 / 2.0 / 2.5 / 3.0 / 3.5 / 4.0） */
private val BOOST_STOPS = listOf(0.5f, 1.0f, 1.5f, 2.0f, 2.5f, 3.0f, 3.5f, 4.0f)

/** 倍速显示：0.5 -> "0.5x"，1.0 -> "1.0x"，2.0 -> "2.0x"，4.0 -> "4.0x" */
private fun formatBoost(v: Float): String = String.format(Locale.US, "%.1fx", v)

/** 吸附到最近的 0.5x 档位 */
private fun snapStop(v: Float): Float {
    var best = BOOST_STOPS.first()
    var bestD = Float.MAX_VALUE
    for (s in BOOST_STOPS) {
        val d = abs(s - v)
        if (d < bestD) { bestD = d; best = s }
    }
    return best
}

/**
 * 长按倍速条（0.5x 分段档位）：
 * 半透明深黑药丸胶囊；上排 8 个刻度标签 0.5x / 1.0x / 1.5x / 2.0x / 2.5x / 3.0x / 3.5x / 4.0x，
 * 每个档位一个圆点（当前档位为浅蓝大圆点 + 深色圆心，其余白色小圆点），已选部分滑轨更亮；
 * 下排当前倍速浅蓝高亮 + 白色「 Speed Playing」（如「1.0x Speed Playing」）。
 * M71：本组件不再接收任何触摸（换档由全屏长按手势按「相对位移」驱动，避免手指落在倍速条上时按绝对 x 跳档）；
 * 空闲状态（[idleOnly] = true：长按后一段时间没换档，仿 MX Player 图三）时收成小药丸：
 * 28dp 高、纯深黑全圆角、只显示「▶ 1.0x」一行居中文字（无刻度、无细线），宽随文字自适应（最小 88dp）；再次滑动换档恢复刻度胶囊。
 */
@Composable
private fun BoostSpeedBar(
    speed: Float,
    idleOnly: Boolean,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val accent = Color(0xFF7CC4FF)
    val barBg = Color(0xE60A0B0D)
    val trackRest = Color(0xFF8A8A8A)
    val curStyle = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    val restStyle = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium)
    // 空闲小药丸（图三式）：更矮更小，单行「▶ 1.0x」
    if (idleOnly) {
        val triLayout = measurer.measure("▶ ", restStyle.copy(color = Color(0xFFDADADA), fontSize = 9.sp))
        val curLayout = measurer.measure(formatBoost(speed), curStyle.copy(color = accent, fontSize = 11.sp))
        val totalW = triLayout.size.width + curLayout.size.width
        val pillW = with(density) { (totalW + 2.dp.toPx() + 22.dp.toPx()).coerceAtLeast(88.dp.toPx()) }
        Canvas(
            modifier = modifier
                .width(with(density) { pillW.toDp() })
                .height(28.dp),
        ) {
            val w = size.width
            val h = size.height
            drawRoundRect(
                color = barBg,
                size = Size(w, h),
                cornerRadius = CornerRadius(h / 2f, h / 2f),
            )
            val startX = (w - totalW) / 2f
            val baseY = (h - curLayout.size.height) / 2f
            drawText(triLayout, topLeft = Offset(startX, baseY + (curLayout.size.height - triLayout.size.height) / 2f))
            drawText(curLayout, topLeft = Offset(startX + triLayout.size.width, baseY))
        }
        return
    }
    val barWdp = 320.dp
    val barH = 54.dp
    val padH = with(density) { 15.dp.toPx() }
    val trackInset = with(density) { 11.dp.toPx() }
    val trackY = with(density) { 30.dp.toPx() }
    val labelY = with(density) { 5.dp.toPx() }
    val labelStyle = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Medium)

    Canvas(
        modifier = modifier
            .width(barWdp)
            .height(barH),
    ) {
        val w = size.width
        val h = size.height
        // 圆角胶囊背景（深黑半透明、全药丸形圆角；M67 仿参考图：紧凑悬浮，不再撑满屏宽/不再 140dp 高）
        drawRoundRect(
            color = barBg,
            size = Size(w, h),
            cornerRadius = CornerRadius(h / 2f, h / 2f),
        )
        val tl = padH + trackInset
        val tr = w - padH - trackInset
        val tw = (tr - tl).coerceAtLeast(1f)
        val ty = trackY
        val trackH = 2.dp.toPx()
        // 滑轨底色（细灰线）
        drawRoundRect(
            color = trackRest.copy(alpha = 0.85f),
            topLeft = Offset(tl, ty - trackH / 2),
            size = Size(tw, trackH),
            cornerRadius = CornerRadius(trackH / 2, trackH / 2),
        )
        // 每个档位的 x 坐标（8 档等距）
        fun stopX(v: Float): Float {
            val idx = BOOST_STOPS.indexOf(v).coerceAtLeast(0)
            return tl + tw * idx / (BOOST_STOPS.size - 1)
        }
        val activeIdx = BOOST_STOPS.indices.minByOrNull { abs(BOOST_STOPS[it] - speed) } ?: 0
        val activeX = stopX(BOOST_STOPS[activeIdx])
        // 已选部分（从最左到当前档位，亮白细线）
        drawRoundRect(
            color = Color(0xFFEDEDED),
            topLeft = Offset(tl, ty - trackH / 2),
            size = Size((activeX - tl).coerceAtLeast(0f), trackH),
            cornerRadius = CornerRadius(trackH / 2, trackH / 2),
        )
        // 各档位小圆点 + 上方小标签（当前档：蓝色大圆点带深色圆心 + 蓝色标签）
        for ((i, v) in BOOST_STOPS.withIndex()) {
            val x = stopX(v)
            val active = i == activeIdx
            if (active) {
                drawCircle(color = accent, radius = 6.0.dp.toPx(), center = Offset(x, ty))
                drawCircle(color = Color(0xFF0A0B0D), radius = 2.0.dp.toPx(), center = Offset(x, ty))
            } else {
                drawCircle(color = Color.White.copy(alpha = 0.92f), radius = 2.0.dp.toPx(), center = Offset(x, ty))
            }
            val layout = measurer.measure(
                formatBoost(v),
                (if (active) curStyle.copy(fontWeight = FontWeight.Bold) else labelStyle).copy(
                    color = if (active) accent else Color.White,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                ),
            )
            val lx = (x - layout.size.width / 2f).coerceIn(2.dp.toPx(), w - layout.size.width - 2.dp.toPx())
            drawText(layout, topLeft = Offset(lx, labelY))
        }
        // 下排：小三角 + 当前倍速（浅蓝）+ " Speed Playing"（白），小字居中
        val triLayout = measurer.measure("▶ ", restStyle.copy(color = Color(0xFFDADADA)))
        val curLayout = measurer.measure(formatBoost(BOOST_STOPS[activeIdx]), curStyle.copy(color = accent))
        val restLayout = measurer.measure(" Speed Playing", restStyle.copy(color = Color(0xFFE4E4E4)))
        val totalW = triLayout.size.width + curLayout.size.width + restLayout.size.width
        val startX = (w - totalW) / 2f
        val baseY = 37.dp.toPx()
        drawText(triLayout, topLeft = Offset(startX, baseY))
        drawText(curLayout, topLeft = Offset(startX + triLayout.size.width, baseY))
        drawText(restLayout, topLeft = Offset(startX + triLayout.size.width + curLayout.size.width, baseY + (curLayout.size.height - restLayout.size.height) / 2f + 0.5.dp.toPx()))
    }
}

// ============ M71：长按倍速微震动（仿 MX Player 换速时轻震一下） ============
/** 取系统震动器：ATV/API33+ 走 VibratorManager，老设备回退 getSystemService(VIBRATOR_SERVICE)；取不到返回 null */
private fun obtainVibrator(context: Context): Vibrator? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vm?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
}.getOrNull()

/**
 * 变速时微震动（仿 MX Player）：一次 16ms 的轻震动（振幅 90/255）；
 * 不依赖 View 的 performHapticFeedback（普通 View 的 HAPTIC 在部分机型/系统动态调整下会被忽略，
 * dumpsys vibrator_manager 里能看到大量「ignored_unsupported」），直接走 Vibrator/VibratorManager；
 * 设备无马达或调用失败时自动无效（runCatching），不抛异常。实测 vivo Android 16 记录为 TICK（STRONG 档预置，约 32–36ms）。
 */
private fun hapticBoostStep(v: Vibrator?) {
    if (v == null || !v.hasVibrator()) return
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(VibrationEffect.createOneShot(16L, 90))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(16L)
        }
    }
}

/** M71：长按倍速手势的可变状态（onLongPress 触发时 reset 零点；换档手势只在 active 时按位移换档） */
private class BoostGesture {
    var active = false
    /** 长按触发那一刻的手指屏幕 x（换档位移的零点，不是绝对位置） */
    var downX = 0f
    /** 长按触发时的起始倍速（一般为当前常规固定倍速，如 1.0f） */
    var startSpeed = 1.0f
    fun reset(downX: Float, startSpeed: Float) {
        this.downX = downX
        this.startSpeed = startSpeed
        this.active = true
    }
}

/** 手势累计状态 */
private class GestureState {
    var side: String? = null
    /** 音量手势起始值（系统媒体音量步进 0–volumeMax），拖动中累计（M62） */
    var volume: Float = 0f
    /** 系统媒体音量最大步进（如 15） */
    var volumeMax: Float = 15f
    /** 亮度手势起始值（系统亮度 0–255），拖动中累计（M62） */
    var brightness: Float = 128f
    /** 最近一次写入系统的亮度整数值（避免同一整数重复写 Settings） */
    var lastWrittenBrightness: Int = -1
    var seek: Float = 0f
    /** 横滑拖动开始时的播放位置（毫秒），用于拼出目标时间预览 */
    var seekStartMs: Long = 0L
    /** 本次横滑是否处于可拖动状态（面板打开时禁用） */
    var seekActive: Boolean = false
}

/**
 * 竖直手势指示条（仿参考图）：顶部粗体百分比「66%」→ 中间竖向圆角条（灰色轨道，下段按比例蓝色填充）
 * → 底部图标（音量=扬声器，亮度=亮度图标）。半透明深色圆角底保证亮画面下可读。
 * M62：整体缩小（宽 64dp、竖条 16×112dp、百分比 16sp、图标 20dp），并在 VideoScreen 中整体下移以避开顶部标题。
 */
@Composable
private fun VerticalAdjustIndicator(
    percent: Int,
    volume: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = Color(0xFF3B9EFF)
    val trackColor = Color(0xFF8A8A8A)
    Column(
        modifier = modifier
            .width(64.dp)
            .background(Color(0x99000000), RoundedCornerShape(16.dp))
            .padding(vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "${percent}%",
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        Spacer(Modifier.height(6.dp))
        Canvas(Modifier.width(16.dp).height(112.dp)) {
            val barW = 7.dp.toPx()
            val x = (size.width - barW) / 2f
            val h = size.height
            // 灰色底轨（整条圆角）
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(x, 0f),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
            // 已调部分：从底部向上填充蓝色（按百分比）
            val frac = (percent / 100f).coerceIn(0f, 1f)
            if (frac > 0f) {
                val fillH = (h * frac).coerceAtLeast(barW)
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(x, h - fillH),
                    size = Size(barW, fillH),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Icon(
            if (volume) Icons.Default.VolumeUp else Icons.Default.BrightnessMedium,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** M62：读取系统亮度（0–255，Settings.System.SCREEN_BRIGHTNESS）；亮度手势与系统亮度同步，以此为起点 */
private fun readSystemBrightness(context: Context): Int =
    runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
    }.getOrDefault(128).coerceIn(1, 255)

/**
 * M62：写系统亮度（0–255，Settings.System.SCREEN_BRIGHTNESS）；需「修改系统设置」权限（Settings.System.canWrite）。
 * 注意：系统处于「自动亮度」模式时，写 SCREEN_BRIGHTNESS 不会改变实际显示亮度（自动亮度优先，实测 vivo Android 16），
 * 因此手动调亮度时先把亮度模式切到「手动」（与系统亮度条手动拖动行为一致），再写亮度值，保证与系统亮度真正同步且退出视频页后保持。
 */
private fun writeSystemBrightness(context: Context, value: Int) {
    runCatching {
        val cr = context.contentResolver
        val mode = Settings.System.getInt(
            cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
        if (mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        }
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, value.coerceIn(1, 255))
    }
}

/** 从 Context 链里找到宿主 Activity（用于设置屏幕方向） */
private fun findActivity(context: Context): Activity? {
    var ctx: Context = context
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
