package io.github.xyxio.xplayer.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image as FImage
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.xyxio.xplayer.data.db.MediaTrack
import io.github.xyxio.xplayer.data.db.PlaylistWithCount
import io.github.xyxio.xplayer.data.prefs.SongDisplaySettings
import io.github.xyxio.xplayer.data.prefs.LyricFolderSettings
import io.github.xyxio.xplayer.data.prefs.VideoDisplaySettings
import io.github.xyxio.xplayer.data.repo.MediaRepository
import io.github.xyxio.xplayer.domain.MediaKind
import io.github.xyxio.xplayer.playback.PlayMode
import io.github.xyxio.xplayer.playback.PlaybackUi
import io.github.xyxio.xplayer.playback.PlayerViewModel
import io.github.xyxio.xplayer.ui.EditTagsDialog
import io.github.xyxio.xplayer.ui.formatDuration
import io.github.xyxio.xplayer.video.VideoPlayerViewModel
import io.github.xyxio.xplayer.ui.formatLabel
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 列表多选状态（歌单详情 / 视频播放单详情共用一套）：
 * - [active] 是否处于多选模式；
 * - [ids] 当前选中的曲目 id 集合。
 * 进入/退出详情页或切换 音乐/视频 时由 LibraryScreen 的 LaunchedEffect 自动退出并清空。
 */
