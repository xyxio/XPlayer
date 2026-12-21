package io.github.xyxio.xplayer.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import io.github.xyxio.xplayer.playback.PlayerViewModel
import io.github.xyxio.xplayer.playback.TimerUi
import io.github.xyxio.xplayer.ui.formatDuration
import java.util.Locale

/** 倍速显示：1.0 -> "1.0x"，0.5 -> "0.5x"，1.25 -> "1.25x" */
private fun formatSpeed(v: Float): String {
    val s = if (v == v.toInt().toFloat()) String.format(Locale.US, "%.1f", v)
    else String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
    return "${s}x"
}

/** 剩余时间：mm:ss 或 h:mm:ss */
private fun formatRemaining(ms: Long): String {
    val totalSec = ((ms + 999) / 1000).coerceAtLeast(0)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

@Composable
fun PlayerScreen(viewModel: PlayerViewModel, onBack: () -> Unit) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val speed by viewModel.speed.collectAsStateWithLifecycle()
    val timer by viewModel.timer.collectAsStateWithLifecycle()
    var showLyrics by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showTimerDialog by remember { mutableStateOf(false) }
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    val coverPath by viewModel.coverPath.collectAsStateWithLifecycle()

    LaunchedEffect(ui.currentIndex) { viewModel.loadLyricsFor(ui.currentIndex) }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (timer.running) {
                    // 定时播放进行中：顶栏显示剩余时间徽标
                    AssistChip(
                        onClick = { showTimerDialog = true },
                        label = { Text(formatRemaining(timer.remainingMs)) },
                        leadingIcon = {
                            Icon(Icons.Default.Timer, contentDescription = "定时播放中", modifier = Modifier.size(18.dp))
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            leadingIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                    )
                }
                if (ui.hasMedia) {
                    IconButton(onClick = { showLyrics = !showLyrics }) {
                        Icon(
                            Icons.Default.Lyrics, "歌词",
                            tint = if (showLyrics) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    if (ui.currentIndex >= 0) "${ui.currentIndex + 1}" else "",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        if (showLyrics) {
            LyricColumn(
                lines = lyrics,
                activeIndex = viewModel.lyricLineIndexAt(ui.positionMs),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        } else {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (ui.hasMedia) {
                    Surface(
                        modifier = Modifier.size(260.dp).clip(RoundedCornerShape(16.dp)),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            val cp = coverPath
                            if (cp != null) {
                                AsyncImage(
                                    model = ImageRequest.Builder(LocalContext.current)
                                        .data(java.io.File(cp))
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = "专辑封面",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(
                                    Icons.Default.Album,
                                    contentDescription = null,
                                    modifier = Modifier.size(96.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                } else {
                    Text("未在播放", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        Text(
            ui.title.ifEmpty { "—" },
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            ui.artist.ifEmpty { "" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.height(16.dp))
        var dragging by remember { mutableFloatStateOf(0f) }
        val progress = if (ui.durationMs > 0)
            ((if (dragging > 0f) dragging else ui.positionMs.toFloat()) / ui.durationMs).coerceIn(0f, 1f)
        else 0f
        Slider(
            value = progress,
            onValueChange = { dragging = (it * ui.durationMs).toFloat() },
            onValueChangeFinished = {
                if (dragging > 0f) viewModel.seekTo(dragging.toLong())
                dragging = 0f
            },
            enabled = ui.hasMedia && ui.durationMs > 0,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDuration(if (dragging > 0f) dragging.toLong() else ui.positionMs), style = MaterialTheme.typography.labelSmall)
            Text(formatDuration(ui.durationMs), style = MaterialTheme.typography.labelSmall)
        }

        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = viewModel::toggleShuffle) {
                Icon(
                    Icons.Default.Shuffle, "随机",
                    tint = if (ui.shuffleEnabled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = viewModel::prev, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Default.SkipPrevious, "上一首", modifier = Modifier.size(40.dp))
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(72.dp),
            ) {
                IconButton(onClick = viewModel::playPause) {
                    Icon(
                        if (ui.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (ui.isPlaying) "暂停" else "播放",
                        modifier = Modifier.size(40.dp),
                        tint = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
            IconButton(onClick = viewModel::next, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Default.SkipNext, "下一首", modifier = Modifier.size(40.dp))
            }
            IconButton(onClick = viewModel::cycleRepeat) {
                Icon(
                    if (ui.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne
                    else Icons.Default.Repeat,
                    "循环",
                    tint = if (ui.repeatMode != androidx.media3.common.Player.REPEAT_MODE_OFF)
                        MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        // 仿 APlayer：倍速播放 + 定时播放 两个入口（浅蓝控件）
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AssistChip(
                onClick = { showSpeedDialog = true },
                label = { Text("倍速 ${formatSpeed(speed)}") },
                leadingIcon = {
                    Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = if (speed != 1.0f) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                    labelColor = if (speed != 1.0f) MaterialTheme.colorScheme.onSecondaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    leadingIconContentColor = if (speed != 1.0f) MaterialTheme.colorScheme.onSecondaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
            AssistChip(
                onClick = { showTimerDialog = true },
                label = {
                    Text(
                        if (timer.running) "定时 ${formatRemaining(timer.remainingMs)}"
                        else "定时播放"
                    )
                },
                leadingIcon = {
                    Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = if (timer.running) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                    labelColor = if (timer.running) MaterialTheme.colorScheme.onSecondaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    leadingIconContentColor = if (timer.running) MaterialTheme.colorScheme.onSecondaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showSpeedDialog) {
        SpeedDialog(
            current = speed,
            onPick = { v -> viewModel.setSpeed(v) },
            onDismiss = { showSpeedDialog = false },
        )
    }

    if (showTimerDialog) {
        TimerDialog(
            timer = timer,
            onStart = { minutes -> viewModel.startTimer(minutes) },
            onCancel = { viewModel.cancelTimer() },
            onExitAfterFinish = { on -> viewModel.setTimerExitAfterFinish(on) },
            onDismiss = { showTimerDialog = false },
        )
    }
}

/** 倍速弹窗（仿 APlayer SpeedDialog：预设档位 + 自定义输入，范围 0.5–2.0） */
@Composable
private fun SpeedDialog(
    current: Float,
    onPick: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var custom by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("倍速播放") },
        text = {
            Column {
                Text(
                    "当前：${formatSpeed(current)}（范围 0.5x – 2.0x）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                // 预设档位：3 列
                PlayerViewModel.SPEED_PRESETS.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { v ->
                            FilterChip(
                                selected = kotlin.math.abs(current - v) < 0.001f,
                                onClick = { onPick(v) },
                                label = { Text(formatSpeed(v)) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = custom,
                    onValueChange = {
                        custom = it.filter { ch -> ch.isDigit() || ch == '.' }.take(5)
                        error = null
                    },
                    singleLine = true,
                    label = { Text("自定义倍速") },
                    placeholder = { Text("如 1.3") },
                    isError = error != null,
                    supportingText = { error?.let { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = {
                        val v = custom.toFloatOrNull()
                        if (v == null || v < PlayerViewModel.MIN_SPEED || v > PlayerViewModel.MAX_SPEED) {
                            error = "请输入 0.5 – 2.0 之间的数字"
                        } else {
                            onPick(v)
                            custom = ""
                        }
                    },
                    modifier = Modifier.align(Alignment.End),
                ) { Text("应用") }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onPick(1.0f)
                onDismiss()
            }) { Text("恢复 1.0x") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("完成") } },
    )
}

/** 定时播放弹窗（仿 APlayer TimerDialog：预设时长 + 自定义分钟数 + 到点退出开关 + 取消） */
@Composable
private fun TimerDialog(
    timer: TimerUi,
    onStart: (Int) -> Unit,
    onCancel: () -> Unit,
    onExitAfterFinish: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var custom by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("定时播放") },
        text = {
            Column {
                if (timer.running) {
                    Text(
                        "将在 ${formatRemaining(timer.remainingMs)} 后自动暂停播放",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Text(
                        "到点后自动暂停播放",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(12.dp))
                PlayerViewModel.TIMER_PRESETS.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { m ->
                            FilterChip(
                                selected = false,
                                onClick = { onStart(m) },
                                label = { Text("${m} 分钟") },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = custom,
                        onValueChange = {
                            custom = it.filter { ch -> ch.isDigit() }.take(4)
                            error = null
                        },
                        singleLine = true,
                        label = { Text("自定义分钟") },
                        placeholder = { Text("如 25") },
                        isError = error != null,
                        supportingText = { error?.let { Text(it) } },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.size(8.dp))
                    TextButton(onClick = {
                        val m = custom.toIntOrNull()
                        if (m == null || m <= 0 || m > 600) {
                            error = "请输入 1–600 分钟"
                        } else {
                            onStart(m)
                            custom = ""
                        }
                    }) { Text("开始") }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { onExitAfterFinish(!timer.exitAfterFinish) },
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("到点后退出应用", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "关闭则仅暂停播放",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = timer.exitAfterFinish, onCheckedChange = onExitAfterFinish)
                }
            }
        },
        confirmButton = {
            if (timer.running) {
                TextButton(onClick = { onCancel(); onDismiss() }) { Text("取消定时") }
            } else {
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        },
        dismissButton = {
            if (timer.running) {
                TextButton(onClick = onDismiss) { Text("收起") }
            }
        },
    )
}

@Composable
private fun LyricColumn(
    lines: List<io.github.xyxio.xplayer.lyric.LyricLine>?,
    activeIndex: Int,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    // 高亮行变化时平滑滚动
    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0 && lines != null) {
            listState.animateScrollToItem(activeIndex)
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            lines == null -> Text("歌词加载中…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            lines.isEmpty() -> Text("暂无歌词", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(vertical = 120.dp),
            ) {
                items(lines.withIndex().toList(), key = { it.index }) { (index, line) ->
                    val active = index == activeIndex
                    val translation = line.translation
                    Text(
                        line.content,
                        style = if (active) MaterialTheme.typography.titleLarge
                        else MaterialTheme.typography.bodyLarge,
                        color = if (active) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!translation.isNullOrEmpty()) {
                        Text(
                            translation,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
