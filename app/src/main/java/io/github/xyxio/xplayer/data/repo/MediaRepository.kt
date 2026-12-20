package io.github.xyxio.xplayer.data.repo

import android.content.Context
import io.github.xyxio.xplayer.data.db.MediaTrack
import io.github.xyxio.xplayer.data.db.XPlayerDatabase
import io.github.xyxio.xplayer.data.scan.MediaScanner
import io.github.xyxio.xplayer.domain.MediaKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ScanState {
    data object Idle : ScanState
    data object Running : ScanState
    data class Done(val count: Int) : ScanState
    data class Failed(val message: String) : ScanState
}

class MediaRepository private constructor(private val context: Context) {

    private val db = XPlayerDatabase.get(context)
    private val dao = db.mediaTrackDao()
    private val scanner = MediaScanner(context.contentResolver)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _scanState = MutableStateFlow<ScanState>(ScanState.Idle)
    val scanState: StateFlow<ScanState> = _scanState.asStateFlow()

    fun observeTracks(kind: MediaKind): Flow<List<MediaTrack>> = dao.observeByKind(kind.value)
    fun observeAlbums(kind: MediaKind) = dao.observeAlbums(kind.value)
    fun observeArtists(kind: MediaKind) = dao.observeArtists(kind.value)
    fun observeFolders(kind: MediaKind) = dao.observeFolders(kind.value)
    fun observeInFolder(path: String, kind: MediaKind) = dao.observeInFolder(path, kind.value)
    fun observeFavorites() = dao.observeFavorites()
    suspend fun track(id: Long) = dao.byId(id)

    /** 触发一次后台扫描；重复调用无副作用（Running 时忽略） */
    fun scan(force: Boolean = false) {
        if (!force && _scanState.value == ScanState.Running) return
        _scanState.value = ScanState.Running
        scope.launch {
            try {
                val tracks = scanner.scanAll()
                dao.sync(tracks)
                _scanState.value = ScanState.Done(tracks.size)
            } catch (e: Exception) {
                _scanState.value = ScanState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    suspend fun bumpPlay(id: Long) = dao.bumpPlayCount(id, System.currentTimeMillis())
    suspend fun savePosition(id: Long, ms: Long) = dao.savePosition(id, ms)
    suspend fun setFavorite(id: Long, fav: Boolean) = dao.setFavorite(id, fav)

    companion object {
        @Volatile
        private var instance: MediaRepository? = null

        fun get(context: Context): MediaRepository =
            instance ?: synchronized(this) {
                instance ?: MediaRepository(context.applicationContext).also { instance = it }
            }
    }
}