private class SelectionState {
    var active by mutableStateOf(false)
    var ids by mutableStateOf<Set<Long>>(emptySet())
    fun enter(firstId: Long? = null) {
        active = true
        ids = if (firstId != null) setOf(firstId) else emptySet()
    }
    fun toggle(id: Long) { ids = if (id in ids) ids - id else ids + id }
    fun setAll(all: Set<Long>) { ids = all }
    fun clear() { ids = emptySet() }
    fun exit() { active = false; ids = emptySet() }
}

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onPlay: (List<MediaTrack>, Int) -> Unit = { _, _ -> },
    onOpenPlayer: () -> Unit = {},
    playerVm: PlayerViewModel? = null,
) {
    val kind by viewModel.kind.collectAsState()
    // 迷你播放条状态：当前播放（音频）与封面
    val nowPlaying by (playerVm?.ui?.collectAsState() ?: remember { androidx.compose.runtime.mutableStateOf(PlaybackUi()) })
    val miniCoverPath by (playerVm?.coverPath?.collectAsState() ?: remember { androidx.compose.runtime.mutableStateOf<String?>(null) })
    // 迷你播放条的播放模式（顺序/随机/单曲循环）：与播放页同一份状态（M56 迷你条新增循环方式按钮）
    val miniPlayMode by (playerVm?.playMode?.collectAsState() ?: remember { androidx.compose.runtime.mutableStateOf(PlayMode.SEQUENTIAL) })
    // 歌曲行点击：若点的正是当前正在播放的歌曲 → 进入歌曲详情页；否则在底部迷你播放条开始播放
    val audioPlay: (List<MediaTrack>, Int) -> Unit = { tracks, index ->
        val t = tracks.getOrNull(index)
        if (t != null && nowPlaying.hasMedia && nowPlaying.currentTrackId == t.id) onOpenPlayer()
        else onPlay(tracks, index)
    }
    // 音乐侧已取消「全部歌曲」Tab：音乐 = 歌单列表 → 歌单详情（与视频播放单结构对称），不再有 Tab 状态
    val playlists by viewModel.playlists.collectAsState()
    val selectedPlaylist by viewModel.selectedPlaylist.collectAsState()
    val playlistSongs by viewModel.playlistSongs.collectAsState()
    val selectedPlaylistName by viewModel.selectedPlaylistName.collectAsState()
    val importState by viewModel.importState.collectAsState()
    val display by viewModel.display.collectAsState()
    val videoDisplay by viewModel.videoDisplay.collectAsState()
    val videoPlaylists by viewModel.videoPlaylists.collectAsState()
    val selectedVideoPlaylist by viewModel.selectedVideoPlaylist.collectAsState()
    val videoPlaylistSongs by viewModel.videoPlaylistSongs.collectAsState()
    val selectedVideoPlaylistName by viewModel.selectedVideoPlaylistName.collectAsState()
    val showRecentVideos by viewModel.showRecentVideos.collectAsState()
    val recentVideos by viewModel.recentVideos.collectAsState()
    val videoTracks by viewModel.tracks.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val trimState by viewModel.trimState.collectAsState()
    val videoImportState by viewModel.videoImportState.collectAsState()
    val folderImportState by viewModel.folderImportState.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(importState) {
        importState?.let {
            snackbarHostState.showSnackbar(it.summary)
            viewModel.clearImportState()
        }
    }

    LaunchedEffect(videoImportState) {
        videoImportState?.let {
            snackbarHostState.showSnackbar(it.summary)
            viewModel.clearVideoImportState()
        }
    }

    LaunchedEffect(folderImportState) {
        folderImportState?.let {
            snackbarHostState.showSnackbar(it.summary)
            viewModel.clearFolderImportState()
        }
    }

    LaunchedEffect(trimState) {
        when (val s = trimState) {
            is MediaRepository.TrimState.Done -> {
                snackbarHostState.showSnackbar(s.message)
                viewModel.clearTrimState()
            }
            is MediaRepository.TrimState.Failed -> {
                snackbarHostState.showSnackbar("裁剪失败：${s.message}")
                viewModel.clearTrimState()
            }
            else -> {}
        }
    }

    // ---------- 弹窗状态 ----------
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var pendingAddTracks by remember { mutableStateOf<List<MediaTrack>>(emptyList()) }
    var addToPlaylistFor by remember { mutableStateOf<MediaTrack?>(null) }
    var renameTarget by remember { mutableStateOf<PlaylistWithCount?>(null) }
    var deleteTarget by remember { mutableStateOf<PlaylistWithCount?>(null) }
    var deleteSongTarget by remember { mutableStateOf<MediaTrack?>(null) }
    var showDisplaySettings by remember { mutableStateOf(false) }
    var showVideoDisplaySettings by remember { mutableStateOf(false) }
    // 音乐设置左侧抽屉（在歌单列表页从左边缘右滑拉出，宽 3/4 屏宽）：歌词文件夹管理
    val lyricFolders by viewModel.lyricFolders.collectAsState()
    // 待确认移除的歌词文件夹（treeUri；非空时弹确认对话框）
    var lyricFolderRemoveTarget by remember { mutableStateOf<String?>(null) }
    // 歌词文件夹选择器（OpenDocumentTree；授权在回调里持久化）
    val lyricFolderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            viewModel.addLyricFolder(treeUri)
        }
    }
    // 视频播放单 / 最近播放 弹窗状态
    var showCreateVideoPlaylist by remember { mutableStateOf(false) }
    var pendingVideoTracks by remember { mutableStateOf<List<MediaTrack>>(emptyList()) }
    var videoRenameTarget by remember { mutableStateOf<PlaylistWithCount?>(null) }
    var videoDeleteTarget by remember { mutableStateOf<PlaylistWithCount?>(null) }
    var addVideoToPlaylistFor by remember { mutableStateOf<MediaTrack?>(null) }
    var editTagsTarget by remember { mutableStateOf<MediaTrack?>(null) }
    var trimTarget by remember { mutableStateOf<MediaTrack?>(null) }
    // 视频行「移出播放单」二次确认目标（视频 + 所属播放单 id）
    var videoRemoveTarget by remember { mutableStateOf<Pair<Long, MediaTrack>?>(null) }
    // 「添加歌曲 / 添加视频」方式选择弹窗：true = 选文件，false = 选文件夹
    var showAddMediaDialog by remember { mutableStateOf(false) }
    // ---------- 批量多选（歌单详情 / 视频播放单详情） ----------
    val scope = rememberCoroutineScope()
    val selection = remember { SelectionState() }
    var batchRemoveTracks by remember { mutableStateOf<List<MediaTrack>?>(null) }
    var batchAddTracks by remember { mutableStateOf<List<MediaTrack>?>(null) }
    // 离开详情页 / 切换音乐视频时退出多选
    LaunchedEffect(kind, selectedPlaylist, selectedVideoPlaylist) { selection.exit() }

    // 播放单内部「导入视频并加入播放单」：选完后导入，再把这些视频加入当前播放单
    val videoPickerForPlaylist = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importVideos(uris, addToVideoPlaylistId = selectedVideoPlaylist)
    }
    // 歌单详情内「添加歌曲」：同样走系统文件管理器选音频（可顺带选 .lrc），选中后自动加入当前歌单
    val songPickerForPlaylist = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importSongs(uris, addToPlaylistId = selectedPlaylist)
    }
    val isAudio = kind == MediaKind.AUDIO
    // 文件夹选择（系统目录选择器）：目录里的音频与视频一起加入——音乐侧加入当前歌单的歌曲 + 视频库；视频侧加入当前播放单的视频 + 歌曲库
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            if (isAudio) viewModel.importFolder(treeUri, addToPlaylistId = selectedPlaylist)
            else viewModel.importFolder(treeUri, addToVideoPlaylistId = selectedVideoPlaylist)
        }
    }

    val inPlaylistDetail = isAudio && selectedPlaylist != null
    val inVideoDetail = !isAudio && selectedVideoPlaylist != null
    val inRecentVideos = !isAudio && showRecentVideos
    val inVideoRoot = !isAudio && !inVideoDetail && !inRecentVideos

    // 返回键逐级返回（媒体库内层级，优先级从高到低）：
    // 歌单详情 → 歌单列表；最近播放页 → 视频播放单列表 → 视频根页
    androidx.activity.compose.BackHandler(enabled = isAudio && selectedPlaylist != null) {
        viewModel.closePlaylist()
    }
    androidx.activity.compose.BackHandler(enabled = !isAudio && inRecentVideos) {
        viewModel.closeRecentVideos()
    }
    androidx.activity.compose.BackHandler(enabled = !isAudio && inVideoDetail) {
        viewModel.closeVideoPlaylist()
    }
    // 多选模式：系统返回键先退出多选（后声明的 BackHandler 优先）
    androidx.activity.compose.BackHandler(enabled = selection.active) { selection.exit() }


    // 外层 BoxWithConstraints：承载左侧滑出抽屉（宽 3/4 屏宽、全高），叠在歌单页之上
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val totalWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
    val drawerWidthPx = totalWidthPx * 0.75f
    val density = LocalDensity.current
    val drawerScope = rememberCoroutineScope()
    var drawerOffset by remember(drawerWidthPx) { mutableFloatStateOf(-drawerWidthPx) }
    val drawerIsOpen = drawerOffset > -drawerWidthPx + 2f
    val pagerState = androidx.compose.foundation.pager.rememberPagerState { 2 }
    // 收尾动画任务：新动画/新拖动开始时取消旧动画，避免与手指拖动打架
    var drawerAnimJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val cancelDrawerAnimation: () -> Unit = {
        drawerAnimJob?.cancel()
        drawerAnimJob = null
    }
    val animateDrawerTo: (Float) -> Unit = { target ->
        drawerAnimJob?.cancel()
        drawerAnimJob = drawerScope.launch {
            val start = drawerOffset
            androidx.compose.animation.core.animate(start, target, 0f, androidx.compose.animation.core.tween(220)) { v, _ ->
                drawerOffset = v
            }
        }
    }
    /** 抽屉本体拖动松手：按末速度/当前位置收尾（向右快甩或仍偏开 → 展开；向左快甩或已过中点 → 收起） */
    val settleDrawerByPosition: (Float) -> Unit = { vx ->
        val open = when {
            vx > 400f -> true
            vx < -400f -> false
            else -> drawerOffset > -drawerWidthPx * 0.5f
        }
        animateDrawerTo(if (open) 0f else -drawerWidthPx)
    }
    /** 右侧空白遮罩拖动松手：等同点击——净向左拖了（相对起手位置）或向左快甩 → 关闭；反向拉回起点/向右 → 保持展开 */
    val settleDrawerFromScrim: (Float, Float) -> Unit = { startOffset, vx ->
        val pulledLeft = drawerOffset < startOffset - 4f
        animateDrawerTo(if (pulledLeft || vx < -400f) -drawerWidthPx else 0f)
    }
    val currentSettleDrawerBody by androidx.compose.runtime.rememberUpdatedState(settleDrawerByPosition)
    val currentSettleDrawerScrim by androidx.compose.runtime.rememberUpdatedState(settleDrawerFromScrim)
    val currentCancelDrawerAnimation by androidx.compose.runtime.rememberUpdatedState(cancelDrawerAnimation)
    androidx.activity.compose.BackHandler(enabled = drawerIsOpen) {
        animateDrawerTo(-drawerWidthPx)
    }

    // 歌单列表页全页右滑/左滑手势：挂在 Scaffold 外层 Box（祖先节点）上，正常命中链路先到子节点，
    // 普通点击与竖向滚动不消费；只在横向拖动过 touchSlop 后接管（M53 修复：原先全页透明覆盖 Box 把 FAB/歌单行/顶栏 Tab 点击全拦了）
    val playlistSwipeModifier = rememberPlaylistPageSwipeModifier(
        drawerWidthPx = drawerWidthPx,
        enabled = { isAudio && selectedPlaylist == null && !selection.active },
        currentOffset = { drawerOffset },
        onOffsetChange = { v ->
            currentCancelDrawerAnimation()
            drawerOffset = v
        },
        onSettle = animateDrawerTo,
        onSwipeLeft = { drawerScope.launch { pagerState.animateScrollToPage(1) } },
    )
    Box(Modifier.fillMaxSize().then(playlistSwipeModifier)) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // 底部迷你播放条：仅音乐侧且已有正在播放的歌曲时显示（点歌曲后在横幅里播放，而不是直接进详情页）
        bottomBar = {
            if (isAudio && nowPlaying.hasMedia && playerVm != null && !selection.active) {
                MiniPlayerBar(
                    ui = nowPlaying,
                    coverPath = miniCoverPath,
                    playMode = miniPlayMode,
                    onOpenDetail = onOpenPlayer,
                    onCycleMode = { playerVm.cyclePlayMode() },
                    onPrev = { playerVm.prev() },
                    onTogglePlay = { playerVm.playPause() },
                    onNext = { playerVm.next() },
                )
            }
        },
        floatingActionButton = {
            if (!selection.active) {
            when {
                isAudio && selectedPlaylist == null -> ExtendedFloatingActionButton(
                    onClick = { showCreatePlaylist = true },
                    // M56：右移 12dp，右缘距屏幕 4dp（原 16dp 太靠里；与行尾图标/迷你条右缘统一）
                    modifier = Modifier.offset(x = 12.dp),
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("新建歌单") },
                )
                // 歌单详情内：添加歌曲（弹窗选择：选文件 或 选文件夹——文件夹内音频+视频一起添加）
                inPlaylistDetail -> ExtendedFloatingActionButton(
                    onClick = { showAddMediaDialog = true },
                    modifier = Modifier.offset(x = 12.dp),
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("添加歌曲") },
                )
                inVideoRoot -> Column(horizontalAlignment = Alignment.End, modifier = Modifier.offset(x = 12.dp)) {
                    // MX 式：右下角「最近播放」直达按钮
                    FloatingActionButton(
                        onClick = { viewModel.openRecentVideos() },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ) {
                        Icon(Icons.Default.History, contentDescription = "最近播放")
                    }
                    Spacer(Modifier.height(12.dp))
                    ExtendedFloatingActionButton(
                        onClick = { showCreateVideoPlaylist = true },
                        icon = { Icon(Icons.Default.Add, contentDescription = null) },
                        text = { Text("新建播放单") },
                    )
                }
                // 播放单详情内：添加视频（弹窗选择：选文件 或 选文件夹——文件夹内视频+音频一起添加）
                inVideoDetail -> ExtendedFloatingActionButton(
                    onClick = { showAddMediaDialog = true },
                    modifier = Modifier.offset(x = 12.dp),
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("添加视频") },
                )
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

            // 对称 2 页 Pager：0=音乐（歌单列表→歌单详情） 1=视频（播放单列表→最近播放→播放单详情）。
            // 音乐页与视频页左右滑动互相切换；SegmentedButton 点击与滑动双向同步
            // （pagerState 声明在外层 BoxWithConstraints，供歌单页全页右滑手柄程序化切页）
            LaunchedEffect(kind) {
                val target = if (kind == MediaKind.VIDEO) 1 else 0
                if (pagerState.currentPage != target) pagerState.scrollToPage(target)
            }
            LaunchedEffect(pagerState.currentPage) {
                val k = if (pagerState.currentPage == 1) MediaKind.VIDEO else MediaKind.AUDIO
                if (kind != k) viewModel.setKind(k)
            }
            // 内容区（音乐/视频 Pager + 底部手势提示）
            Box(Modifier.fillMaxWidth().weight(1f)) {
                androidx.compose.foundation.pager.HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    // 歌单详情 / 播放单详情 / 最近播放页内禁止左右滑切页（应先用返回键退出子层级），两侧对称
                    userScrollEnabled = !((kind == MediaKind.VIDEO && (inVideoDetail || inRecentVideos)) || (isAudio && inPlaylistDetail)),
                ) { page ->
                    when (page) {
                        // 音乐页（与视频页对称）：根页 = 歌单列表，进入后 = 歌单详情（歌曲列表）
                        0 -> {
                            val pid = selectedPlaylist
                            if (pid == null) {
                                PlaylistListTab(
                                    playlists = playlists,
                                    onOpen = { viewModel.openPlaylist(it) },
                                    onRename = { renameTarget = it },
                                    onDelete = { deleteTarget = it },
                                    onReorder = { ids -> viewModel.reorderPlaylists(ids) },
                                )
                            } else {
                                PlaylistDetailTab(
                                    name = selectedPlaylistName,
                                    songs = playlistSongs,
                                    display = display,
                                    onOpenDisplaySettings = { showDisplaySettings = true },
                                    onBack = { viewModel.closePlaylist() },
                                    onPlay = audioPlay,
                                    onRemove = { track -> viewModel.removeFromPlaylist(pid, track.id) },
                                    onReorder = { ids -> viewModel.reorderPlaylistSongs(pid, ids) },
                                    selectionMode = selection.active,
                                    selectedIds = selection.ids,
                                    onEnterSelection = { id -> selection.enter(id) },
                                    onToggleSelect = { id -> selection.toggle(id) },
                                    onSelectAll = { selection.setAll(playlistSongs.map { it.id }.toSet()) },
                                    onClearSelection = { selection.clear() },
                                    onExitSelection = { selection.exit() },
                                    onBatchRemove = { tracks -> batchRemoveTracks = tracks },
                                    onBatchAdd = { tracks -> batchAddTracks = tracks },
                                )
                            }
                        }
                        // 视频页：无导航栏，只有「视频播放单」；右下角为最近播放 + 新建播放单
                        else -> when {
                            inRecentVideos -> RecentVideosTab(
                                videos = recentVideos,
                                display = videoDisplay,
                                onBack = { viewModel.closeRecentVideos() },
                                onPlay = { list, idx -> onPlay(list, idx) },
                            )
                            inVideoDetail -> VideoPlaylistDetailTab(
                                name = selectedVideoPlaylistName,
                                videos = videoPlaylistSongs,
                                display = videoDisplay,
                                onOpenDisplaySettings = { showVideoDisplaySettings = true },
                                onBack = { viewModel.closeVideoPlaylist() },
                                onPlay = { list, idx -> onPlay(list, idx) },
                                onRemove = { track -> videoRemoveTarget = selectedVideoPlaylist!! to track },
                                onReorder = { ids -> viewModel.reorderPlaylistSongs(selectedVideoPlaylist!!, ids) },
                                selectionMode = selection.active,
                                selectedIds = selection.ids,
                                onEnterSelection = { id -> selection.enter(id) },
                                onToggleSelect = { id -> selection.toggle(id) },
                                onSelectAll = { selection.setAll(videoPlaylistSongs.map { it.id }.toSet()) },
                                onClearSelection = { selection.clear() },
                                onExitSelection = { selection.exit() },
                                onBatchRemove = { tracks -> batchRemoveTracks = tracks },
                                onBatchAdd = { tracks -> batchAddTracks = tracks },
                            )
                            else -> VideoPlaylistListTab(
                                playlists = videoPlaylists,
                                onOpen = { viewModel.openVideoPlaylist(it) },
                                onRename = { videoRenameTarget = it },
                                onDelete = { videoDeleteTarget = it },
                                onReorder = { ids -> viewModel.reorderPlaylists(ids) },
                            )
                        }
                    }
                }
            }
        }
    }

    } // end Box(playlistSwipeModifier)

    // ---- 左侧抽屉面板与压暗遮罩（宽 = 屏幕宽 75%，高 = 全高） ----
    if (drawerIsOpen) {
        val drawerRightPx = (drawerWidthPx + drawerOffset).coerceIn(0f, totalWidthPx)
        val fraction = (drawerRightPx / drawerWidthPx).coerceIn(0f, 1f)
        // 右侧剩余区域遮罩（M55：只保留滑动开合——向左滑跟手关闭，途中可反向拉回；点按不再关闭、无任何水波纹）
        val scrimTracker = remember { androidx.compose.ui.input.pointer.util.VelocityTracker() }
        var scrimStartOffset by remember { mutableFloatStateOf(0f) }
        Box(
            Modifier
                .fillMaxSize()
                .offset { androidx.compose.ui.unit.IntOffset(drawerRightPx.roundToInt(), 0) }
                .background(Color.Black.copy(alpha = 0.5f * fraction))
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            currentCancelDrawerAnimation()
                            scrimStartOffset = drawerOffset
                            scrimTracker.resetTracking()
                            scrimTracker.addPosition(android.os.SystemClock.uptimeMillis(), offset)
                        },
                        onDragEnd = {
                            val vx = runCatching { scrimTracker.calculateVelocity().x }.getOrDefault(0f)
                            currentSettleDrawerScrim(scrimStartOffset, vx)
                        },
                        onDragCancel = { currentSettleDrawerScrim(scrimStartOffset, 0f) },
                    ) { change, dragAmount ->
                        change.consume()
                        scrimTracker.addPosition(change.uptimeMillis, change.position)
                        // 双向跟手：左推-抽屉收起、途中往右拉-抽屉又展开回来（对称）
                        drawerOffset = (drawerOffset + dragAmount).coerceIn(-drawerWidthPx, 0f)
                    }
                },
        )
        val drawerDragTracker = remember { androidx.compose.ui.input.pointer.util.VelocityTracker() }
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxHeight()
                .width(with(density) { drawerWidthPx.toDp() })
                .offset { androidx.compose.ui.unit.IntOffset(drawerOffset.roundToInt(), 0) }
                .shadow(16.dp)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            currentCancelDrawerAnimation()
                            drawerDragTracker.resetTracking()
                            drawerDragTracker.addPosition(android.os.SystemClock.uptimeMillis(), offset)
                        },
                        onDragEnd = {
                            val vx = runCatching { drawerDragTracker.calculateVelocity().x }.getOrDefault(0f)
                            currentSettleDrawerBody(vx)
                        },
                        onDragCancel = { currentSettleDrawerBody(0f) },
                    ) { change, dragAmount ->
                        change.consume()
                        drawerDragTracker.addPosition(change.uptimeMillis, change.position)
                        // 双向跟手：向左推着收起，途中反向往右拉能拉回来（与外拉抽屉对称）
                        drawerOffset = (drawerOffset + dragAmount).coerceIn(-drawerWidthPx, 0f)
                    }
                },
        ) {
            MusicDrawerContent(
                lyricFolders = lyricFolders,
                onAddFolder = { lyricFolderPicker.launch(null) },
                onRemoveFolder = { lyricFolderRemoveTarget = it },
            )
        }
    }
    } // end BoxWithConstraints

    // ---------- 弹窗 ----------
    // 移除歌词文件夹二次确认（点文件夹行的 × 触发）
    lyricFolderRemoveTarget?.let { uriStr ->
        val folderName = remember(uriStr) { lyricFolderDisplayName(uriStr) }
        AlertDialog(
            onDismissRequest = { lyricFolderRemoveTarget = null },
            title = { Text("移除歌词文件夹") },
            text = {
                Text("确定将「$folderName」从歌词文件夹中移除吗？\n只会取消该文件夹的歌词检索，不会删除手机里的文件。")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeLyricFolder(uriStr)
                    lyricFolderRemoveTarget = null
                }) { Text("移除") }
            },
            dismissButton = { TextButton(onClick = { lyricFolderRemoveTarget = null }) { Text("取消") } },
        )
    }

    if (showDisplaySettings) {
        SongDisplaySettingsDialog(
            settings = display,
            onToggleAll = { viewModel.setDisplayAll(it) },
            onUpdate = { transform -> viewModel.updateDisplay(transform) },
            onDismiss = { showDisplaySettings = false },
        )
    }

    if (showVideoDisplaySettings) {
        VideoDisplaySettingsDialog(
            settings = videoDisplay,
            onToggleAll = { viewModel.setVideoDisplayAll(it) },
            onUpdate = { transform -> viewModel.updateVideoDisplay(transform) },
            onDismiss = { showVideoDisplaySettings = false },
        )
    }

    // 「添加歌曲 / 添加视频」方式选择：选文件（可多选）或 选文件夹（自动加入文件夹内全部音频+视频）
    if (showAddMediaDialog) {
        AddMediaSourceDialog(
            isAudio = isAudio,
            onPickFiles = {
                showAddMediaDialog = false
                if (isAudio) songPickerForPlaylist.launch(arrayOf("*/*"))
                else videoPickerForPlaylist.launch(arrayOf("video/*"))
            },
            onPickFolder = {
                showAddMediaDialog = false
                folderPicker.launch(null)
            },
            onDismiss = { showAddMediaDialog = false },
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

    deleteSongTarget?.let { track ->
        AlertDialog(
            onDismissRequest = { deleteSongTarget = null },
            title = { Text("删除歌曲") },
            text = { Text("将从曲库移除「${track.title}」及所在歌单的记录（手机里的原文件不会被删除）。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteUploaded(track)
                    deleteSongTarget = null
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleteSongTarget = null }) { Text("取消") } },
        )
    }

    editTagsTarget?.let { track ->
        EditTagsDialog(
            initialTitle = track.title,
            initialArtist = track.artist,
            onDismiss = { editTagsTarget = null },
            onConfirm = { title, artist ->
                viewModel.updateTrackTags(track.id, title, artist)
                editTagsTarget = null
            },
        )
    }

    trimTarget?.let { track ->
        TrimDialog(
            track = track,
            trimming = trimState is MediaRepository.TrimState.Running,
            progress = (trimState as? MediaRepository.TrimState.Running)?.progress ?: 0f,
            onDismiss = { if (trimState !is MediaRepository.TrimState.Running) trimTarget = null },
            onConfirm = { startMs, endMs -> viewModel.trimSong(track, startMs, endMs) },
        )
    }

    // ---------- 视频播放单 / 最近播放 弹窗 ----------
    if (showCreateVideoPlaylist) {
        NameDialog(
            title = if (pendingVideoTracks.isEmpty()) "新建视频播放单" else "新建播放单并添加 ${pendingVideoTracks.size} 个视频",
            initial = "",
            confirmLabel = "创建",
            label = "播放单名称",
            placeholder = "例如：周末电影",
            onDismiss = { showCreateVideoPlaylist = false; pendingVideoTracks = emptyList() },
            onConfirm = { name ->
                viewModel.createVideoPlaylist(name, addTracks = pendingVideoTracks)
                pendingVideoTracks = emptyList()
                showCreateVideoPlaylist = false
            },
        )
    }

    videoRenameTarget?.let { target ->
        NameDialog(
            title = "重命名播放单",
            initial = target.name,
            confirmLabel = "保存",
            label = "播放单名称",
            onDismiss = { videoRenameTarget = null },
            onConfirm = { name ->
                viewModel.renameVideoPlaylist(target.id, name)
                videoRenameTarget = null
            },
        )
    }

    videoDeleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { videoDeleteTarget = null },
            title = { Text("删除播放单") },
            text = { Text("确定删除播放单「${target.name}」吗？不会删除手机里的视频文件。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteVideoPlaylist(target.id)
                    videoDeleteTarget = null
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { videoDeleteTarget = null }) { Text("取消") } },
        )
    }

    videoRemoveTarget?.let { (pid, video) ->
        AlertDialog(
            onDismissRequest = { videoRemoveTarget = null },
            title = { Text("移出播放单") },
            text = { Text("确定将「${video.title}」从播放单中移出吗？\n不会删除手机里的原视频文件。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeFromVideoPlaylist(pid, video.id)
                    videoRemoveTarget = null
                }) { Text("移出") }
            },
            dismissButton = { TextButton(onClick = { videoRemoveTarget = null }) { Text("取消") } },
        )
    }

    addVideoToPlaylistFor?.let { video ->
        AddToVideoPlaylistDialog(
            video = video,
            playlists = videoPlaylists,
            onDismiss = { addVideoToPlaylistFor = null },
            onPick = { pid ->
                viewModel.addToVideoPlaylist(pid, listOf(video))
                addVideoToPlaylistFor = null
            },
            onCreateNew = {
                pendingVideoTracks = listOf(video)
                addVideoToPlaylistFor = null
                showCreateVideoPlaylist = true
            },
        )
    }

    // ---------- 批量操作：移出歌单 / 播放单（二次确认） ----------
    batchRemoveTracks?.let { tracks ->
        val video = !isAudio
        AlertDialog(
            onDismissRequest = { batchRemoveTracks = null },
            title = { Text(if (video) "移出播放单" else "移出歌单") },
            text = {
                Text(
                    if (video) "确定将选中的 ${tracks.size} 个视频从播放单「${selectedVideoPlaylistName}」中移出吗？\n不会删除手机里的原视频文件。"
                    else "确定将选中的 ${tracks.size} 首歌曲从歌单「${selectedPlaylistName}」中移出吗？\n不会删除手机里的原文件。",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val pid = if (video) selectedVideoPlaylist else selectedPlaylist
                    batchRemoveTracks = null
                    if (pid != null) {
                        viewModel.removeFromPlaylistBatch(pid, tracks.map { it.id })
                        selection.exit()
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                if (video) "已移出 ${tracks.size} 个视频" else "已移出 ${tracks.size} 首歌曲",
                            )
                        }
                    }
                }) { Text("移出") }
            },
            dismissButton = { TextButton(onClick = { batchRemoveTracks = null }) { Text("取消") } },
        )
    }

    // ---------- 批量操作：添加到其他歌单 / 播放单（或新建并添加） ----------
    batchAddTracks?.let { tracks ->
        val video = !isAudio
        val currentId = if (video) selectedVideoPlaylist else selectedPlaylist
        val all = if (video) videoPlaylists else playlists
        BatchAddToPlaylistDialog(
            isVideo = video,
            count = tracks.size,
            playlists = all.filter { it.id != currentId },
            onDismiss = { batchAddTracks = null },
            onPick = { target ->
                batchAddTracks = null
                viewModel.addToPlaylist(target.id, tracks)
                selection.exit()
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (video) "已添加 ${tracks.size} 个视频到「${target.name}」"
                        else "已添加 ${tracks.size} 首歌曲到「${target.name}」",
                    )
                }
            },
            onCreateNew = {
                batchAddTracks = null
                selection.exit()
                if (video) {
                    pendingVideoTracks = tracks
                    showCreateVideoPlaylist = true
                } else {
                    pendingAddTracks = tracks
                    showCreatePlaylist = true
                }
            },
        )
    }
}

