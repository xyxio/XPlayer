package io.github.xyxio.xplayer.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.xyxio.xplayer.playback.PlayMode
import io.github.xyxio.xplayer.playback.PlaybackUi
import java.io.File
import kotlin.math.abs

/**
 * 底部迷你播放条（M56 起右侧 4 个按钮）：
 * 深色背景横幅，左侧圆形封面图（无封面显示音符图标），中间歌名 + 歌手，
 * 右侧依次为：**播放模式（循环方式）｜上一首｜圆形描边播放/暂停｜下一首**。
 * 播放模式与播放页同一套状态：顺序播放（Repeat）→ 随机播放（Shuffle）→ 单曲循环（RepeatOne）单按钮循环切换，
 * 非顺序模式用主题浅蓝高亮，顺序模式用次要灰（与播放页一致）。
 * 右内边距收紧为 4dp（与列表行尾图标、FAB 右缘统一，M56）；按钮用紧凑自绘可点 Box 给标题留出空间。
 *
 * 手势仅作用在左侧「封面 + 歌名/歌手」区域（不与右侧按钮冲突）：
 * - 点击 → 进入歌曲详情页
 * - **向下滑**（位移超过 24dp）→ 进入歌曲详情页
 * 右侧四个按钮各自独立响应。
 */
@Composable
fun MiniPlayerBar(
    ui: PlaybackUi,
    coverPath: String?,
    playMode: PlayMode,
    onOpenDetail: () -> Unit,
    onCycleMode: () -> Unit,
    onPrev: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val barColor = Color(0xFF161A20)
    val thresholdPx = with(LocalDensity.current) { 24.dp.toPx() }
    val hasCover = !coverPath.isNullOrEmpty() && File(coverPath).isFile
    val iconTint = Color(0xFFF2F5F8)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        // 右内边距 4dp：与列表行尾图标 / FAB 的右缘一致（M56 收紧）
        modifier = modifier.fillMaxWidth().background(barColor)
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    ) {
        // 左侧区域（封面 + 歌名/歌手）：承载点击/下滑手势
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var totalDy = 0f
                        var totalDx = 0f
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                // 松手时判定：向下滑超过阈值（且以纵向为主）或单纯点击 → 打开详情
                                val moved = abs(totalDx) + abs(totalDy)
                                val downSwipe = totalDy >= thresholdPx && totalDy > abs(totalDx)
                                if (downSwipe || moved < 24f) onOpenDetail()
                                break
                            }
                            totalDx = change.position.x - down.position.x
                            totalDy = change.position.y - down.position.y
                        }
                    }
                }
                .padding(vertical = 4.dp),
        ) {
            // 圆形封面（56dp）；无封面用深色圆 + 音符图标
            Box(
                modifier = Modifier.size(56.dp).clip(CircleShape).background(Color(0xFF22262E)),
                contentAlignment = Alignment.Center,
            ) {
                if (hasCover) {
                    AsyncImage(
                        model = File(coverPath!!),
                        contentDescription = "封面",
                        modifier = Modifier.size(56.dp).clip(CircleShape),
                    )
                } else {
                    Icon(
                        Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = Color(0xFFB8C4D0),
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    ui.title.ifEmpty { "—" },
                    color = Color(0xFFF2F5F8),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.size(2.dp))
                Text(
                    ui.artist.ifEmpty { "未知歌手" },
                    color = Color(0xFF8C98A4),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        // ① 播放模式（循环方式）：顺序 → 随机 → 单曲循环，单按钮循环切换
        MiniIconButton(onClick = onCycleMode, size = 36.dp) {
            Icon(
                when (playMode) {
                    PlayMode.SHUFFLE -> Icons.Default.Shuffle
                    PlayMode.REPEAT_ONE -> Icons.Default.RepeatOne
                    PlayMode.SEQUENTIAL -> Icons.Default.Repeat
                },
                contentDescription = playMode.label,
                tint = if (playMode == PlayMode.SEQUENTIAL) Color(0xFF9FB3C8) else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
        }
        // ② 上一首
        MiniIconButton(onClick = onPrev, size = 36.dp) {
            Icon(
                Icons.Default.SkipPrevious,
                contentDescription = "上一首",
                tint = iconTint,
                modifier = Modifier.size(28.dp),
            )
        }
        Spacer(Modifier.width(2.dp))
        // ③ 圆形描边播放/暂停（居中突出，尺寸与旧版一致 44dp）
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .border(1.5.dp, Color(0xFFE8EDF2), CircleShape)
                .clickable(onClick = onTogglePlay),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (ui.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (ui.isPlaying) "暂停" else "播放",
                tint = iconTint,
                modifier = Modifier.size(24.dp),
            )
        }
        // ④ 下一首
        MiniIconButton(onClick = onNext, size = 36.dp) {
            Icon(
                Icons.Default.SkipNext,
                contentDescription = "下一首",
                tint = iconTint,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

/**
 * 迷你条紧凑图标按钮：固定尺寸圆形可点区域（默认 ripple）+ 居中图标。
 * 不用 M3 IconButton 的 48dp 最小占位，避免 4 个按钮把歌名挤没（M56）。
 */
@Composable
private fun MiniIconButton(
    onClick: () -> Unit,
    size: Dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier.size(size).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}
