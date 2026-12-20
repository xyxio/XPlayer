package io.github.xyxio.xplayer.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image as FImage
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.xyxio.xplayer.data.db.MediaTrack
import io.github.xyxio.xplayer.data.db.PlaylistWithCount
import io.github.xyxio.xplayer.data.prefs.SongDisplaySettings
import io.github.xyxio.xplayer.domain.MediaKind
import io.github.xyxio.xplayer.ui.formatDuration
import io.github.xyxio.xplayer.ui.formatLabel
import coil3.compose.AsyncImage
import java.io.File

private val AUDIO_TABS = listOf("全部歌曲", "歌单")
private val VIDEO_TABS = listOf("视频", "专辑", "艺人", "文件夹")

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onPlay: (List<MediaTrack>, Int) -> Unit = { _, _ -> },
    onOpenPlayer: () -> Unit = {},
) {
    val kind by viewModel.kind.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(kind) { tab = 0 }

    val uploaded by viewModel.uploadedTracks.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val selectedPlaylist by viewModel.selectedPlaylist.collectAsState()
    val playlistSongs by viewModel.playlistSongs.collectAsState()
    val selectedPlaylistName by viewModel.selectedPlaylistName.collectAsState()
    val importState by viewModel.importState.collectAsState()
    val display by viewModel.display.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(importState) {
        importState?.let {
            snackbarHostState.showSnackbar(it.summary)
            viewModel.clearImportState()
        }
    }

    // ---------- 弹窗状态 ----------
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var pendingAddTracks by remember { mutableStateOf<List<MediaTrack>>(emptyList()) }
    var addToPlaylistFor by remember { mutableStateOf<MediaTrack?>(null) }
    var addSongsTo by remember { mutableStateOf<Long?>(null) }
    var renameTarget by remember { mutableStateOf<PlaylistWithCount?>(null) }
    var deleteTarget by remember { mutableStateOf<PlaylistWithCount?>(null) }
    var deleteSongTarget by remember { mutableStateOf<MediaTrack?>(null) }
    var showDisplaySettings by remember { mutableStateOf(false) }

    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importSongs(uris)
    }

    val isAudio = kind == MediaKind.AUDIO
    val inPlaylistDetail = isAudio && tab == 1 && selectedPlaylist != null

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            when {
                isAudio && tab == 0 -> ExtendedFloatingActionButton(
                    onClick = { importPicker.launch(arrayOf("*/*")) },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("导入歌曲") },
                )
                isAudio && tab == 1 && selectedPlaylist == null -> ExtendedFloatingActionButton(
                    onClick = { showCreatePlaylist = true },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("新建歌单") },
                )
                inPlaylistDetail -> FloatingActionButton(
                    onClick = { addSongsTo = selectedPlaylist },
                ) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "添加歌曲")
                }
            }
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

            if (isAudio) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TabRow(selectedTabIndex = tab, modifier = Modifier.weight(1f)) {
                        AUDIO_TABS.forEachIndexed { i, t ->
                            Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
                        }
                    }
                    IconButton(onClick = { showDisplaySettings = true }) {
                        Icon(
                            Icons.Default.Tune,
                            contentDescription = "歌曲显示设置",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                when (tab) {
                    0 -> AllSongsTab(
                        tracks = uploaded,
                        display = display,
                        onPlay = onPlay,
                        onAddToPlaylist = { addToPlaylistFor = it },
                        onDelete = { deleteSongTarget = it },
                    )
                    1 -> {
                        val pid = selectedPlaylist
                        if (pid == null) {
                            PlaylistListTab(
                                playlists = playlists,
                                onOpen = { viewModel.openPlaylist(it) },
                                onRename = { renameTarget = it },
                                onDelete = { deleteTarget = it },
                            )
                        } else {
                            PlaylistDetailTab(
                                name = selectedPlaylistName,
                                songs = playlistSongs,
                                display = display,
                                onBack = { viewModel.closePlaylist() },
                                onPlay = onPlay,
                                onRemove = { track -> viewModel.removeFromPlaylist(pid, track.id) },
                            )
                        }
                    }
                }
            } else {
                TabRow(selectedTabIndex = tab) {
                    VIDEO_TABS.forEachIndexed { i, t ->
                        Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
                    }
                }
                when (tab) {
                    0 -> VideoListTab(viewModel, onPlay)
                    1 -> {
                        val albums by viewModel.albums.collectAsState()
                        SimpleListTab(albums.map { it.name to it.count }, "专辑")
                    }
                    2 -> {
                        val artists by viewModel.artists.collectAsState()
                        SimpleListTab(artists.map { it.name to it.count }, "艺人")
                    }
                    else -> FoldersTab(viewModel, onPlay)
                }
            }
        }
    }

    // ---------- 弹窗 ----------
    if (showDisplaySettings) {
        SongDisplaySettingsDialog(
            settings = display,
            onToggleAll = { viewModel.setDisplayAll(it) },
            onUpdate = { transform -> viewModel.updateDisplay(transform) },
            onDismiss = { showDisplaySettings = false },
        )
    }

    if (showCreatePlaylist) {
        NameDialog(
            title = if (pendingAddTracks.isEmpty()) "新建歌单" else "新建歌单并添加 ${pendingAddTracks.size} 首",
            initial = "",
            confirmLabel = "创建",
            onDismiss = { showCreatePlaylist = false; pendingAddTracks = emptyList() },
            onConfirm = { name ->
                viewModel.createPlaylist(name, addTracks = pendingAddTracks)
                pendingAddTracks = emptyList()
                showCreatePlaylist = false
            },
        )
    }

    renameTarget?.let { target ->
        NameDialog(
            title = "重命名歌单",
            initial = target.name,
            confirmLabel = "保存",
            onDismiss = { renameTarget = null },
            onConfirm = { name ->
                viewModel.renamePlaylist(target.id, name)
                renameTarget = null
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除歌单") },
            text = { Text("确定删除歌单「${target.name}」吗？歌单里的歌曲不会被删除。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deletePlaylist(target.id)
                    deleteTarget = null
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } },
        )
    }

    addToPlaylistFor?.let { track ->
        AddToPlaylistDialog(
            track = track,
            playlists = playlists,
            onDismiss = { addToPlaylistFor = null },
            onPick = { pid, name ->
                viewModel.addToPlaylist(pid, listOf(track))
                addToPlaylistFor = null
                // 提示
            },
            onCreateNew = {
                pendingAddTracks = listOf(track)
                addToPlaylistFor = null
                showCreatePlaylist = true
            },
        )
    }

    addSongsTo?.let { pid ->
        val existing = playlistSongs.map { it.id }.toSet()
        AddSongsDialog(
            uploaded = uploaded,
            existingIds = existing,
            onDismiss = { addSongsTo = null },
            onConfirm = { tracks ->
                viewModel.addToPlaylist(pid, tracks)
                addSongsTo = null
            },
        )
    }

    deleteSongTarget?.let { track ->
        AlertDialog(
            onDismissRequest = { deleteSongTarget = null },
            title = { Text("删除歌曲") },
            text = { Text("将从私有曲库删除「${track.title}」，同时移除私有文件和所在歌单中的记录。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteUploaded(track)
                    deleteSongTarget = null
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleteSongTarget = null }) { Text("取消") } },
        )
    }
}