/** 行间细分隔线：左右缩进对齐文字，歌曲/视频列表用，避免行与行糊成一片 */
@Composable
private fun RowSeparator() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
    )
}

/**
 * 列表行尾图标组（删除按钮 + 拖拽手柄等）：固定 88dp 宽、间距 0，使每行图标竖向对齐一致。
 * 之前删除按钮 48dp + 手柄 40dp 排在一起会因行内 spacing 不同而错位。
 */
@Composable
private fun TrailingIcons(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.width(88.dp),
    ) {
        content()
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
    videoDisplay: VideoDisplaySettings = VideoDisplaySettings.DEFAULTS,
    isAudioRow: Boolean = true,
    /** 列表序号（从 1 开始）；null = 不显示序号 */
    index: Int? = null,
    /**
     * M65：上次播放进度（0f–1f）；非 null 时在副信息下方显示细进度条
     * （0f 只显示底轨；1f 满条；null 不显示，如播放单/歌单行）
     */
    progressFraction: Float? = null,
    /** 正在被拖动排序（背景高亮提示） */
    isDragging: Boolean = false,
    /** 多选模式：行首显示 Checkbox（替代序号），点击行 = 切换选中 */
    selectionMode: Boolean = false,
    /** 当前行是否被选中（多选模式） */
    selected: Boolean = false,
    /** 长按行（非多选模式下用于进入多选并选中该行） */
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    val isAudio = isAudioRow && track.kind == MediaKind.AUDIO.value
    val showCover = if (isAudio) display.cover else videoDisplay.cover
    val showSub = if (isAudio) display.anySubInfo else videoDisplay.anySubInfo
    val rowClick = if (onLongClick != null) {
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    } else {
        Modifier.clickable(onClick = onClick)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .background(
                if (isDragging || selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else Color.Transparent,
            )
            .then(rowClick)
            .padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    ) {
        if (selectionMode) {
            // 多选模式：行首 Checkbox（点击整行即可切换；这里 onCheckedChange = null 由行处理点击）
            Checkbox(
                checked = selected,
                onCheckedChange = null,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.width(4.dp))
        } else if (index != null) {
            Text(
                "$index",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(min = 26.dp),
            )
            Spacer(Modifier.width(10.dp))
        }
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
                val sub = if (isAudio) subInfo(track, display) else videoSubInfo(track, videoDisplay)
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
            if (progressFraction != null) {
                // M65：上次播放进度条（底轨 + 已播放比例填充；0% 只显示底轨，100% 为满条）
                val frac = progressFraction.coerceIn(0f, 1f)
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(2.5.dp))
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)),
                ) {
                    if (frac > 0f) {
                        Box(
                            Modifier.fillMaxWidth(frac).fillMaxHeight().clip(RoundedCornerShape(2.5.dp))
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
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

/** 视频副信息拼接：时长 · 码率 · 格式（按视频显示设置开关） */
private fun videoSubInfo(track: MediaTrack, display: VideoDisplaySettings): String = buildList {
    if (display.duration) add(formatDuration(track.durationMs))
    if (display.bitrate) track.bitrate.takeIf { it > 0 }?.let { add("${it / 1000}kbps") }
    if (display.format) formatLabel(track.mimeType, track.filePath)?.let { add(it) }
}.joinToString(" · ")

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
    onEditTags: () -> Unit = {},
    onTrim: () -> Unit = {},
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
            DropdownMenuItem(
                text = { Text("编辑标签") },
                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                onClick = { expanded = false; onEditTags() },
            )
            DropdownMenuItem(
                text = { Text("裁剪歌曲") },
                leadingIcon = { Icon(Icons.Default.ContentCut, contentDescription = null) },
                onClick = { expanded = false; onTrim() },
            )
        }
    }
}

