package io.github.xyxio.xplayer.ui.player

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.offset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.xyxio.xplayer.playback.PlayerViewModel
import io.github.xyxio.xplayer.playback.PlayMode
import io.github.xyxio.xplayer.playback.TimerUi
import io.github.xyxio.xplayer.ui.EditTagsDialog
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
    val playMode by viewModel.playMode.collectAsStateWithLifecycle()
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showTimerDialog by remember { mutableStateOf(false) }
    // M59：「编辑标签」弹窗（播放页控制行最右侧按钮打开，编辑当前播放歌曲的歌名/歌手/专辑）
    var showTagEditor by remember { mutableStateOf(false) }
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    val hasLyrics = lyrics?.isNotEmpty() == true

    // 进入播放页必加载一次（同一首歌重复进入时 currentIndex 不变，LaunchedEffect 不会重跑）
    LaunchedEffect(Unit) { viewModel.loadLyricsFor(ui.currentIndex) }
    LaunchedEffect(ui.currentIndex) { viewModel.loadLyricsFor(ui.currentIndex) }

    // 系统返回键：先关弹窗（倍速 / 定时 / 编辑标签），否则回到进入本页前的媒体库页面（不直接退出应用）
    val anyDialogOpen = showSpeedDialog || showTimerDialog || showTagEditor
    BackHandler(enabled = anyDialogOpen) {
        showSpeedDialog = false
        showTimerDialog = false
        showTagEditor = false
    }
    BackHandler(enabled = !anyDialogOpen) {
        onBack()
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 返回按钮收紧左侧：IconButton 自带 12dp 触达边距，偏移 -8dp 使图标更贴近左缘
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.offset(x = (-16).dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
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
            }
        }

        if (hasLyrics) {
            LyricColumn(
                lines = lyrics,
                activeIndex = viewModel.lyricLineIndexAt(ui.positionMs),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        } else {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    if (ui.hasMedia) "无歌词" else "未在播放",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.titleMedium,
                )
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
        // 五槽等宽布局：模式 | 上一首 | 播放(居中) | 下一首 | 占位（后续自定义）
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            // 播放模式单按钮：顺序播放 → 随机播放 → 单曲循环 循环切换
            IconButton(onClick = viewModel::cyclePlayMode, modifier = Modifier.size(56.dp)) {
                Icon(
                    when (playMode) {
                        PlayMode.SHUFFLE -> Icons.Default.Shuffle
                        PlayMode.REPEAT_ONE -> Icons.Default.RepeatOne
                        PlayMode.SEQUENTIAL -> Icons.Default.Repeat
                    },
                    contentDescription = playMode.label,
                    tint = if (playMode == PlayMode.SEQUENTIAL) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp),
                )
            }
            IconButton(onClick = viewModel::prev, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Default.SkipPrevious, "上一首", modifier = Modifier.size(40.dp))
            }
            // 播放键始终居中：左右各两个等宽槽位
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
            // 编辑标签（M59）：原来的「⋯」占位按钮改为实功能按钮——点开「编辑标签」弹窗，
            // 编辑当前播放歌曲的歌名 / 歌手 / 专辑（保存后列表、播放页、迷你条、通知栏/锁屏标题即时刷新）
            IconButton(
                onClick = { if (ui.hasMedia) showTagEditor = true },
                enabled = ui.hasMedia,
                modifier = Modifier.size(56.dp),
            ) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = "编辑标签",
                    tint = if (ui.hasMedia) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.size(28.dp),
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

    // M59：播放页「编辑标签」弹窗（回填当前歌曲的歌名/歌手/专辑；保存 → 写库 + 刷新播放元数据）
    if (showTagEditor && ui.hasMedia) {
        EditTagsDialog(
            initialTitle = ui.title,
            initialArtist = ui.artist.takeIf { it.isNotBlank() },
            initialAlbum = ui.album.takeIf { it.isNotBlank() },
            onDismiss = { showTagEditor = false },
            onConfirm = { title, artist, album ->
                viewModel.updateCurrentPlayingTags(title, artist, album)
                showTagEditor = false
            },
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
