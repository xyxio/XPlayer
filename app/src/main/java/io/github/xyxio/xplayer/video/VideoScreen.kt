package io.github.xyxio.xplayer.video

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.xyxio.xplayer.ui.formatDuration
import io.github.xyxio.xplayer.video.asr.AsrState
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * 视频播放页（libmpv）。手势（仿 B 站 / MX）：
 * 单击=控制栏显隐；**双击=暂停/继续**；
 * **长按=临时 2.0x 倍速**（松手恢复，顶部显示「2.0x 倍速中」）；
 * 左侧竖滑=音量、右侧竖滑=亮度；横滑=拖动 seek；控制栏 ±10s 按钮保留。
 * 字幕：控制栏「字幕」按钮打开面板，可「AI 识别字幕」（离线 Vosk 中文模型），生成后自动显示并缓存。
 */
@Composable
fun VideoScreen(viewModel: VideoPlayerViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val asrState by viewModel.asrState.collectAsStateWithLifecycle()
    var controlsVisible by remember { mutableStateOf(true) }
    var overlayText by remember { mutableStateOf<String?>(null) }
    var showSubtitlePanel by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // 手势累计量：pointerInput 闭包内局部可变状态
    val gesture = remember { GestureState() }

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

    BackHandler(onBack = onBack)

    DisposableEffect(Unit) {
        onDispose { viewModel.release() }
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
                    onLongPress = { viewModel.beginBoost(2.0) },
                )
            }
            // ② 松手/取消时结束长按倍速（Final pass 观察所有指针抬起，不受手势消费影响）
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        if (event.changes.none { it.pressed } && viewModel.state.value.boosting) {
                            viewModel.endBoost()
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

        // 长按倍速提示（顶部居中）
        if (state.boosting) {
            Surface(
                color = Color(0xCC7CC4FF),
                contentColor = Color(0xFF04263D),
                shape = RoundedCornerShape(50),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 72.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Icon(Icons.Default.Forward10, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("2.0x 倍速中", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        if (controlsVisible) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().background(Color(0x66000000)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White) }
                    Text(state.title, color = Color.White, maxLines = 1, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    // 字幕面板入口（浅蓝图标）
                    IconButton(onClick = { showSubtitlePanel = !showSubtitlePanel }) {
                        Icon(
                            Icons.Default.Subtitles,
                            contentDescription = "字幕",
                            tint = if (state.subtitleVisible || state.subtitleCues.isNotEmpty()) Color(0xFF7CC4FF) else Color.White,
                        )
                    }
                }
                Box(Modifier.weight(1f))
                Column(Modifier.background(Color(0x66000000))) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(formatDuration(state.positionMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
                        Text(formatDuration(state.durationMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                    LinearProgressIndicator(
                        progress = { if (state.durationMs > 0) state.positionMs.toFloat() / state.durationMs else 0f },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { viewModel.seekBy(-10.0) }) { Icon(Icons.Default.Replay10, "后退10秒", tint = Color.White) }
                        IconButton(onClick = { viewModel.togglePause() }) {
                            Icon(
                                if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                "播放/暂停", tint = Color.White, modifier = Modifier.size(40.dp),
                            )
                        }
                        IconButton(onClick = { viewModel.seekBy(10.0) }) { Icon(Icons.Default.Forward10, "前进10秒", tint = Color.White) }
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
