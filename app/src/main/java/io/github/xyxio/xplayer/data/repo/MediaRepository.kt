package io.github.xyxio.xplayer.data.repo

import android.content.Context
import android.net.Uri
import io.github.xyxio.xplayer.data.db.MediaTrack
import io.github.xyxio.xplayer.data.db.Playlist
import io.github.xyxio.xplayer.data.db.PlaylistSong
import io.github.xyxio.xplayer.data.db.PlaylistType
import io.github.xyxio.xplayer.data.db.PlaylistWithCount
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
    private val playlistDao = db.playlistDao()
    private val scanner = MediaScanner(context.contentResolver)
    private val importer = MusicImporter(context, context.contentResolver, dao)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _scanState = MutableStateFlow<ScanState>(ScanState.Idle)
    val scanState: StateFlow<ScanState> = _scanState.asStateFlow()

    fun observeTracks(kind: MediaKind): Flow<List<MediaTrack>> = dao.observeByKind(kind.value)
    /** 音乐 Tab「全部歌曲」：只显示用户上传的私有曲库 */
    fun observeUploaded(): Flow<List<MediaTrack>> = dao.observeUploaded()
    fun observeAlbums(kind: MediaKind) = dao.observeAlbums(kind.value)
    fun observeArtists(kind: MediaKind) = dao.observeArtists(kind.value)
    fun observeFolders(kind: MediaKind) = dao.observeFolders(kind.value)
    fun observeInFolder(path: String, kind: MediaKind) = dao.observeInFolder(path, kind.value)
    fun observeFavorites() = dao.observeFavorites()
    suspend fun track(id: Long) = dao.byId(id)

    // ---------- 私有曲库导入 ----------
    private val _importState = MutableStateFlow<ImportResult?>(null)
    val importState: StateFlow<ImportResult?> = _importState.asStateFlow()

    fun clearImportState() { _importState.value = null }

    /**
     * 通过系统文件管理器选中的文件添加歌曲（直接引用原文件，不复制音频）。
     * [addToPlaylistId] 非空时（歌单详情内「添加歌曲」）把本次新添加的歌曲自动加入该歌单。
     */
    fun importSongs(uris: List<Uri>, addToPlaylistId: Long? = null) {
        if (uris.isEmpty()) return
        scope.launch {
            try {
                val result = importer.import(uris)
                if (addToPlaylistId != null) {
                    val ids = importer.importedSongIds.toList()
                    if (ids.isNotEmpty()) {
                        playlistDao.append(addToPlaylistId, ids, System.currentTimeMillis())
                        _importState.value = ImportResult(result.imported, result.skipped, result.lyrics, addedToPlaylist = ids.size)
                    } else {
                        _importState.value = ImportResult(result.imported, result.skipped, result.lyrics)
                    }
                } else {
                    _importState.value = result
                }
            } catch (e: Exception) {
                _importState.value = ImportResult(0, uris.size, 0)
            }
        }
    }

    // ---------- 视频导入 ----------
    private val _videoImportState = MutableStateFlow<VideoImportResult?>(null)
    val videoImportState: StateFlow<VideoImportResult?> = _videoImportState.asStateFlow()

    fun clearVideoImportState() { _videoImportState.value = null }

    fun importVideos(uris: List<Uri>, addToVideoPlaylistId: Long? = null) {
        if (uris.isEmpty()) return
        scope.launch {
            try {
                val result = importer.importVideos(uris)
                // 若指定了播放单（播放单详情内导入→自动加入）：把本次新导入的视频加入该播放单
                if (addToVideoPlaylistId != null) {
                    val ids = importer.importedIds.toList()
                    if (ids.isNotEmpty()) {
                        playlistDao.append(addToVideoPlaylistId, ids, System.currentTimeMillis())
                    }
                    // 播放单内导入场景：提示「已加入播放单」数量（新导入 + 库里已有并入播放单的）
                    _videoImportState.value = VideoImportResult(
                        imported = ids.size,
                        skipped = 0,
                        addedToPlaylist = ids.size,
                    )
                    return@launch
                }
                _videoImportState.value = result
            } catch (e: Exception) {
                _videoImportState.value = VideoImportResult(0, uris.size)
            }
        }
    }

    // ---------- 文件夹批量添加（音频 + 视频同时加入） ----------
    private val _folderImportState = MutableStateFlow<MusicImporter.FolderImportResult?>(null)
    val folderImportState: StateFlow<MusicImporter.FolderImportResult?> = _folderImportState.asStateFlow()

    fun clearFolderImportState() { _folderImportState.value = null }

    /**
     * 添加文件夹：选中系统文件管理器中的一个目录，把其中的音频与视频一起加入。
     * [addToPlaylistId] 非空（在歌单详情内添加）→ 本次加入的歌曲自动加入该歌单；
     * [addToVideoPlaylistId] 非空（在视频播放单详情内添加）→ 本次加入的视频自动加入该播放单。
     */
    fun importFolder(treeUri: Uri, addToPlaylistId: Long? = null, addToVideoPlaylistId: Long? = null) {
        scope.launch {
            try {
                val result = importer.importFolder(treeUri, addToPlaylistId, addToVideoPlaylistId)
                var addedSongs = 0
                var addedVideos = 0
                if (addToPlaylistId != null && result.songIds.isNotEmpty()) {
                    val existing = playlistDao.trackIds(addToPlaylistId).toSet()
                    addedSongs = result.songIds.count { it !in existing }
                    if (addedSongs > 0) playlistDao.append(addToPlaylistId, result.songIds, System.currentTimeMillis())
                }
                if (addToVideoPlaylistId != null && result.videoIds.isNotEmpty()) {
                    val existing = playlistDao.trackIds(addToVideoPlaylistId).toSet()
                    addedVideos = result.videoIds.count { it !in existing }
                    if (addedVideos > 0) playlistDao.append(addToVideoPlaylistId, result.videoIds, System.currentTimeMillis())
                }
                _folderImportState.value = result.copy(addedSongsToPlaylist = addedSongs, addedVideosToPlaylist = addedVideos)
            } catch (e: Exception) {
                _folderImportState.value = MusicImporter.FolderImportResult()
            }
        }
    }

    /**
     * 删除上传歌曲/添加的视频：清理歌单关联 + 记录；
     * 仅删除应用私有目录内的副本文件（旧版导入复制到 files/music、裁剪产物等），
     * 直接引用的手机原文件（contentUri / 外部路径）绝不删除。
     */
    fun deleteUploaded(track: MediaTrack) {
        if (!track.uploaded) return
        scope.launch {
            // 仅当条目指向应用私有目录内的旧版副本（files/music/...）时才删文件；引用原文件不删
            val privateDir = context.filesDir.absolutePath + "/"
            val fp = track.filePath
            if (track.contentUri.isNullOrEmpty() && fp != null && fp.startsWith(privateDir)) {
                runCatching { java.io.File(fp).delete() }
            }
            runCatching { track.lyricPath?.let { java.io.File(it).delete() } }
            runCatching { track.coverPath?.let { java.io.File(it).delete() } }
            playlistDao.removeTrackEverywhere(track.id)
            dao.deleteUploaded(track.id)
        }
    }

    /** 升级后为已有上传歌曲补提取内嵌封面（只跑一次/按需） */
    fun backfillCovers() {
        scope.launch { runCatching { importer.backfillCovers() } }
    }

    /** 编辑歌曲标签（标题/歌手/专辑） */
    suspend fun updateTrackTags(id: Long, title: String, artist: String?, album: String?) =
        dao.updateTags(id, title.trim(), artist?.trim()?.takeIf { it.isNotEmpty() }, album?.trim()?.takeIf { it.isNotEmpty() })

    /** 裁剪状态 */
    sealed interface TrimState {
        data object Idle : TrimState
        data class Running(val progress: Float) : TrimState
        data class Done(val message: String) : TrimState
        data class Failed(val message: String) : TrimState
    }

    private val _trimState = MutableStateFlow<TrimState>(TrimState.Idle)
    val trimState: StateFlow<TrimState> = _trimState.asStateFlow()

    fun clearTrimState() { _trimState.value = TrimState.Idle }

    /**
     * 裁剪上传歌曲的 [startMs]–[endMs] 段落，生成新的上传条目（原歌曲保留）。
     * 新标题默认「原标题(剪辑)」。
     */
    fun trimSong(track: MediaTrack, startMs: Long, endMs: Long) {
        if (_trimState.value is TrimState.Running) return
        scope.launch {
            try {
                _trimState.value = TrimState.Running(0f)
                // libmpv 不支持 content://：引用原文件的条目先复制到缓存临时文件作为裁剪输入
                var tempCopy: java.io.File? = null
                val src: String = if (!track.contentUri.isNullOrEmpty()) {
                    val tmp = java.io.File(context.cacheDir, "trim-src-${track.id}.tmp")
                    context.contentResolver.openInputStream(Uri.parse(track.contentUri))?.use { ins ->
                        tmp.outputStream().use { out -> ins.copyTo(out) }
                    } ?: throw IllegalStateException("无法读取原文件")
                    tempCopy = tmp
                    tmp.absolutePath
                } else {
                    track.filePath ?: throw IllegalStateException("该歌曲没有本地文件")
                }
                val newTitle = "${track.title}(剪辑)"
                val safeName = newTitle.replace(Regex("[\\\\/:*?\"<>|]"), "_") + ".wav"
                val outFile = java.io.File(context.filesDir, "music/$safeName")
                try {
                    AudioTrim.trimToWav(context, src, startMs, endMs, outFile) { p ->
                        _trimState.value = TrimState.Running(p)
                    }
                } finally {
                    runCatching { tempCopy?.delete() }
                }
                val newTrack = importer.insertFile(outFile, newTitle)
                _trimState.value = TrimState.Done("已生成剪辑：「${newTrack.title}」(${io.github.xyxio.xplayer.ui.formatDuration(newTrack.durationMs)})")
            } catch (e: Exception) {
                _trimState.value = TrimState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /**
     * 重扫后按文件路径迁移引用：MediaStore 的 _ID 在文件被删除后重新加入时会变化，
     * 这里把旧 id 的播放单关联和字幕缓存目录迁到新 id，避免「播放单变空 / 字幕丢失」。
     */
    private suspend fun remapAfterRescan(oldIdPaths: List<io.github.xyxio.xplayer.data.db.ScannedIdPath>, newTracks: List<MediaTrack>) {
        val newIdByPath = newTracks.mapNotNull { t -> t.filePath?.let { it to t.id } }.toMap()
        val newIds = newTracks.map { it.id }.toSet()
        for (old in oldIdPaths) {
            if (old.id in newIds) continue
            val newId = newIdByPath[old.filePath] ?: continue
            if (newId == old.id) continue
            runCatching { playlistDao.remapTrackId(old.id, newId) }
            // 字幕缓存目录 filesDir/subtitles/<id> 同步改名
            runCatching {
                val dir = java.io.File(context.filesDir, "subtitles")
                val oldDir = java.io.File(dir, old.id.toString())
                val newDir = java.io.File(dir, newId.toString())
                if (oldDir.isDirectory && !newDir.exists()) oldDir.renameTo(newDir)
            }
        }
    }

    // ---------- 歌单 ----------
    fun observePlaylists(type: Int = PlaylistType.SONG): Flow<List<PlaylistWithCount>> =
        playlistDao.observeWithCount(type)
    fun observePlaylistSongs(id: Long): Flow<List<MediaTrack>> = playlistDao.observeSongs(id)
    suspend fun playlist(id: Long): Playlist? = playlistDao.byId(id)

    suspend fun createPlaylist(name: String, type: Int = PlaylistType.SONG): Long =
        playlistDao.insert(
            Playlist(
                name = name.trim(),
                createdAt = System.currentTimeMillis(),
                type = type,
                position = playlistDao.maxPosition(type) + 1,
            )
        )

    suspend fun renamePlaylist(id: Long, name: String) {
        val p = playlistDao.byId(id) ?: return
        playlistDao.update(p.copy(name = name.trim()))
    }

    suspend fun deletePlaylist(id: Long) = playlistDao.delete(id)

    suspend fun addToPlaylist(playlistId: Long, trackIds: List<Long>) =
        playlistDao.append(playlistId, trackIds, System.currentTimeMillis())

    suspend fun removeFromPlaylist(playlistId: Long, trackId: Long) =
        playlistDao.removeSong(playlistId, trackId)

    /** 批量移出歌单/播放单：只删 playlist_song 关联，不动曲库条目与原文件 */
    suspend fun removeFromPlaylist(playlistId: Long, trackIds: List<Long>) {
        if (trackIds.isNotEmpty()) playlistDao.removeSongs(playlistId, trackIds)
    }

    // ---------- 拖拽排序 ----------
    /** 歌单/视频播放单列表按传入顺序重排 */
    suspend fun reorderPlaylists(ids: List<Long>) = playlistDao.reorder(ids)

    /** 某个歌单/视频播放单内歌曲按传入 trackId 顺序重排 */
    suspend fun reorderPlaylistSongs(playlistId: Long, trackIds: List<Long>) =
        playlistDao.reorderSongs(playlistId, trackIds)

    /** 「全部歌曲」按传入 id 顺序重排 */
    suspend fun reorderUploadedSongs(ids: List<Long>) = dao.reorderUploaded(ids)

    // ---------- 视频最近播放 ----------
    fun observeRecentVideos(limit: Int = 50): Flow<List<MediaTrack>> = dao.observeRecentVideos(limit)

    /** 播放视频时记录最近播放时间（驱动最近播放列表排序） */
    fun markVideoPlayed(id: Long) {
        scope.launch { runCatching { dao.bumpPlayCount(id, System.currentTimeMillis()) } }
    }

    /** 触发一次后台扫描；重复调用无副作用（Running 时忽略） */
    fun scan(force: Boolean = false) {
        if (!force && _scanState.value == ScanState.Running) return
        _scanState.value = ScanState.Running
        scope.launch {
            try {
                // 音乐改为私有上传曲库，扫描只负责视频
                val tracks = scanner.scanVideoOnly()
                val oldIdPaths = dao.scannedIdPaths()
                dao.sync(tracks)
                normalizeUploadedVideoTitles()
                remapAfterRescan(oldIdPaths, tracks)
                playlistDao.pruneMissing()
                _scanState.value = ScanState.Done(tracks.size)
            } catch (e: Exception) {
                _scanState.value = ScanState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /**
     * 历史数据修复：已添加（uploaded=1）的视频，标题统一改为「实际文件名（去扩展名）」。
     * 旧版导入时优先用了内嵌 title 标签，而部分课程/下载视频的内嵌 title 与文件夹中的真实文件名不同
     * （例如 "1_命题逻辑的基本概念.mp4" 的内嵌 title 是 "1_课时一命题逻辑的基本概念_33319225268"），
     * 导致列表标题与文件名对不上。displayName 在导入时就是真实文件名，这里据此纠正。
     */
    private suspend fun normalizeUploadedVideoTitles() {
        for (v in dao.uploadedVideos()) {
            val raw = v.displayName?.takeIf { it.isNotBlank() }
                ?: v.contentUri?.substringAfterLast('/')
                    ?.let { runCatching { Uri.decode(it) }.getOrNull() }
                    ?.substringAfterLast('/')
                ?: continue
            val name = raw.substringBeforeLast('.').ifBlank { raw }
            if (v.title != name) runCatching { dao.updateTitle(v.id, name) }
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