// ---------- 全部歌曲 ----------
@Composable
private fun AllSongsTab(
    tracks: List<MediaTrack>,
    display: SongDisplaySettings,
    onPlay: (List<MediaTrack>, Int) -> Unit,
    onAddToPlaylist: (MediaTrack) -> Unit,
    onDelete: (MediaTrack) -> Unit,
) {
    if (tracks.isEmpty()) {
        EmptyHint(
            title = "还没有上传歌曲",
            subtitle = "点右下角「导入歌曲」，从手机里选择音频文件\n可同时选中同名 .lrc 歌词，歌词会自动关联",
        )
        return
    }
    LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp)) {
        items(tracks, key = { it.id }) { track ->
            TrackRow(
                track = track,
                display = display,
                onClick = { onPlay(tracks, tracks.indexOf(track)) },
                trailing = {
                    TrackMenu(
                        track = track,
                        onAddToPlaylist = { onAddToPlaylist(track) },
                        onDelete = { onDelete(track) },
                    )
                },
            )
        }
    }
}

/**
 * 歌曲/视频行：歌名固定显示；封面、歌手、专辑、时长、码率、格式受 [display] 全局开关控制。
 * 视频列表固定显示时长（不参与歌曲显示设置）。
 */
@Composable
private fun TrackRow(
    track: MediaTrack,
    display: SongDisplaySettings = SongDisplaySettings.DEFAULTS,
    isAudioRow: Boolean = true,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    val isAudio = isAudioRow && track.kind == MediaKind.AUDIO.value
    val showCover = !isAudio || display.cover
    val showSub = if (isAudio) display.anySubInfo else true
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    ) {
        if (showCover) {
            CoverThumb(track)
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showSub) {
                val sub = subInfo(track, if (isAudio) display else null)
                if (sub.isNotEmpty()) {
                    Text(
                        sub,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        trailing()
    }
}

/** 副信息拼接：歌手 · 专辑 · 时长 · 码率 · 格式（按开关） */
private fun subInfo(track: MediaTrack, display: SongDisplaySettings?): String {
    val d = display ?: return buildString {
        append(formatDuration(track.durationMs))
        track.bitrate.takeIf { it > 0 }?.let { append(" · ").append(it / 1000).append("kbps") }
    }
    return buildList {
        if (d.artist) track.artist?.takeIf { it.isNotBlank() }?.let { add(it) }
        if (d.album) track.album?.takeIf { it.isNotBlank() }?.let { add(it) }
        if (d.duration) add(formatDuration(track.durationMs))
        if (d.bitrate) track.bitrate.takeIf { it > 0 }?.let { add("${it / 1000}kbps") }
        if (d.format) formatLabel(track.mimeType, track.filePath)?.let { add(it) }
    }.joinToString(" · ")
}

/** 封面缩略图：有内嵌封面用 Coil 加载真实图片，否则显示占位音符图标 */
@Composable
private fun CoverThumb(track: MediaTrack) {
    val path = track.coverPath
    Box(
        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (!path.isNullOrEmpty() && File(path).isFile) {
            AsyncImage(
                model = File(path),
                contentDescription = "封面",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                if (track.kind == MediaKind.VIDEO.value) Icons.Default.PlayArrow else Icons.Default.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun TrackMenu(
    track: MediaTrack,
    onAddToPlaylist: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "更多")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("添加到歌单") },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null) },
                onClick = { expanded = false; onAddToPlaylist() },
            )
            DropdownMenuItem(
                text = { Text("删除歌曲") },
                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                onClick = { expanded = false; onDelete() },
            )
        }
    }
}

