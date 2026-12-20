package io.github.xyxio.xplayer.ui.player

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.animateScrollBy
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import io.github.xyxio.xplayer.playback.PlayerViewModel
import io.github.xyxio.xplayer.ui.formatDuration

@Composable
fun PlayerScreen(viewModel: PlayerViewModel, onBack: () -> Unit) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var showLyrics by remember { mutableStateOf(false) }
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    val coverPath by viewModel.coverPath.collectAsStateWithLifecycle()

    LaunchedEffect(ui.currentIndex) { viewModel.loadLyricsFor(ui.currentIndex) }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            Row(verticalAlignment = Alignment.CenterVertically) {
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
                                model = ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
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
        Spacer(Modifier.height(16.dp))
    }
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
