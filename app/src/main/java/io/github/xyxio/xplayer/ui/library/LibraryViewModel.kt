package io.github.xyxio.xplayer.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.xyxio.xplayer.data.db.MediaTrack
import io.github.xyxio.xplayer.data.db.PlaylistType
import io.github.xyxio.xplayer.data.db.PlaylistWithCount
import io.github.xyxio.xplayer.data.prefs.SongDisplaySettings
import io.github.xyxio.xplayer.data.prefs.SongDisplayStore
import io.github.xyxio.xplayer.data.prefs.VideoDisplaySettings
import io.github.xyxio.xplayer.data.prefs.VideoDisplayStore
import io.github.xyxio.xplayer.data.prefs.LyricFolderSettings
import io.github.xyxio.xplayer.data.prefs.LyricFolderStore
import io.github.xyxio.xplayer.data.repo.ImportResult
import io.github.xyxio.xplayer.data.repo.MediaRepository
import io.github.xyxio.xplayer.data.repo.ScanState
import io.github.xyxio.xplayer.domain.MediaKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val repo: MediaRepository,
    private val displayStore: SongDisplayStore,
    private val videoDisplayStore: VideoDisplayStore,
    private val lyricFolderStore: LyricFolderStore,
) : ViewModel() {

    // ---------- 歌曲列表显示设置（全局开关，持久化） ----------
    val display: StateFlow<SongDisplaySettings> = displayStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SongDisplaySettings())

    /** 总开关：true=全部显示，false=只显示歌名 */
    fun setDisplayAll(on: Boolean) {
        viewModelScope.launch { displayStore.setAll(on) }
    }

    /** 单项开关 */
    fun updateDisplay(transform: (SongDisplaySettings) -> SongDisplaySettings) {
        viewModelScope.launch { displayStore.update(transform) }
    }

    // ---------- 视频列表显示设置（视频播放单内，全局开关，持久化） ----------
    val videoDisplay: StateFlow<VideoDisplaySettings> = videoDisplayStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VideoDisplaySettings())

    /** 视频总开关：true=全部显示，false=只显示标题 */
    fun setVideoDisplayAll(on: Boolean) {
        viewModelScope.launch { videoDisplayStore.setAll(on) }
    }

    /** 视频单项开关 */
    fun updateVideoDisplay(transform: (VideoDisplaySettings) -> VideoDisplaySettings) {
        viewModelScope.launch { videoDisplayStore.update(transform) }
    }

    val scanState: StateFlow<ScanState> = repo.scanState

    private val _kind = MutableStateFlow(MediaKind.AUDIO)
    val kind: StateFlow<MediaKind> = _kind.asStateFlow()

    fun setKind(kind: MediaKind) {
        _kind.value = kind
        if (kind == MediaKind.VIDEO) {
            // 回到视频根页：播放单列表（不保留上次的播放单/最近播放视图）
            _selectedVideoPlaylist.value = null
            _showRecentVideos.value = false
        }
    }

    /** 视频列表（MediaStore 扫描） */
    val tracks: StateFlow<List<MediaTrack>> = _kind
        .flatMapLatest { if (it == MediaKind.VIDEO) repo.observeTracks(it) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 全部上传歌曲（音乐库），供内部逻辑使用（界面通过歌单展示） */
    val uploadedTracks: StateFlow<List<MediaTrack>> = repo.observeUploaded()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val albums: StateFlow<List<io.github.xyxio.xplayer.data.db.AlbumRow>> = _kind
        .flatMapLatest { repo.observeAlbums(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val artists: StateFlow<List<io.github.xyxio.xplayer.data.db.ArtistRow>> = _kind
        .flatMapLatest { repo.observeArtists(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val folders: StateFlow<List<io.github.xyxio.xplayer.data.db.FolderRow>> = _kind
        .flatMapLatest { repo.observeFolders(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        repo.scan()
        repo.backfillCovers()
    }

    fun rescan() = repo.scan(force = true)

    // ---------- 歌词文件夹（音乐设置抽屉里配置，供 LyricFinder 兜底检索 .lrc/.lyr） ----------
    val lyricFolders: StateFlow<LyricFolderSettings> = lyricFolderStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LyricFolderSettings())

    /** 添加歌词文件夹（SAF 目录树授权在 UI 层 takePersistableUriPermission 后调用） */
    fun addLyricFolder(treeUri: Uri, onAdded: (Boolean) -> Unit = {}) {
        viewModelScope.launch { onAdded(lyricFolderStore.add(treeUri)) }
    }

    fun removeLyricFolder(treeUri: String) {
        viewModelScope.launch { lyricFolderStore.remove(treeUri) }
    }

    // ---------- 导入 ----------
    val importState: StateFlow<ImportResult?> = repo.importState
    fun clearImportState() = repo.clearImportState()
    fun importSongs(uris: List<Uri>, addToPlaylistId: Long? = null) = repo.importSongs(uris, addToPlaylistId)
    val videoImportState: StateFlow<io.github.xyxio.xplayer.data.repo.VideoImportResult?> = repo.videoImportState
    fun clearVideoImportState() = repo.clearVideoImportState()
    fun importVideos(uris: List<Uri>, addToVideoPlaylistId: Long? = null) = repo.importVideos(uris, addToVideoPlaylistId)
    /** 文件夹批量添加：目录里的音频与视频一起加入（可指定加入的歌单/视频播放单） */
    val folderImportState: StateFlow<io.github.xyxio.xplayer.data.repo.MusicImporter.FolderImportResult?> = repo.folderImportState
    fun clearFolderImportState() = repo.clearFolderImportState()
    fun importFolder(treeUri: Uri, addToPlaylistId: Long? = null, addToVideoPlaylistId: Long? = null) =
        repo.importFolder(treeUri, addToPlaylistId, addToVideoPlaylistId)
    fun deleteUploaded(track: MediaTrack) = repo.deleteUploaded(track)
    val trimState: StateFlow<io.github.xyxio.xplayer.data.repo.MediaRepository.TrimState> = repo.trimState
    fun clearTrimState() = repo.clearTrimState()

    /** 编辑歌曲标签（标题/歌手/专辑），列表即时刷新 */
    fun updateTrackTags(id: Long, title: String, artist: String?, album: String?) {
        viewModelScope.launch { repo.updateTrackTags(id, title, artist, album) }
    }

    /** 裁剪歌曲段落（生成新条目，原歌保留） */
    fun trimSong(track: MediaTrack, startMs: Long, endMs: Long) = repo.trimSong(track, startMs, endMs)

    // ---------- 歌单 ----------
    val playlists: StateFlow<List<PlaylistWithCount>> = repo.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedPlaylist = MutableStateFlow<Long?>(null)
    val selectedPlaylist: StateFlow<Long?> = _selectedPlaylist.asStateFlow()

    val playlistSongs: StateFlow<List<MediaTrack>> = _selectedPlaylist
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repo.observePlaylistSongs(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedPlaylistName: StateFlow<String> = _selectedPlaylist
        .flatMapLatest { id ->
            if (id == null) flowOf("") else repo.observePlaylists().map { list ->
                list.firstOrNull { it.id == id }?.name ?: ""
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    fun openPlaylist(id: Long) { _selectedPlaylist.value = id }
    fun closePlaylist() { _selectedPlaylist.value = null }

    fun createPlaylist(name: String, thenOpen: Boolean = false, addTracks: List<MediaTrack> = emptyList()) {
        viewModelScope.launch {
            val id = repo.createPlaylist(name)
            if (addTracks.isNotEmpty()) repo.addToPlaylist(id, addTracks.map { it.id })
            if (thenOpen) _selectedPlaylist.value = id
        }
    }

    fun renamePlaylist(id: Long, name: String) {
        viewModelScope.launch { repo.renamePlaylist(id, name) }
    }

    fun deletePlaylist(id: Long) {
        viewModelScope.launch {
            repo.deletePlaylist(id)
            if (_selectedPlaylist.value == id) _selectedPlaylist.value = null
        }
    }

    fun addToPlaylist(playlistId: Long, tracks: List<MediaTrack>) {
        viewModelScope.launch { repo.addToPlaylist(playlistId, tracks.map { it.id }) }
    }

    fun removeFromPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch { repo.removeFromPlaylist(playlistId, trackId) }
    }

    /** 多选批量移出歌单/播放单（仅移出关联，不删除曲库条目与原文件） */
    fun removeFromPlaylistBatch(playlistId: Long, trackIds: List<Long>) {
        if (trackIds.isEmpty()) return
        viewModelScope.launch { repo.removeFromPlaylist(playlistId, trackIds) }
    }

    // ---------- 拖拽排序 ----------
    /** 歌单/视频播放单列表重排 */
    fun reorderPlaylists(ids: List<Long>) { viewModelScope.launch { repo.reorderPlaylists(ids) } }
    /** 歌单/视频播放单内歌曲重排 */
    fun reorderPlaylistSongs(playlistId: Long, trackIds: List<Long>) {
        viewModelScope.launch { repo.reorderPlaylistSongs(playlistId, trackIds) }
    }
    /** 全部歌曲重排 */
    fun reorderUploadedSongs(ids: List<Long>) { viewModelScope.launch { repo.reorderUploadedSongs(ids) } }

    // ---------- 视频播放单（复用 playlist 表，type=VIDEO） ----------
    val videoPlaylists: StateFlow<List<PlaylistWithCount>> = repo.observePlaylists(PlaylistType.VIDEO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedVideoPlaylist = MutableStateFlow<Long?>(null)
    val selectedVideoPlaylist: StateFlow<Long?> = _selectedVideoPlaylist.asStateFlow()

    val videoPlaylistSongs: StateFlow<List<MediaTrack>> = _selectedVideoPlaylist
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repo.observePlaylistSongs(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedVideoPlaylistName: StateFlow<String> = _selectedVideoPlaylist
        .flatMapLatest { id ->
            if (id == null) flowOf("") else repo.observePlaylists(PlaylistType.VIDEO).map { list ->
                list.firstOrNull { it.id == id }?.name ?: ""
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    fun openVideoPlaylist(id: Long) {
        _showRecentVideos.value = false
        _selectedVideoPlaylist.value = id
    }
    fun closeVideoPlaylist() { _selectedVideoPlaylist.value = null }

    fun createVideoPlaylist(name: String, addTracks: List<MediaTrack> = emptyList(), thenOpen: Boolean = true) {
        viewModelScope.launch {
            val id = repo.createPlaylist(name, PlaylistType.VIDEO)
            if (addTracks.isNotEmpty()) repo.addToPlaylist(id, addTracks.map { it.id })
            if (thenOpen) {
                _showRecentVideos.value = false
                _selectedVideoPlaylist.value = id
            }
        }
    }

    fun renameVideoPlaylist(id: Long, name: String) {
        viewModelScope.launch { repo.renamePlaylist(id, name) }
    }

    fun deleteVideoPlaylist(id: Long) {
        viewModelScope.launch {
            repo.deletePlaylist(id)
            if (_selectedVideoPlaylist.value == id) _selectedVideoPlaylist.value = null
        }
    }

    fun addToVideoPlaylist(playlistId: Long, tracks: List<MediaTrack>) {
        viewModelScope.launch { repo.addToPlaylist(playlistId, tracks.map { it.id }) }
    }

    fun removeFromVideoPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch { repo.removeFromPlaylist(playlistId, trackId) }
    }

    // ---------- 视频最近播放 ----------
    val recentVideos: StateFlow<List<MediaTrack>> = repo.observeRecentVideos()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _showRecentVideos = MutableStateFlow(false)
    val showRecentVideos: StateFlow<Boolean> = _showRecentVideos.asStateFlow()

    fun openRecentVideos() {
        _selectedVideoPlaylist.value = null
        _showRecentVideos.value = true
    }

    fun closeRecentVideos() { _showRecentVideos.value = false }

    fun markVideoPlayed(id: Long) = repo.markVideoPlayed(id)
}