// ---------- 歌单列表 ----------
@Composable
private fun PlaylistListTab(
    playlists: List<PlaylistWithCount>,
    onOpen: (Long) -> Unit,
    onRename: (PlaylistWithCount) -> Unit,
    onDelete: (PlaylistWithCount) -> Unit,
) {
    if (playlists.isEmpty()) {
        EmptyHint(
            title = "还没有歌单",
            subtitle = "点右下角「新建歌单」，把喜欢的歌整理到一起",
        )
        return
    }
    LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp)) {
        items(playlists, key = { it.id }) { pl ->
            var menu by remember { mutableStateOf(false) }
            ListItem(
                headlineContent = { Text(pl.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text("${pl.count} 首歌曲") },
                trailingContent = {
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "更多")
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("重命名") },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                onClick = { menu = false; onRename(pl) },
                            )
                            DropdownMenuItem(
                                text = { Text("删除歌单") },
                                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                                onClick = { menu = false; onDelete(pl) },
                            )
                        }
                    }
                },
                modifier = Modifier.clickable { onOpen(pl.id) },
            )
        }
    }
}

// ---------- 歌单详情 ----------
@Composable
private fun PlaylistDetailTab(
    name: String,
    songs: List<MediaTrack>,
    display: SongDisplaySettings,
    onBack: () -> Unit,
    onPlay: (List<MediaTrack>, Int) -> Unit,
    onRemove: (MediaTrack) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回歌单列表")
            }
            Text(
                name.ifEmpty { "歌单" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${songs.size} 首",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider()
        if (songs.isEmpty()) {
            EmptyHint(
                title = "歌单还是空的",
                subtitle = "点右下角按钮，从「全部歌曲」里挑选歌曲加入歌单",
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp)) {
                items(songs, key = { it.id }) { track ->
                    TrackRow(
                        track = track,
                        display = display,
                        onClick = { onPlay(songs, songs.indexOf(track)) },
                        trailing = {
                            IconButton(onClick = { onRemove(track) }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "移出歌单",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}

// ---------- 弹窗组件 ----------
/**
 * 歌曲显示设置面板：总开关「全部显示」+ 六个单项开关；歌名固定显示不可关。
 * 改动即时生效并持久化（DataStore）。
 */
@Composable
private fun SongDisplaySettingsDialog(
    settings: SongDisplaySettings,
    onToggleAll: (Boolean) -> Unit,
    onUpdate: ((SongDisplaySettings) -> SongDisplaySettings) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("歌曲显示设置") },
        text = {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("全部显示", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "关闭后只显示歌名",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = settings.all, onCheckedChange = onToggleAll)
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                DisplayToggleRow("歌名", "始终显示，不可关闭", checked = true, enabled = false, onChange = {})
                DisplayToggleRow("封面", "内嵌封面图（无封面显示占位图标）", settings.cover) { on ->
                    onUpdate { it.copy(cover = on) }
                }
                DisplayToggleRow("歌手", null, settings.artist) { on ->
                    onUpdate { it.copy(artist = on) }
                }
                DisplayToggleRow("专辑", null, settings.album) { on ->
                    onUpdate { it.copy(album = on) }
                }
                DisplayToggleRow("时长", null, settings.duration) { on ->
                    onUpdate { it.copy(duration = on) }
                }
                DisplayToggleRow("码率", null, settings.bitrate) { on ->
                    onUpdate { it.copy(bitrate = on) }
                }
                DisplayToggleRow("格式", "如 MP3 / FLAC / M4A", settings.format) { on ->
                    onUpdate { it.copy(format = on) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } },
    )
}

@Composable
private fun DisplayToggleRow(
    label: String,
    hint: String?,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) {
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("歌单名称") },
                placeholder = { Text("例如：通勤路上") },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank(),
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun AddToPlaylistDialog(
    track: MediaTrack,
    playlists: List<PlaylistWithCount>,
    onDismiss: () -> Unit,
    onPick: (Long, String) -> Unit,
    onCreateNew: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加到歌单") },
        text = {
            Column {
                Text(
                    track.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                if (playlists.isEmpty()) {
                    Text("还没有歌单，先新建一个吧", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                        playlists.forEach { pl ->
                            ListItem(
                                headlineContent = { Text(pl.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text("${pl.count} 首") },
                                modifier = Modifier.clickable { onPick(pl.id, pl.name) },
                            )
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                TextButton(onClick = onCreateNew, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("新建歌单并添加")
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
private fun AddSongsDialog(
    uploaded: List<MediaTrack>,
    existingIds: Set<Long>,
    onDismiss: () -> Unit,
    onConfirm: (List<MediaTrack>) -> Unit,
) {
    val candidates = uploaded.filter { it.id !in existingIds }
    val selected = remember { mutableStateOf(setOf<Long>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加歌曲到歌单") },
        text = {
            if (candidates.isEmpty()) {
                Text(
                    if (uploaded.isEmpty()) "曲库里还没有歌曲，请先到「全部歌曲」导入"
                    else "全部歌曲都已在歌单中",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    candidates.forEach { track ->
                        val checked = track.id in selected.value
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable {
                                selected.value = if (checked) selected.value - track.id else selected.value + track.id
                            }.padding(vertical = 4.dp),
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { on ->
                                    selected.value = if (on) selected.value + track.id else selected.value - track.id
                                },
                            )
                            Column(Modifier.weight(1f)) {
                                Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    buildString {
                                        track.artist?.let { append(it).append(" · ") }
                                        append(formatDuration(track.durationMs))
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(candidates.filter { it.id in selected.value }) },
                enabled = selected.value.isNotEmpty(),
            ) { Text("添加") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

// ---------- 视频相关（保持原有视图） ----------
@Composable
private fun VideoListTab(viewModel: LibraryViewModel, onPlay: (List<MediaTrack>, Int) -> Unit) {
    val tracks by viewModel.tracks.collectAsState()
    if (tracks.isEmpty()) {
        EmptyHint(title = "还没有视频", subtitle = "把视频放到手机 Movies 等目录后重新打开应用")
        return
    }
    LazyColumn(contentPadding = PaddingValues(vertical = 4.dp)) {
        items(tracks, key = { it.id }) { track ->
            TrackRow(track = track, isAudioRow = false, onClick = { onPlay(tracks, tracks.indexOf(track)) })
        }
    }
}

@Composable
private fun SimpleListTab(rows: List<Pair<String, Int>>, label: String) {
    if (rows.isEmpty()) {
        EmptyHint(title = "还没有$label", subtitle = "")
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
        EmptyHint(title = "还没有文件夹", subtitle = "")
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
private fun EmptyHint(title: String, subtitle: String = "") {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 32.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
