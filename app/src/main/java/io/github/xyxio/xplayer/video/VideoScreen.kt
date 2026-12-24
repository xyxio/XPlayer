package io.github.xyxio.xplayer.video

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.xyxio.xplayer.ui.formatDuration
import io.github.xyxio.xplayer.video.asr.AsrState
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt
import java.util.Locale

/**
 * 视频播放页（libmpv）。手势（仿 B 站 / MX）：
 * 单击=控制栏显隐；**双击=暂停/继续**；
 * **长按=临时 2.0x 倍速**（松手恢复，顶部显示「2.0x 倍速中」）；
 * 左侧竖滑=音量、右侧竖滑=亮度；横滑=拖动 seek。
 * 控制栏（仿 B 站样式）：**透明无蒙层**，底部一行 = 播放/暂停 + 可拖动进度条 + 时间 + 设置⚙ + 横竖屏；
 * 无 ±10s 按钮、无弹幕。固定倍速 / 夜间模式 / 字幕收进 ⚙ 设置面板（「视频设置」）；
 * 字幕面板可「AI 识别字幕」（离线 Vosk 中文模型），生成后自动显示并缓存。
 */
@Composable
fun VideoScreen(
    viewModel: VideoPlayerViewModel,
    onBack: () -> Unit,
    /**
     * 返回键层级处理：视频页内还有子层级（最近播放页/播放单详情）时返回 true 并处理返回；
     * 已在视频根页返回 false，VideoScreen 再退出视频页。
     */
    onBackHandled: () -> Boolean = { false },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val asrState by viewModel.asrState.collectAsStateWithLifecycle()
    var controlsVisible by remember { mutableStateOf(true) }
    var overlayText by remember { mutableStateOf<String?>(null) }
    var showSubtitlePanel by remember { mutableStateOf(false) }
    var showSpeedPanel by remember { mutableStateOf(false) }
    var showSettingsPanel by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // 横竖屏切换：当前是否横屏（Configuration.orientation）
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    // 手势累计量：pointerInput 闭包内局部可变状态
    val gesture = remember { GestureState() }
    // 倍速条在屏幕上的位置/宽度（长按后滑动按倍速条轨道映射倍速）
    val barGeo = remember { BoostBarGeo() }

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

    // 返回键：字幕/倍速面板（本页处理）→ 其余层级（最近播放页/播放单详情）由 onBackHandled
    // 判定并逐级返回；返回 false = 已在视频根页，才真正退出视频页
    val anyPanelOpen = showSubtitlePanel || showSpeedPanel || showSettingsPanel
    BackHandler(enabled = anyPanelOpen) {
        showSubtitlePanel = false
        showSpeedPanel = false
        showSettingsPanel = false
    }
    BackHandler(enabled = !anyPanelOpen) {
        if (!onBackHandled()) onBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.release()
            // 退出视频页时恢复默认方向（媒体库等页面保持竖屏/系统默认）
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
                    onTap = { controlsVisible = !controlsVisible },
                    onDoubleTap = {
                        viewModel.togglePause()
                        overlayText = if (viewModel.state.value.isPlaying) "暂停" else "播放"
                    },
                    onLongPress = { offset ->
                        // 长按进入倍速条：默认 2.0x，之后左右滑动按倍速条位置吸附到最近的 0.5x 档位
                        viewModel.beginBoost(2.0)
                    },
                )
            }
            // ② 松手/取消时结束长按倍速；长按后继续左右滑动 → 拖动倍速条（吸附到最近 0.5x 档位，0.5x–4.0x）
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var lastAppliedX = -1f
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) {
                            if (viewModel.state.value.boosting) viewModel.endBoost()
                            lastAppliedX = -1f
                            continue
                        }
                        if (viewModel.state.value.boosting) {
                            val x = pressed.first().position.x
                            if (abs(x - lastAppliedX) > 2f) {
                                val ratio = barGeo.ratioFor(x)
                                val speed = 0.5f + ratio * 3.5f
                                viewModel.setBoostSpeed(speed.toDouble())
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
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        gesture.side = when {
                            offset.x < size.width * 0.4f -> "vol"
                            offset.x > size.width * 0.6f -> "bright"
                            else -> null
                        }
                        gesture.volume = state.volume.toFloat()
                    },
                    onDragEnd = { gesture.side = null },
                    onDragCancel = { gesture.side = null },
                ) { _, dy ->
                    when (gesture.side) {
                        "vol" -> {
                            val v = (gesture.volume - dy / size.height * 130f)
                                .coerceIn(0f, 130f)
                            gesture.volume = v
                            viewModel.setVolume(v.toDouble())
                            overlayText = "音量 ${v.toInt()}%"
                        }
                        "bright" -> adjustWindowBrightness(context, -dy / size.height)
                    }
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { gesture.seek = 0f },
                    onDragEnd = {
                        if (abs(gesture.seek) > 20 && state.durationMs > 0) {
                            val seconds =
                                (gesture.seek / size.width * state.durationMs / 1000.0 * 2).toInt()
                            viewModel.seekBy(seconds.toDouble())
                            overlayText = if (seconds >= 0) "+${seconds}s" else "${seconds}s"
                        }
                        gesture.seek = 0f
                    },
                    onDragCancel = { gesture.seek = 0f },
                ) { _, dragAmount -> gesture.seek += dragAmount }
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
            // 字幕贴视频画面底边：竖屏时画面按 16:9 居中（上下黑边），横屏时贴屏幕底部
            val landscape = maxWidth > maxHeight
            val videoH = if (landscape) maxHeight else minOf(maxWidth * 9f / 16f, maxHeight)
            val bottomPad = if (landscape) {
                if (controlsVisible) 96.dp else 28.dp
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

        // 长按倍速条（半透明深灰圆角条，0.5x 一档共 8 档：0.5x–4.0x，当前档位浅蓝高亮，下方显示「2.0x Speed Playing」）
        if (state.boosting) {
            BoostSpeedBar(
                speed = state.boostSpeed.toFloat(),
                geo = barGeo,
                onSpeedChange = { viewModel.setBoostSpeed(it.toDouble()) },
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 72.dp),
            )
        }

        if (controlsVisible) {
            Column(Modifier.fillMaxSize()) {
                // ---------- 顶栏（透明无蒙层）：返回 + 标题 ----------
                Row(
                    Modifier.fillMaxWidth()
                        // 顶栏避让系统状态栏（时间/信号/电量图标），避免重叠
                        .statusBarsPadding()
                        .padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White) }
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
                Box(Modifier.weight(1f))
                // ---------- 底部控制栏（仿 B 站单行样式，透明无蒙层）----------
                // 一行：[播放/暂停] [进度条] [00:00/00:00] [设置⚙] [横竖屏（固定最右）]
                // 固定倍速 / 夜间模式 / 字幕收进 ⚙「视频设置」面板；±10s 快进倒退按钮与弹幕不要
                Row(
                    Modifier.fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { viewModel.togglePause() }) {
                        Icon(
                            if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            "播放/暂停", tint = Color.White, modifier = Modifier.size(34.dp),
                        )
                    }
                    VideoProgressBar(
                        positionMs = state.positionMs,
                        durationMs = state.durationMs,
                        onSeek = { fraction -> viewModel.seekToFraction(fraction) },
                        modifier = Modifier.weight(1f).height(40.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${formatBarTime(state.positionMs)}/${formatBarTime(state.durationMs)}",
                        color = Color.White,
                        maxLines = 1,
                        style = MaterialTheme.typography.labelMedium.copy(
                            shadow = Shadow(Color(0xB3000000), Offset(0f, 1.5f), 4f),
                        ),
                    )
                    // 设置⚙：固定倍速 / 夜间模式 / 字幕 都收在这里
                    IconButton(onClick = {
                        showSettingsPanel = !showSettingsPanel
                        showSpeedPanel = false
                        showSubtitlePanel = false
                    }) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = "视频设置",
                            tint = if (showSettingsPanel) Color(0xFF7CC4FF) else Color.White,
                        )
                    }
                    // 横竖屏切换：固定在控制栏最右侧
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
                    ) {
                        Icon(
                            Icons.Default.ScreenRotation,
                            contentDescription = if (isLandscape) "切换为竖屏" else "切换为横屏",
                            tint = Color.White,
                        )
                    }
                }
            }
        }

        // ---------- 字幕面板 ----------
        if (showSubtitlePanel) {
            SubtitlePanel(
                viewModel = viewModel,
                state = state,
                asrState = asrState,
                onDismiss = { showSubtitlePanel = false },
                onCloseAll = { showSubtitlePanel = false; controlsVisible = true },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        // ---------- 常规固定倍速面板 ----------
        if (showSpeedPanel) {
            FixedSpeedPanel(
                current = state.speed.toFloat(),
                onPick = { viewModel.setSpeed(it.toDouble()) },
                onDismiss = { showSpeedPanel = false },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        // ---------- 视频设置面板（⚙）：固定倍速 / 夜间模式 / 字幕 ----------
        if (showSettingsPanel) {
            VideoSettingsPanel(
                state = state,
                onOpenSpeed = { showSettingsPanel = false; showSpeedPanel = true },
                onToggleNightMode = { viewModel.setNightMode(it) },
                onOpenSubtitles = { showSettingsPanel = false; showSubtitlePanel = true },
                onDismiss = { showSettingsPanel = false },
                modifier = Modifier.align(Alignment.BottomCenter),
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

/** 固定倍速显示：1.0 -> "1.0x" */
private fun formatFixedSpeed(v: Float): String = String.format(Locale.US, "%.1fx", v)

/**
 * 视频进度条（仿 B 站控制栏细线样式）：透明底、半透明白色细轨道 + 白色已播放段 + 白色小圆点滑块；
 * 支持点击任意位置跳转、按住水平拖动（松手时跳转到对应位置）。
 */
@Composable
private fun VideoProgressBar(
    positionMs: Long,
    durationMs: Long,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val realFraction = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val fraction = dragFraction ?: realFraction
    Box(
        modifier = modifier
            .pointerInput(durationMs) {
                if (durationMs <= 0) return@pointerInput
                detectTapGestures { offset ->
                    onSeek((offset.x / size.width).coerceIn(0f, 1f))
                }
            }
            .pointerInput(durationMs) {
                if (durationMs <= 0) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset -> dragFraction = (offset.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = {
                        dragFraction?.let { onSeek(it) }
                        dragFraction = null
                    },
                    onDragCancel = { dragFraction = null },
                ) { change, _ ->
                    dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                    change.consume()
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cy = size.height / 2f
            val trackH = 3.dp.toPx()
            val dotR = 4.5.dp.toPx()
            val maxX = (size.width - dotR).coerceAtLeast(dotR)
            val x = dotR + (maxX - dotR) * fraction
            // 底轨（半透明白）
            drawRoundRect(
                color = Color(0x66FFFFFF),
                topLeft = Offset(0f, cy - trackH / 2f),
                size = Size(size.width, trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
            )
            // 已播放（白）
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(0f, cy - trackH / 2f),
                size = Size(x, trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
            )
            // 小圆点滑块
            drawCircle(color = Color.White, radius = dotR, center = Offset(x, cy))
        }
    }
}

/**
 * 视频设置面板（控制栏 ⚙ 打开）：把不常驻控制栏的功能收进来——
 * 固定倍速（进入倍速档位面板）/ 夜间模式（开关）/ 字幕（进入 AI 字幕面板）。
 */
@Composable
private fun VideoSettingsPanel(
    state: VideoUiState,
    onOpenSpeed: () -> Unit,
    onToggleNightMode: (Boolean) -> Unit,
    onOpenSubtitles: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color(0xF216202B),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        tonalElevation = 3.dp,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Settings, contentDescription = null, tint = Color(0xFF7CC4FF), modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("视频设置", color = Color(0xFFE4EDF6), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "关闭", tint = Color(0xFF9FB3C8)) }
            }
            Spacer(Modifier.height(4.dp))
            // 固定倍速 → 打开 0.5x–4.0x 档位面板
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpenSpeed).padding(horizontal = 6.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Speed, contentDescription = null, tint = Color(0xFFE4EDF6), modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text("固定倍速", color = Color(0xFFE4EDF6), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(
                    formatFixedSpeed(state.speed.toFloat()),
                    color = if (state.speed != 1.0) Color(0xFF7CC4FF) else Color(0xFF9FB3C8),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Color(0xFF9FB3C8), modifier = Modifier.size(22.dp))
            }
            // 夜间模式开关
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onToggleNightMode(!state.nightMode) }.padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Default.DarkMode, contentDescription = null,
                    tint = if (state.nightMode) Color(0xFF7CC4FF) else Color(0xFFE4EDF6),
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text("夜间模式", color = Color(0xFFE4EDF6), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = state.nightMode, onCheckedChange = onToggleNightMode)
            }
            // 字幕 → 打开字幕面板（AI 识别字幕）
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpenSubtitles).padding(horizontal = 6.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Default.Subtitles, contentDescription = null,
                    tint = if (state.subtitleVisible || state.subtitleCues.isNotEmpty()) Color(0xFF7CC4FF) else Color(0xFFE4EDF6),
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text("字幕", color = Color(0xFFE4EDF6), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(
                    if (state.subtitleCues.isNotEmpty()) "${state.subtitleCues.size} 行" else "AI 字幕",
                    color = if (state.subtitleVisible || state.subtitleCues.isNotEmpty()) Color(0xFF7CC4FF) else Color(0xFF9FB3C8),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Color(0xFF9FB3C8), modifier = Modifier.size(22.dp))
            }
        }
    }
}

/**
 * 常规固定倍速面板：每 0.5x 一档共 8 档（0.5x–4.0x），选择后常驻生效并持久化；
 * 与长按临时倍速互不冲突：长按松手后恢复到此固定倍速。
 */
@Composable
private fun FixedSpeedPanel(
    current: Float,
    onPick: (Float) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color(0xF216202B),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        tonalElevation = 3.dp,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Speed, contentDescription = null, tint = Color(0xFF7CC4FF), modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("固定倍速", color = Color(0xFFE4EDF6), style = MaterialTheme.typography.titleMedium)
                    Text("选中后一直按此倍速播放，重启应用仍保留", color = Color(0xFF9FB3C8), style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "关闭", tint = Color(0xFF9FB3C8)) }
            }
            Spacer(Modifier.height(12.dp))
            // 8 档：4 列 x 2 行
            val stops = VideoPlayerViewModel.FIXED_SPEED_STOPS
            stops.chunked(4).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    row.forEach { v ->
                        val active = abs(v - current) < 0.01f
                        Surface(
                            onClick = { onPick(v.toFloat()) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) Color(0xFF7CC4FF) else Color(0xFF223040),
                            contentColor = if (active) Color(0xFF04263D) else Color(0xFFE4EDF6),
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(Modifier.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    formatFixedSpeed(v.toFloat()),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (abs(current - 1.0f) < 0.01f) "当前：原速 1.0x"
                    else "当前：${formatFixedSpeed(current)}（长按画面可临时加速，松手恢复此倍速）",
                    color = Color(0xFF9FB3C8),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                if (abs(current - 1.0f) >= 0.01f) {
                    TextButton(onClick = { onPick(1.0f) }) { Text("恢复原速", color = Color(0xFF7CC4FF)) }
                }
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
                        "本视频还没有字幕。点击下方按钮，用内置离线中文语音模型自动识别视频语音并生成字幕（首次需解压模型，约十几秒到几分钟，取决于视频长度）。",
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
/** 分段倍速档位：每 0.5x 一档，共 8 档 */
private val BOOST_STOPS = listOf(0.5f, 1.0f, 1.5f, 2.0f, 2.5f, 3.0f, 3.5f, 4.0f)
private val BOOST_MIN = BOOST_STOPS.first()
private val BOOST_MAX = BOOST_STOPS.last()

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

/** 倍速条几何（屏幕坐标）：长按后滑动时按倍速条轨道位置吸附到最近档位 */
private class BoostBarGeo {
    var left = 0f
    var top = 0f
    var width = 1f
    var height = 1f
    var trackLeft = 0f
    var trackWidth = 1f
    fun ratioFor(screenX: Float): Float {
        val tl = left + trackLeft
        return ((screenX - tl) / trackWidth).coerceIn(0f, 1f)
    }
}

/**
 * 长按倍速条（0.5x 分段档位）：
 * 半透明深灰圆角胶囊；上排 8 个刻度标签 0.5x / 1.0x / 1.5x / 2.0x / 2.5x / 3.0x / 3.5x / 4.0x，
 * 每个档位一个圆点（当前档位为浅蓝大圆点 + 深色圆心，其余白色小圆点），已选部分滑轨更亮；
 * 下排当前倍速浅蓝高亮 + 白色「 Speed Playing」（如「2.0x Speed Playing」）。
 * 点击或左右拖动时**吸附到最近的 0.5x 档位**，不做无极调速。
 */
@Composable
private fun BoostSpeedBar(
    speed: Float,
    geo: BoostBarGeo,
    onSpeedChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val accent = Color(0xFF7CC4FF)
    val trackColor = Color(0xFF8A8A8A)
    val barBg = Color(0xB3333333)
    var barW by remember { mutableFloatStateOf(360f) }
    val padH = with(density) { 16.dp.toPx() }
    val trackInset = with(density) { 26.dp.toPx() }
    val trackY = with(density) { 58.dp.toPx() }
    val barH = 140.dp
    val labelStyle = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium)
    val curStyle = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    val restStyle = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium)

    fun trackBounds(w: Float): Pair<Float, Float> {
        val tl = padH + trackInset
        val tr = w - padH - trackInset
        return tl to (tr - tl).coerceAtLeast(1f)
    }
    fun xToSpeed(x: Float): Float {
        val (tl, tw) = trackBounds(barW)
        val ratio = ((x - tl) / tw).coerceIn(0f, 1f)
        return snapStop(BOOST_MIN + ratio * (BOOST_MAX - BOOST_MIN))
    }

    Box(
        modifier = modifier
            .widthIn(min = 340.dp)
            .onGloballyPositioned { coords ->
                barW = coords.size.width.toFloat()
                val pos = coords.positionInRoot()
                geo.left = pos.x; geo.top = pos.y
                geo.width = coords.size.width.toFloat(); geo.height = coords.size.height.toFloat()
                val (tl, tw) = trackBounds(barW)
                geo.trackLeft = tl; geo.trackWidth = tw
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { off -> onSpeedChange(xToSpeed(off.x)) },
                    onDragEnd = {},
                    onDragCancel = {},
                ) { change, _ ->
                    onSpeedChange(xToSpeed(change.position.x))
                    change.consume()
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { off -> onSpeedChange(xToSpeed(off.x)) })
            },
    ) {
        Canvas(Modifier.fillMaxWidth().height(barH)) {
            val w = size.width
            val h = size.height
            // 圆角胶囊背景
            drawRoundRect(
                color = barBg,
                size = Size(w, h),
                cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
            )
            val (tl, tw) = trackBounds(w)
            val ty = trackY
            val trackH = 5.dp.toPx()
            // 滑轨底色
            drawRoundRect(
                color = trackColor.copy(alpha = 0.8f),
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
            // 已选部分（从最左到当前档位）
            drawRoundRect(
                color = Color(0xFFD8D8D8),
                topLeft = Offset(tl, ty - trackH / 2),
                size = Size((activeX - tl).coerceAtLeast(0f), trackH),
                cornerRadius = CornerRadius(trackH / 2, trackH / 2),
            )
            // 各档位圆点 + 上方标签
            for ((i, v) in BOOST_STOPS.withIndex()) {
                val x = stopX(v)
                val active = i == activeIdx
                if (active) {
                    drawCircle(color = accent, radius = 10.dp.toPx(), center = Offset(x, ty))
                    drawCircle(color = Color(0xFF0E131A), radius = 3.6.dp.toPx(), center = Offset(x, ty))
                } else {
                    drawCircle(color = Color.White.copy(alpha = 0.92f), radius = 4.5.dp.toPx(), center = Offset(x, ty))
                }
                val layout = measurer.measure(
                    formatBoost(v),
                    labelStyle.copy(
                        color = if (active) accent else Color.White,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    ),
                )
                val lx = (x - layout.size.width / 2f).coerceIn(2.dp.toPx(), w - layout.size.width - 2.dp.toPx())
                drawText(layout, topLeft = Offset(lx, 12.dp.toPx()))
            }
            // 下排：当前档位（浅蓝高亮）+ " Speed Playing"
            val curLayout = measurer.measure(formatBoost(BOOST_STOPS[activeIdx]), curStyle.copy(color = accent))
            val restLayout = measurer.measure(" Speed Playing", restStyle.copy(color = Color(0xFFE8E8E8)))
            val totalW = curLayout.size.width + restLayout.size.width
            val startX = (w - totalW) / 2f
            val baseY = 94.dp.toPx()
            drawText(curLayout, topLeft = Offset(startX, baseY))
            drawText(restLayout, topLeft = Offset(startX + curLayout.size.width, baseY + (curLayout.size.height - restLayout.size.height) / 2f + 1.dp.toPx()))
        }
    }
}

/** 手势累计状态 */
private class GestureState {
    var side: String? = null
    var volume: Float = 100f
    var seek: Float = 0f
}

private fun adjustWindowBrightness(context: Context, delta: Float) {
    var ctx: Context = context
    while (ctx is ContextWrapper) {
        if (ctx is Activity) {
            val lp = ctx.window.attributes
            val cur = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
            lp.screenBrightness = (cur + delta).coerceIn(0.01f, 1f)
            ctx.window.attributes = lp
            return
        }
        ctx = ctx.baseContext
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
