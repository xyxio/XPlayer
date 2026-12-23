package io.github.xyxio.xplayer.ui.library

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.xyxio.xplayer.playback.PlaybackUi
import java.io.File
import kotlin.math.abs

/**
 * 底部迷你播放条（仿截图样式）：
 * 深色背景横幅，左侧圆形封面图（无封面显示音符图标），中间歌名 + 歌手，
 * 右侧圆形描边播放/暂停按钮 + 下一首按钮。
 *
 * 手势仅作用在左侧「封面 + 歌名/歌手」区域（不与右侧按钮冲突）：
 * - 点击 → 进入歌曲详情页
 * - **向下滑**（位移超过 48dp）→ 进入歌曲详情页
 * 右侧播放/暂停、下一首按钮各自独立响应。
 */
@Composable
fun MiniPlayerBar(
    ui: PlaybackUi,
    coverPath: String?,
    onOpenDetail: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val barColor = Color(0xFF161A20)
    val thresholdPx = with(LocalDensity.current) { 24.dp.toPx() }
    val hasCover = !coverPath.isNullOrEmpty() && File(coverPath).isFile

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().background(barColor).padding(horizontal = 16.dp, vertical = 10.dp),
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
        Spacer(Modifier.width(8.dp))
        // 右侧：圆形描边播放/暂停 + 下一首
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
                tint = Color(0xFFF2F5F8),
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(6.dp))
        IconButton(onClick = onNext) {
            Icon(
                Icons.Default.SkipNext,
                contentDescription = "下一首",
                tint = Color(0xFFF2F5F8),
                modifier = Modifier.size(28.dp),
            )
        }
    }
}