/**
 * 视频行「更多」菜单（⋮）：与音乐 TrackMenu 同款结构，后续可在此继续扩展功能项。
 * 目前含「移出播放单」，点击后由调用方弹二次确认。
 */
@Composable
private fun VideoTrackMenu(
    onRemove: () -> Unit,
    onDetailInfo: (() -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "更多")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("移出播放单") },
                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                onClick = { expanded = false; onRemove() },
            )
            if (onDetailInfo != null) {
                DropdownMenuItem(
                    text = { Text("详细信息") },
                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                    onClick = { expanded = false; onDetailInfo() },
                )
            }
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
    onReorder: (List<Long>) -> Unit = {},
) {
    if (playlists.isEmpty()) {
        EmptyHint(title = "还没有歌单")
        return
    }
    val density = LocalDensity.current
    val rowHeightPx = with(density) { 72.dp.toPx() }
    val reorder = rememberReorderState(playlists.map { it.id }, rowHeightPx, onReorder)
    val byId = playlists.associateBy { it.id }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp)) {
        itemsIndexed(reorder.displayIds, key = { _, id -> id }) { i, id ->
            val pl = byId[id] ?: return@itemsIndexed
            var menu by remember { mutableStateOf(false) }
            ReorderItem(reorder, i) {
                ListItem(
                    headlineContent = { Text(pl.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text("${pl.count} 首歌曲") },
                    trailingContent = {
                        // M56：右移 12dp —— ListItem 默认右内边距 16dp 显得太靠里，收紧到 4dp，与下方 FAB / 迷你条右缘一致
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.offset(x = 12.dp)) {
                            DragHandle(
                                onDragStart = { reorder.onDragStart(i) },
                                onDrag = { dy -> reorder.onDrag(dy) },
                                onDragEnd = { reorder.onDragEnd() },
                            )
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
                        }
                    },
                    modifier = Modifier.clickable { onOpen(pl.id) },
                )
            }
        }
    }
}

