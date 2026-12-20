package io.github.xyxio.xplayer.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.xyxio.xplayer.data.db.MediaTrack
import io.github.xyxio.xplayer.data.repo.ScanState
import io.github.xyxio.xplayer.domain.MediaKind
import io.github.xyxio.xplayer.ui.formatDuration

private val TABS = listOf("歌曲", "专辑", "艺人", "文件夹")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onPlay: (List<MediaTrack>, Int) -> Unit = { _, _ -> },
    onOpenPlayer: () -> Unit = {},
) {
    val kind by viewModel.kind.collectAsState()
    val scanState by viewModel.scanState.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("XPlayer") },
                actions = {
                    IconButton(onClick = viewModel::rescan) {
                        if (scanState == ScanState.Running) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "重新扫描")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            // 音乐 / 视频 切换
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                MediaKind.entries.forEachIndexed { i, k ->
                    SegmentedButton(
                        selected = kind == k,
                        onClick = { viewModel.setKind(k) },
                        shape = SegmentedButtonDefaults.itemShape(i, MediaKind.entries.size),
                        icon = {
                            Icon(
                                if (k == MediaKind.AUDIO) Icons.Default.MusicNote else Icons.Default.PlayArrow,
                                contentDescription = null,
                            )
                        },
                    ) {
                        Text(if (k == MediaKind.AUDIO) "音乐" else "视频")
                    }
                }
            }

            TabRow(selectedTabIndex = tab) {
                TABS.forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
                }
            }

            when (tab) {
                0 -> SongsTab(viewModel, onPlay)
                1 -> {
                    val albums by viewModel.albums.collectAsState()
                    SimpleListTab(albums.map { it.name to it.count }, "专辑")
                }
                2 -> {
                    val artists by viewModel.artists.collectAsState()
                    SimpleListTab(artists.map { it.name to it.count }, "艺人")
                }
                3 -> FoldersTab(viewModel, onPlay)
            }
        }
    }
}

@Composable
private fun SongsTab(viewModel: LibraryViewModel, onPlay: (List<MediaTrack>, Int) -> Unit) {
    val tracks by viewModel.tracks.collectAsState()
    if (tracks.isEmpty()) {
        EmptyHint()
        return
    }
    LazyColumn(contentPadding = PaddingValues(vertical = 4.dp)) {
        items(tracks, key = { it.id }) { track ->
            TrackRow(track, onClick = { onPlay(tracks, tracks.indexOf(track)) })
        }
    }
}

@Composable
private fun TrackRow(track: MediaTrack, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                buildString {
                    track.artist?.let { append(it).append(" · ") }
                    append(formatDuration(track.durationMs))
                    track.bitrate.takeIf { it > 0 }?.let { append(" · ").append(it / 1000).append("kbps") }
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingContent = {
            Icon(
                if (track.kind == MediaKind.AUDIO.value) Icons.Default.Album else Icons.Default.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun SimpleListTab(rows: List<Pair<String, Int>>, label: String) {
    if (rows.isEmpty()) {
        EmptyHint(label)
        return
    }
    LazyColumn {
        items(rows, key = { it.first }) { (name, count) ->
            ListItem(
                headlineContent = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingContent = { Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant) },
            )
        }
    }
}

@Composable
private fun FoldersTab(viewModel: LibraryViewModel, onPlay: (List<MediaTrack>, Int) -> Unit) {
    val folders by viewModel.folders.collectAsState()
    val tracks by viewModel.tracks.collectAsState()
    if (folders.isEmpty()) {
        EmptyHint("文件夹")
        return
    }
    LazyColumn {
        items(folders, key = { it.path }) { folder ->
            ListItem(
                headlineContent = {
                    Text(folder.path.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                supportingContent = {
                    Text(
                        "${folder.count} 项 · ${formatDuration(folder.totalDurationMs)}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingContent = { Icon(Icons.Default.Folder, contentDescription = null) },
                modifier = Modifier.clickable {
                    val inFolder = tracks.filter { it.parentPath == folder.path }
                    if (inFolder.isNotEmpty()) onPlay(inFolder, 0)
                },
            )
        }
    }
}

@Composable
private fun EmptyHint(label: String = "歌曲") {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("还没有$label", style = MaterialTheme.typography.titleMedium)
            Text(
                "点右上角重新扫描媒体库",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
