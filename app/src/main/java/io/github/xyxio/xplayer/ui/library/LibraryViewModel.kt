package io.github.xyxio.xplayer.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.xyxio.xplayer.data.db.AlbumRow
import io.github.xyxio.xplayer.data.db.ArtistRow
import io.github.xyxio.xplayer.data.db.FolderRow
import io.github.xyxio.xplayer.data.db.MediaTrack
import io.github.xyxio.xplayer.data.repo.MediaRepository
import io.github.xyxio.xplayer.data.repo.ScanState
import io.github.xyxio.xplayer.domain.MediaKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(private val repo: MediaRepository) : ViewModel() {

    val scanState: StateFlow<ScanState> = repo.scanState

    private val _kind = MutableStateFlow(MediaKind.AUDIO)
    val kind: StateFlow<MediaKind> = _kind.asStateFlow()

    fun setKind(kind: MediaKind) {
        _kind.value = kind
    }

    val tracks: StateFlow<List<MediaTrack>> = _kind
        .flatMapLatest { repo.observeTracks(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val albums: StateFlow<List<AlbumRow>> = _kind
        .flatMapLatest { repo.observeAlbums(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val artists: StateFlow<List<ArtistRow>> = _kind
        .flatMapLatest { repo.observeArtists(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val folders: StateFlow<List<FolderRow>> = _kind
        .flatMapLatest { repo.observeFolders(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        repo.scan()
    }

    fun rescan() = repo.scan(force = true)
}
