package io.github.xyxio.xplayer.video

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.xyxio.xplayer.ui.formatDuration
import kotlin.math.abs

/**
 * 视频播放页（libmpv）。MX 式手势：
 * 单击=控制栏显隐；双击左/右=快退/快进 10s；
 * 左侧竖滑=音量、右侧竖滑=亮度；横滑=拖动 seek。
 */
@Composable
fun VideoScreen(viewModel: VideoPlayerViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var controlsVisible by remember { mutableStateOf(true) }
    var overlayText by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    // 手势累计量：pointerInput 闭包内局部可变状态
    val gesture = remember { GestureState() }

    LaunchedEffect(overlayText) {
        if (overlayText != null) {
            kotlinx.coroutines.delay(800)
            overlayText = null
        }
    }

    BackHandler(onBack = onBack)

    DisposableEffect(Unit) {
        onDispose { viewModel.release() }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { controlsVisible = !controlsVisible },
                    onDoubleTap = { offset ->
                        if (offset.x < size.width / 2) {
                            viewModel.seekBy(-10.0)
                            overlayText = "-10s"
                        } else {
                            viewModel.seekBy(10.0)
                            overlayText = "+10s"
                        }
                    },
                )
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

        overlayText?.let {
            Text(
                it,
                color = Color.White,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        if (controlsVisible) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().background(Color(0x66000000)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White) }
                    Text(state.title, color = Color.White, maxLines = 1, style = MaterialTheme.typography.titleSmall)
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