// ---------- 歌单详情 ----------
@Composable
private fun PlaylistDetailTab(
    name: String,
    songs: List<MediaTrack>,
    display: SongDisplaySettings,
    onOpenDisplaySettings: () -> Unit = {},
    onBack: () -> Unit,
    onPlay: (List<MediaTrack>, Int) -> Unit,
    onRemove: (MediaTrack) -> Unit,
    onReorder: (List<Long>) -> Unit = {},
    selectionMode: Boolean = false,
    selectedIds: Set<Long> = emptySet(),
    onEnterSelection: (Long?) -> Unit = {},
    onToggleSelect: (Long) -> Unit = {},
    onSelectAll: () -> Unit = {},
    onClearSelection: () -> Unit = {},
    onExitSelection: () -> Unit = {},
    onBatchRemove: (List<MediaTrack>) -> Unit = {},
    onBatchAdd: (List<MediaTrack>) -> Unit = {},
) {
    val selectedTracks = songs.filter { it.id in selectedIds }
    val allSelected = songs.isNotEmpty() && selectedTracks.size == songs.size
    Column(Modifier.fillMaxSize()) {
        Row(
            // M56：右内边距 8 -> 4dp，行尾图标组与下方每行 TrailingIcons 的右缘（4dp）对齐
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) {
                // 多选模式顶栏：关闭多选 + 已选数量 + 全选/取消全选
                IconButton(onClick = onExitSelection) {
                    Icon(Icons.Default.Close, contentDescription = "退出多选")
                }
                Text(
                    "已选 ${selectedTracks.size} 项",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { if (allSelected) onClearSelection() else onSelectAll() }) {
                    Text(if (allSelected) "取消全选" else "全选")
                }
            } else {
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
                // 行尾图标组（M56）：固定 88dp 宽，与下方每行 TrailingIcons 同宽同列——
                // 「多选」占 48dp 槽位、与行尾 🗑（移出歌单）同一竖线；「显示设置」占 40dp 槽位、与行尾 ≡（拖拽手柄）同一竖线
                Row(Modifier.width(88.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (songs.isNotEmpty()) {
                        // 多选入口（列表非空时显示；也可长按任意歌曲行进入并选中该行）
                        IconButton(onClick = { onEnterSelection(null) }) {
                            Icon(
                                Icons.Default.Checklist,
                                contentDescription = "多选",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        // 无歌曲时不显示多选，但保留 48dp 槽位让显示设置仍与下方 ≡ 同列
                        Spacer(Modifier.width(48.dp))
                    }
                    // 歌曲显示设置入口：40dp 槽位居中 Tune 图标（与拖拽手柄同列；视频播放单详情同款、位置对称）
                    Box(
                        modifier = Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onOpenDisplaySettings),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.Tune,
                            contentDescription = "歌曲显示设置",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        HorizontalDivider()
        if (songs.isEmpty()) {
            EmptyHint(title = "歌单还是空的")
        } else {
            val density = LocalDensity.current
            val rowHeightPx = with(density) { 76.dp.toPx() }
            val reorder = rememberReorderState(songs.map { it.id }, rowHeightPx, onReorder)
            val byId = songs.associateBy { it.id }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(top = 4.dp, bottom = if (selectionMode) 12.dp else 96.dp),
            ) {
                itemsIndexed(reorder.displayIds, key = { _, id -> id }) { i, id ->
                    val track = byId[id] ?: return@itemsIndexed
                    if (selectionMode) {
                        // 多选模式：行首 Checkbox，点整行切换选中；不显示拖拽手柄/删除按钮
                        TrackRow(
                            track = track,
                            display = display,
                            selectionMode = true,
                            selected = track.id in selectedIds,
                            onClick = { onToggleSelect(track.id) },
                        )
                    } else {
                        ReorderItem(reorder, i) {
                            TrackRow(
                                track = track,
                                display = display,
                                index = i + 1,
                                isDragging = reorder.draggingIndex == i,
                                onLongClick = { onEnterSelection(track.id) },
                                onClick = { onPlay(songs, songs.indexOf(track)) },
                                trailing = {
                                    TrailingIcons {
                                        IconButton(onClick = { onRemove(track) }) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "移出歌单",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        DragHandle(
                                            onDragStart = { reorder.onDragStart(i) },
                                            onDrag = { dy -> reorder.onDrag(dy) },
                                            onDragEnd = { reorder.onDragEnd() },
                                        )
                                    }
                                },
                            )
                        }
                    }
                    if (i < reorder.displayIds.lastIndex) RowSeparator()
                }
            }
        }
        if (selectionMode) {
            SelectionActionBar(
                isVideo = false,
                enabled = selectedTracks.isNotEmpty(),
                onAddToOther = { onBatchAdd(selectedTracks) },
                onRemove = { onBatchRemove(selectedTracks) },
            )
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

/**
 * 视频显示设置面板：总开关「全部显示」+ 四个单项开关；标题固定显示不可关。
 * 改动即时生效并持久化（DataStore）。
 */
@Composable
private fun VideoDisplaySettingsDialog(
    settings: VideoDisplaySettings,
    onToggleAll: (Boolean) -> Unit,
    onUpdate: ((VideoDisplaySettings) -> VideoDisplaySettings) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("视频显示设置") },
        text = {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("全部显示", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "关闭后只显示标题",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = settings.all, onCheckedChange = onToggleAll)
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                DisplayToggleRow("标题", "始终显示，不可关闭", checked = true, enabled = false, onChange = {})
                DisplayToggleRow("封面", "视频缩略图（无封面显示播放图标）", settings.cover) { on ->
                    onUpdate { it.copy(cover = on) }
                }
                DisplayToggleRow("时长", null, settings.duration) { on ->
                    onUpdate { it.copy(duration = on) }
                }
                DisplayToggleRow("码率", null, settings.bitrate) { on ->
                    onUpdate { it.copy(bitrate = on) }
                }
                DisplayToggleRow("格式", "如 MP4 / MKV / WEBM", settings.format) { on ->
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

/**
 * 裁剪歌曲：输入起止秒（0 – 时长），生成一个新的上传条目（原歌保留）。
 * 裁剪中显示进度条并禁用按钮。
 */
@Composable
private fun TrimDialog(
    track: MediaTrack,
    trimming: Boolean,
    progress: Float,
    onDismiss: () -> Unit,
    onConfirm: (startMs: Long, endMs: Long) -> Unit,
) {
    val totalSec = (track.durationMs / 1000).coerceAtLeast(1)
    var startText by remember { mutableStateOf("0") }
    var endText by remember { mutableStateOf(totalSec.coerceAtMost(30).toString()) }
    var error by remember { mutableStateOf<String?>(null) }

    fun validate(): Pair<Long, Long>? {
        val s = startText.toIntOrNull()?.toLong() ?: run { error = "开始时间需为整数秒"; return null }
        val e = endText.toIntOrNull()?.toLong() ?: run { error = "结束时间需为整数秒"; return null }
        if (s < 0 || e <= s || e > totalSec) {
            error = "需满足 0 ≤ 开始 < 结束 ≤ ${totalSec}s"
            return null
        }
        error = null
        return s * 1000L to e * 1000L
    }

    AlertDialog(
        onDismissRequest = { if (!trimming) onDismiss() },
        title = { Text("裁剪歌曲") },
        text = {
            Column {
                Text(
                    "「${track.title}」· 时长 ${formatDuration(track.durationMs)}\n选定区间会生成一首新歌（原歌保留）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startText,
                        onValueChange = { startText = it.filter { ch -> ch.isDigit() }.take(4) },
                        singleLine = true,
                        enabled = !trimming,
                        label = { Text("开始 (秒)") },
                        isError = error != null,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = endText,
                        onValueChange = { endText = it.filter { ch -> ch.isDigit() }.take(4) },
                        singleLine = true,
                        enabled = !trimming,
                        label = { Text("结束 (秒)") },
                        isError = error != null,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (error != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (trimming) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "正在裁剪… ${(progress * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { validate()?.let { (s, e) -> onConfirm(s, e) } },
                enabled = !trimming,
            ) { Text(if (trimming) "裁剪中…" else "开始裁剪") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !trimming) { Text(if (trimming) "请等待" else "取消") }
        },
    )
}

@Composable
private fun AddMediaSourceDialog(
    isAudio: Boolean,
    onPickFiles: () -> Unit,
    onPickFolder: () -> Unit,
    onDismiss: () -> Unit,
) {
    val noun = if (isAudio) "歌曲" else "视频"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加$noun") },
        text = {
            Column {
                ListItem(
                    headlineContent = { Text("选择文件") },
                    supportingContent = {
                        Text(if (isAudio) "从系统文件管理器多选音频文件（可顺带选 .lrc 歌词）" else "从系统文件管理器多选视频文件")
                    },
                    leadingContent = { Icon(Icons.Default.Add, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onPickFiles),
                )
                ListItem(
                    headlineContent = { Text("选择文件夹") },
                    supportingContent = { Text("把文件夹（含子文件夹）里的音频和视频一起添加进来") },
                    leadingContent = { Icon(Icons.Default.Folder, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onPickFolder),
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    label: String = "歌单名称",
    placeholder: String = "例如：通勤路上",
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
                label = { Text(label) },
                placeholder = { Text(placeholder) },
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

// ---------- 视频播放单（视频页无导航栏） ----------
/** 视频播放单列表：每行只有名称 + 视频数，与歌单一致（无图标） */
@Composable
private fun VideoPlaylistListTab(
    playlists: List<PlaylistWithCount>,
    onOpen: (Long) -> Unit,
    onRename: (PlaylistWithCount) -> Unit,
    onDelete: (PlaylistWithCount) -> Unit,
    onReorder: (List<Long>) -> Unit = {},
) {
    if (playlists.isEmpty()) {
        EmptyHint(title = "还没有视频播放单")
        return
    }
    val density = LocalDensity.current
    val rowHeightPx = with(density) { 72.dp.toPx() }
    val reorder = rememberReorderState(playlists.map { it.id }, rowHeightPx, onReorder)
    val byId = playlists.associateBy { it.id }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 180.dp)) {
        itemsIndexed(reorder.displayIds, key = { _, id -> id }) { i, id ->
            val pl = byId[id] ?: return@itemsIndexed
            var menu by remember { mutableStateOf(false) }
            ReorderItem(reorder, i) {
                ListItem(
                    headlineContent = { Text(pl.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text("${pl.count} 个视频") },
                    trailingContent = {
                        // M56：右移 12dp —— ListItem 默认右内边距 16dp 显得太靠里，收紧到 4dp，与下方 FAB / 迷你条右缘一致
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.offset(x = 12.dp)) {
                            DragHandle(
                                onDragStart = { reorder.onDragStart(i) },
                                onDrag = { dy -> reorder.onDrag(dy) },
                                onDragEnd = { reorder.onDragEnd() },
                            )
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
                                        text = { Text("删除播放单") },
                                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                                        onClick = { menu = false; onDelete(pl) },
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier.clickable { onOpen(pl.id) },
                )
            }
        }
    }
}

/** 视频播放单详情：按播放单顺序列出视频，可整单播放/移出 */
@Composable
private fun VideoPlaylistDetailTab(
    name: String,
    videos: List<MediaTrack>,
    display: VideoDisplaySettings = VideoDisplaySettings.DEFAULTS,
    onOpenDisplaySettings: () -> Unit = {},
    onBack: () -> Unit,
    onPlay: (List<MediaTrack>, Int) -> Unit,
    onRemove: (MediaTrack) -> Unit,
    onReorder: (List<Long>) -> Unit = {},
    selectionMode: Boolean = false,
    selectedIds: Set<Long> = emptySet(),
    onEnterSelection: (Long?) -> Unit = {},
    onToggleSelect: (Long) -> Unit = {},
    onSelectAll: () -> Unit = {},
    onClearSelection: () -> Unit = {},
    onExitSelection: () -> Unit = {},
    onBatchRemove: (List<MediaTrack>) -> Unit = {},
    onBatchAdd: (List<MediaTrack>) -> Unit = {},
) {
    val selectedTracks = videos.filter { it.id in selectedIds }
    val allSelected = videos.isNotEmpty() && selectedTracks.size == videos.size
    Column(Modifier.fillMaxSize()) {
        Row(
            // M56：右内边距 8 -> 4dp，行尾图标组与下方每行 TrailingIcons 的右缘（4dp）对齐
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) {
                // 多选模式顶栏：关闭多选 + 已选数量 + 全选/取消全选（与歌单详情对称）
                IconButton(onClick = onExitSelection) {
                    Icon(Icons.Default.Close, contentDescription = "退出多选")
                }
                Text(
                    "已选 ${selectedTracks.size} 项",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { if (allSelected) onClearSelection() else onSelectAll() }) {
                    Text(if (allSelected) "取消全选" else "全选")
                }
            } else {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回播放单列表")
                }
                Text(
                    name.ifEmpty { "播放单" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${videos.size} 个",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // 行尾图标组（M56）：固定 88dp 宽，与下方每行 TrailingIcons（⋮ 48dp + ≡ 40dp）同宽同列
                Row(Modifier.width(88.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (videos.isNotEmpty()) {
                        // 多选入口（列表非空时显示；也可长按任意视频行进入并选中该行）
                        IconButton(onClick = { onEnterSelection(null) }) {
                            Icon(
                                Icons.Default.Checklist,
                                contentDescription = "多选",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        Spacer(Modifier.width(48.dp))
                    }
                    // 视频显示设置入口：40dp 槽位居中 Tune 图标（与行尾 ≡ 同列）
                    Box(
                        modifier = Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onOpenDisplaySettings),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.Tune,
                            contentDescription = "视频显示设置",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        HorizontalDivider()
        if (videos.isEmpty()) {
            EmptyHint(title = "播放单还是空的")
        } else {
            val density = LocalDensity.current
            val rowHeightPx = with(density) { 76.dp.toPx() }
            val reorder = rememberReorderState(videos.map { it.id }, rowHeightPx, onReorder)
            val byId = videos.associateBy { it.id }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(top = 4.dp, bottom = if (selectionMode) 12.dp else 96.dp),
            ) {
                itemsIndexed(reorder.displayIds, key = { _, id -> id }) { i, id ->
                    val video = byId[id] ?: return@itemsIndexed
                    if (selectionMode) {
                        // 多选模式：行首 Checkbox，点整行切换选中；不显示 ⋮ 菜单/拖拽手柄
                        TrackRow(
                            track = video,
                            videoDisplay = display,
                            isAudioRow = false,
                            selectionMode = true,
                            selected = video.id in selectedIds,
                            onClick = { onToggleSelect(video.id) },
                        )
                    } else {
                        ReorderItem(reorder, i) {
                            TrackRow(
                                track = video,
                                videoDisplay = display,
                                isAudioRow = false,
                                // M63：播放单里的视频显示序号（从 1 开始，与歌单详情一致；拖动排序后序号随位置刷新）
                                index = i + 1,
                                isDragging = reorder.draggingIndex == i,
                                onLongClick = { onEnterSelection(video.id) },
                                onClick = { onPlay(videos, i) },
                                trailing = {
                                    TrailingIcons {
                                        // 更多菜单（⋮）：移出播放单等操作（后续可扩展），删除走二次确认
                                        VideoTrackMenu(onRemove = { onRemove(video) })
                                        DragHandle(
                                            onDragStart = { reorder.onDragStart(i) },
                                            onDrag = { dy -> reorder.onDrag(dy) },
                                            onDragEnd = { reorder.onDragEnd() },
                                        )
                                    }
                                },
                            )
                        }
                    }
                    if (i < reorder.displayIds.lastIndex) RowSeparator()
                }
            }
        }
        if (selectionMode) {
            SelectionActionBar(
                isVideo = true,
                enabled = selectedTracks.isNotEmpty(),
                onAddToOther = { onBatchAdd(selectedTracks) },
                onRemove = { onBatchRemove(selectedTracks) },
            )
        }
    }
}

/** 最近播放页：按最近播放时间倒序，最多 50 个 */
@Composable
private fun RecentVideosTab(
    videos: List<MediaTrack>,
    display: VideoDisplaySettings = VideoDisplaySettings.DEFAULTS,
    onBack: () -> Unit,
    onPlay: (List<MediaTrack>, Int) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回视频播放单")
            }
            Text(
                "最近播放",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${videos.size} 个",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider()
        if (videos.isEmpty()) {
            EmptyHint(title = "还没有播放记录")
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp)) {
                itemsIndexed(videos, key = { _, v -> v.id }) { i, video ->
                    // M64/M65：播放记录显示「看到哪了」——进度条表示上次播放位置，右侧文字显示「看到 0:12」/「已看完」（旧记录无位置：空轨、不显示文字）
                    val dur = video.durationMs
                    val saved = video.lastPositionMs
                    val watched = if (dur > 0 && saved > 0) saved.coerceAtMost(dur) else 0L
                    val finished = dur > 0 && watched >= dur - VideoPlayerViewModel.RESUME_TAIL_GUARD_MS
                    TrackRow(
                        track = video,
                        videoDisplay = display,
                        isAudioRow = false,
                        // M65：播放历史也显示视频序号（按当前列表顺序 1、2、3…）
                        index = i + 1,
                        // M65：上次播放位置用进度条表示 —— 填充比例 = 上次位置 / 时长（看完=满条；旧记录无位置=空轨）
                        progressFraction = if (dur > 0) (saved.coerceIn(0L, dur).toFloat() / dur.toFloat()) else null,
                        onClick = { onPlay(videos, i) },
                        trailing = {
                            if (dur > 0 && saved > 0 && (finished || watched >= VideoPlayerViewModel.RESUME_MIN_MS)) {
                                Text(
                                    if (finished) "已看完" else "看到 ${formatDuration(watched)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (finished) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                )
                            }
                        },
                    )
                    if (i < videos.lastIndex) RowSeparator()
                }
            }
        }
    }
}

/** 添加视频到播放单：多选勾选手机里的视频 */
@Composable
private fun AddVideosDialog(
    videos: List<MediaTrack>,
    existingIds: Set<Long>,
    onDismiss: () -> Unit,
    onConfirm: (List<MediaTrack>) -> Unit,
) {
    val candidates = videos.filter { it.id !in existingIds }
    val selected = remember { mutableStateOf(setOf<Long>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加视频到播放单") },
        text = {
            if (candidates.isEmpty()) {
                Text(
                    if (videos.isEmpty()) "手机里还没有视频，请先把视频放到 Movies 等目录"
                    else "手机里的视频都已在播放单中",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    candidates.forEach { video ->
                        val checked = video.id in selected.value
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable {
                                selected.value = if (checked) selected.value - video.id else selected.value + video.id
                            }.padding(vertical = 4.dp),
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { on ->
                                    selected.value = if (on) selected.value + video.id else selected.value - video.id
                                },
                            )
                            Column(Modifier.weight(1f)) {
                                Text(video.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    formatDuration(video.durationMs),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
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

/** 单个视频 → 添加到播放单（列表只显示名称+视频数，无图标） */
@Composable
private fun AddToVideoPlaylistDialog(
    video: MediaTrack,
    playlists: List<PlaylistWithCount>,
    onDismiss: () -> Unit,
    onPick: (Long) -> Unit,
    onCreateNew: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加到播放单") },
        text = {
            Column {
                Text(
                    video.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                if (playlists.isEmpty()) {
                    Text("还没有播放单，先新建一个吧", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                        playlists.forEach { pl ->
                            ListItem(
                                headlineContent = { Text(pl.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text("${pl.count} 个视频") },
                                modifier = Modifier.clickable { onPick(pl.id) },
                            )
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                TextButton(onClick = onCreateNew, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("新建播放单并添加")
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

/**
 * 歌单列表页全页右滑/左滑手势（参考 APlayer 左侧导航抽屉），返回挂在 Scaffold 外层 Box 上的 modifier：
 * - 作为祖先节点参与命中链路：普通点击、按钮、列表竖向滚动先正常到子节点，本节点不消费，直接放行；
 * - 手指按下时读 [enabled]（仅音乐根页、非多选模式、抽屉未打开时响应）；不启用时完全不 Tracking、不消费；
 * - 位移超过 touchSlop 判定主方向：横向主导且向右 → consume 并跟手拉抽屉；横向主导且向左 → 切到视频页；
 *   竖向主导 → 不消费，交给列表滚动；
 * - 松手按「位置 > 40% 屏宽 或 向右速度」决定展开/收回；
 * - 不使用 systemGestureExclusion（全页手势超出系统单侧排除区上限）。
 */
@Composable
private fun rememberPlaylistPageSwipeModifier(
    drawerWidthPx: Float,
    enabled: () -> Boolean,
    currentOffset: () -> Float,
    onOffsetChange: (Float) -> Unit,
    onSettle: (Float) -> Unit,
    onSwipeLeft: () -> Unit,
): Modifier {
    val currentEnabled by androidx.compose.runtime.rememberUpdatedState(enabled)
    val currentOnOffset by androidx.compose.runtime.rememberUpdatedState(onOffsetChange)
    val currentOffsetProvider by androidx.compose.runtime.rememberUpdatedState(currentOffset)
    val currentOnSettle by androidx.compose.runtime.rememberUpdatedState(onSettle)
    val currentOnSwipeLeft by androidx.compose.runtime.rememberUpdatedState(onSwipeLeft)
    return Modifier.pointerInput(drawerWidthPx) {
        awaitPointerEventScope {
            val slop = viewConfiguration.touchSlop
            while (true) {
                // 等待第一根按下的手指（用公开的 awaitPointerEvent，避免 internal 的 awaitFirstDown）
                var found: androidx.compose.ui.input.pointer.PointerInputChange? = null
                while (found == null) {
                    val ev = awaitPointerEvent()
                    found = ev.changes.firstOrNull { it.pressed }
                }
                val down = found
                if (!currentEnabled()) {
                    // 非音乐根页 / 多选模式：完全交给下层，不消费，等本次手势所有手指抬起
                    var allUp = false
                    while (!allUp) {
                        val ev = awaitPointerEvent()
                        allUp = ev.changes.none { it.pressed }
                    }
                    continue
                }
                val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                tracker.addPosition(down.uptimeMillis, down.position)
                var totalDx = 0f
                var totalDy = 0f
                var dragging = false
                var finished = false
                while (!finished) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    tracker.addPosition(change.uptimeMillis, change.position)
                    val dx = change.position.x - change.previousPosition.x
                    val dy = change.position.y - change.previousPosition.y
                    if (!dragging) {
                        totalDx += dx
                        totalDy += dy
                        if (abs(totalDx) > slop || abs(totalDy) > slop) {
                            // 方向判定：横向且向右才拉抽屉；竖向（滚列表）或向左都交还下层
                            if (abs(totalDx) > abs(totalDy) && totalDx > 0f) {
                                dragging = true
                                change.consume()
                                currentOnOffset((currentOffsetProvider() + totalDx).coerceIn(-drawerWidthPx, 0f))
                            } else {
                                if (totalDx < 0f && abs(totalDx) > abs(totalDy)) currentOnSwipeLeft()
                                finished = true
                            }
                        }
                    } else {
                        change.consume()
                        currentOnOffset((currentOffsetProvider() + dx).coerceIn(-drawerWidthPx, 0f))
                    }
                    if (change.changedToUp() || !change.pressed) {
                        if (dragging) {
                            val vx = tracker.calculateVelocity().x
                            // 拉出超过 40% 或仍有向右速度即视为打开（input swipe 产生的 MOVE 帧少，
                            // 末速度常被低估；阈值过严会出现「差一点过半被收回」的体验）
                            val open = vx > 400f || currentOffsetProvider() > -drawerWidthPx * 0.6f
                            currentOnSettle(if (open) 0f else -drawerWidthPx)
                        }
                        finished = true
                    }
                }
            }
        }
    }
}

/**
 * 音乐设置左侧抽屉内容（宽占屏 3/4、全高，单页直接是歌词文件夹设置；M55 起无任何头部标题/关闭按钮）：
 * - 顶部直接从「歌词文件夹」分组标题行开始（名称 + 「添加」同一行，不显示数量），statusBarsPadding 避开状态栏时钟；
 * - 抽屉的开合只有滑动：歌单页右滑拉出；在遮罩或抽屉上向左滑收起（双向跟手、可中途拉回）；系统返回键仍可收起；
 *   没有 × 关闭按钮，点遮罩空白处也不再关闭（也就没有任何水波纹）；
 * - 分隔线分两级（M54）：大项分隔线（「歌词文件夹」标题下）1.5dp、outline 90%、通栏；
 *   小项分隔线（文件夹条目之间）0.75dp、outline 50%、左右缩进 20dp；
 * - 文件夹列表：每行 📁 名称 + 行尾 ×（弹出确认后移除）；设置即时生效，无确认按钮、无提示文案。
 */
@Composable
private fun MusicDrawerContent(
    lyricFolders: LyricFolderSettings,
    onAddFolder: () -> Unit,
    onRemoveFolder: (String) -> Unit,
) {
    // 分隔线配色：大项用 outline 高不透明度（明显）、小项用 outline 半透明（细淡但清晰可见）；
    // 深色抽屉底约 #1A2632，outline=#5A7189：大项约 (84,106,128)、小项约 (58,76,94)
    val sectionDividerColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.9f)
    val itemDividerColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    // 水平拖拽（双向跟手：推入/拉回）统一由父级 Surface 的 pointerInput 处理，避免只认左滑
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        // 分组标题行（抽屉最顶部；无头部标题/关闭按钮）：名称 + 添加按钮同一行，不显示数量
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Text(
                "歌词文件夹",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onAddFolder) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("添加")
            }
        }
        // 大项分隔线：分组标题与下方小项列表之间（粗、亮、通栏）
        HorizontalDivider(thickness = 1.5.dp, color = sectionDividerColor)
        lyricFolders.folders.forEach { uriStr ->
            val name = remember(uriStr) { lyricFolderDisplayName(uriStr) }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp),
            ) {
                Icon(
                    Icons.Default.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { onRemoveFolder(uriStr) }) {
                    Icon(Icons.Default.Close, contentDescription = "移除", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // 小项分隔线：同一分组内文件夹条目之间（细、淡、左右缩进 20dp）
            HorizontalDivider(
                modifier = Modifier.padding(start = 20.dp, end = 20.dp),
                thickness = 0.75.dp,
                color = itemDividerColor,
            )
        }
    }
}

/** 从 treeUri 提取歌词文件夹的显示名（最后一段路径，URL 解码后可读） */
private fun lyricFolderDisplayName(treeUriStr: String): String = runCatching {
    val uri = android.net.Uri.parse(treeUriStr)
    val docId = android.provider.DocumentsContract.getTreeDocumentId(uri) ?: ""
    val raw = docId.substringAfterLast(':', docId)
    java.net.URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
}.getOrDefault(treeUriStr)

/**
 * 多选模式底部操作栏（歌单详情 / 播放单详情共用，对称）：
 * [添加到歌单/播放单]（把选中项追加到另一个歌单/播放单） + [移出歌单/播放单]（二次确认后批量移出）。
 */
@Composable
private fun SelectionActionBar(
    isVideo: Boolean,
    enabled: Boolean,
    onAddToOther: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onAddToOther,
                enabled = enabled,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.PlaylistAdd,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(if (isVideo) "添加到播放单" else "添加到歌单")
            }
            Button(
                onClick = onRemove,
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isVideo) "移出播放单" else "移出歌单")
            }
        }
    }
}

/**
 * 批量「添加到其他歌单 / 播放单」选择弹窗：只列出同类且非当前的目标（歌单列表或视频播放单列表）；
 * 也可以「新建歌单/播放单并添加」把选中的多个条目放到一个新列表里。
 */
@Composable
private fun BatchAddToPlaylistDialog(
    isVideo: Boolean,
    count: Int,
    playlists: List<PlaylistWithCount>,
    onDismiss: () -> Unit,
    onPick: (PlaylistWithCount) -> Unit,
    onCreateNew: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isVideo) "添加到播放单" else "添加到歌单") },
        text = {
            Column {
                Text(
                    if (isVideo) "将选中的 $count 个视频添加到：" else "将选中的 $count 首歌曲添加到：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                if (playlists.isEmpty()) {
                    Text(
                        if (isVideo) "还没有其他播放单，先新建一个吧" else "还没有其他歌单，先新建一个吧",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                        playlists.forEach { pl ->
                            ListItem(
                                headlineContent = { Text(pl.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = {
                                    Text(if (isVideo) "${pl.count} 个视频" else "${pl.count} 首")
                                },
                                modifier = Modifier.clickable { onPick(pl) },
                            )
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                TextButton(onClick = onCreateNew, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(if (isVideo) "新建播放单并添加" else "新建歌单并添加")
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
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
