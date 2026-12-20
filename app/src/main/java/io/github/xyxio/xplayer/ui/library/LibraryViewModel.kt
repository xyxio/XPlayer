package io.github.xyxio.xplayer.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.xyxio.xplayer.data.db.MediaTrack
import io.github.xyxio.xplayer.data.db.PlaylistWithCount
import io.github.xyxio.xplayer.data.prefs.SongDisplaySettings
import io.github.xyxio.xplayer.data.prefs.SongDisplayStore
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

    val scanState: StateFlow<ScanState> = repo.scanState

    private val _kind = MutableStateFlow(MediaKind.AUDIO)
    val kind: StateFlow<MediaKind> = _kind.asStateFlow()

    fun setKind(kind: MediaKind) {
        _kind.value = kind
    }

    /** 视频列表（MediaStore 扫描） */
    val tracks: StateFlow<List<MediaTrack>> = _kind
        .flatMapLatest { if (it == MediaKind.VIDEO) repo.observeTracks(it) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 音乐「全部歌曲」：只显示用户上传的私有曲库 */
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

    // ---------- 导入 ----------
    val importState: StateFlow<ImportResult?> = repo.importState
    fun clearImportState() = repo.clearImportState()
    fun importSongs(uris: List<Uri>) = repo.importSongs(uris)
    fun deleteUploaded(track: MediaTrack) = repo.deleteUploaded(track)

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
}
