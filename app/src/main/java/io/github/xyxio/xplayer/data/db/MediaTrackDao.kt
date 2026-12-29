package io.github.xyxio.xplayer.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaTrackDao {

    @Query("SELECT * FROM media_track WHERE kind = :kind ORDER BY title COLLATE NOCASE ASC")
    fun observeByKind(kind: Int): Flow<List<MediaTrack>>

    // ---------- 用户上传的私有曲库 ----------
    @Query("SELECT * FROM media_track WHERE uploaded = 1 AND kind = 1 ORDER BY sortOrder ASC, dateAdded DESC, title COLLATE NOCASE ASC")
    fun observeUploaded(): Flow<List<MediaTrack>>

    /** 「全部歌曲」拖拽重排：按传入 id 顺序写回 sortOrder=0..n-1 */
    @Transaction
    suspend fun reorderUploaded(ids: List<Long>) {
        ids.forEachIndexed { i, id -> updateSortOrder(id, i) }
    }

    @Query("UPDATE media_track SET sortOrder = :order WHERE id = :id AND uploaded = 1")
    suspend fun updateSortOrder(id: Long, order: Int)

    @Query("SELECT * FROM media_track WHERE uploaded = 1 AND displayName = :name LIMIT 1")
    suspend fun findUploadedByName(name: String): MediaTrack?

    /** 按显示文件名查任意条目（含扫描来的 uploaded=0），用于导入去重 */
    @Query("SELECT * FROM media_track WHERE displayName = :name AND kind = :kind LIMIT 1")
    suspend fun findByDisplayName(name: String, kind: Int): MediaTrack?

    /** 按引用 URI 查已有条目（添加去重） */
    @Query("SELECT * FROM media_track WHERE contentUri = :uri LIMIT 1")
    suspend fun findByContentUri(uri: String): MediaTrack?

    @Query("SELECT * FROM media_track WHERE uploaded = 1")
    suspend fun uploadedAll(): List<MediaTrack>

    /** 所有上传的视频（用于把标题统一规范为实际文件名） */
    @Query("SELECT * FROM media_track WHERE uploaded = 1 AND kind = 2")
    suspend fun uploadedVideos(): List<MediaTrack>

    /** 仅更新标题（视频标题规范化为文件名时使用） */
    @Query("UPDATE media_track SET title = :title WHERE id = :id")
    suspend fun updateTitle(id: Long, title: String)

    @Query("UPDATE media_track SET lyricPath = :path WHERE id = :id")
    suspend fun updateLyricPath(id: Long, path: String?)

    @Query("UPDATE media_track SET coverPath = :path WHERE id = :id")
    suspend fun updateCoverPath(id: Long, path: String?)

    /** 编辑歌曲标签（标题/歌手；M60 起不再编辑专辑，专辑字段保持原值），仅对上传歌曲生效 */
    @Query(
        "UPDATE media_track SET title = :title, artist = :artist " +
            "WHERE id = :id AND uploaded = 1"
    )
    suspend fun updateTitleArtist(id: Long, title: String, artist: String?)

    @Query("SELECT MIN(id) FROM media_track WHERE uploaded = 1")
    suspend fun minUploadedId(): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUploaded(track: MediaTrack)

    @Query("DELETE FROM media_track WHERE id = :id AND uploaded = 1")
    suspend fun deleteUploaded(id: Long)

    @Query("SELECT * FROM media_track ORDER BY title COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<MediaTrack>>

    @Query("SELECT * FROM media_track WHERE id = :id")
    suspend fun byId(id: Long): MediaTrack?

    @Query("SELECT COUNT(*) FROM media_track WHERE kind = :kind")
    fun observeCount(kind: Int): Flow<Int>

    // ---------- 专辑聚合 ----------
    @Query(
        """
        SELECT album AS name, COUNT(*) AS count, MIN(year) AS year, MIN(albumArtist) AS albumArtist
        FROM media_track WHERE kind = :kind AND album IS NOT NULL AND album != ''
        GROUP BY album ORDER BY name COLLATE NOCASE ASC
        """
    )
    fun observeAlbums(kind: Int): Flow<List<AlbumRow>>

    // ---------- 艺人聚合 ----------
    @Query(
        """
        SELECT artist AS name, COUNT(*) AS count
        FROM media_track WHERE kind = :kind AND artist IS NOT NULL AND artist != ''
        GROUP BY artist ORDER BY name COLLATE NOCASE ASC
        """
    )
    fun observeArtists(kind: Int): Flow<List<ArtistRow>>

    // ---------- 文件夹聚合 ----------
    @Query(
        """
        SELECT parentPath AS path, COUNT(*) AS count, SUM(durationMs) AS totalDurationMs
        FROM media_track WHERE kind = :kind AND parentPath IS NOT NULL
        GROUP BY parentPath ORDER BY path ASC
        """
    )
    fun observeFolders(kind: Int): Flow<List<FolderRow>>

    @Query("SELECT * FROM media_track WHERE parentPath = :path AND kind = :kind ORDER BY displayName COLLATE NOCASE ASC")
    fun observeInFolder(path: String, kind: Int): Flow<List<MediaTrack>>

    // ---------- 播放统计 ----------
    @Query("UPDATE media_track SET playCount = playCount + 1, lastPlayedAt = :now WHERE id = :id")
    suspend fun bumpPlayCount(id: Long, now: Long)

    @Query("UPDATE media_track SET lastPositionMs = :positionMs WHERE id = :id")
    suspend fun savePosition(id: Long, positionMs: Long)

    @Query("UPDATE media_track SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("SELECT * FROM media_track WHERE isFavorite = 1 ORDER BY lastPlayedAt DESC")
    fun observeFavorites(): Flow<List<MediaTrack>>

    // ---------- 最近播放（视频） ----------
    @Query(
        "SELECT * FROM media_track WHERE kind = 2 AND lastPlayedAt > 0 " +
            "ORDER BY lastPlayedAt DESC LIMIT :limit"
    )
    fun observeRecentVideos(limit: Int = 50): Flow<List<MediaTrack>>

    // ---------- 扫描同步 ----------
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tracks: List<MediaTrack>)

    /** M64：扫描来的全部行（用于扫描同步前合并已有用户数据：播放统计/续播位置/收藏等） */
    @Query("SELECT * FROM media_track WHERE uploaded = 0")
    suspend fun allScanned(): List<MediaTrack>

    /** 只清理扫描来的（uploaded=0）条目，上传歌曲不受重新扫描影响 */
    @Query("DELETE FROM media_track WHERE uploaded = 0 AND id NOT IN (:keepIds)")
    suspend fun deleteMissing(keepIds: List<Long>)

    @Query("DELETE FROM media_track WHERE uploaded = 0")
    suspend fun deleteAllScanned()

    @Query("SELECT id FROM media_track")
    suspend fun allIds(): List<Long>

    /** 旧扫描记录（仅用于重扫时按路径迁移播放单/字幕引用） */
    @Query("SELECT id, filePath FROM media_track WHERE uploaded = 0 AND filePath IS NOT NULL")
    suspend fun scannedIdPaths(): List<ScannedIdPath>

    @Transaction
    suspend fun sync(tracks: List<MediaTrack>) {
        if (tracks.isEmpty()) {
            deleteAllScanned()
            return
        }
        // M64：upsertAll 是 REPLACE 写入，扫描得到的 MediaTrack 播放统计/位置都是默认值 0；
        // 必须先把已有扫描行上的用户数据合并回来，否则每次启动扫描都会把
        // playCount / lastPlayedAt / lastPositionMs（最近播放记录 + 视频续播位置）/ isFavorite 等清零。
        val existingById = allScanned().associateBy { it.id }
        val merged = tracks.map { t ->
            val e = existingById[t.id]
            if (e == null) t else t.copy(
                playCount = e.playCount,
                lastPlayedAt = e.lastPlayedAt,
                isFavorite = e.isFavorite,
                lastPositionMs = e.lastPositionMs,
                uploaded = e.uploaded || t.uploaded,
                lyricPath = e.lyricPath ?: t.lyricPath,
                coverPath = e.coverPath ?: t.coverPath,
                sortOrder = e.sortOrder,
                contentUri = e.contentUri ?: t.contentUri,
            )
        }
        upsertAll(merged)
        deleteMissing(tracks.map { it.id })
    }
}

data class ScannedIdPath(val id: Long, val filePath: String)

data class AlbumRow(val name: String, val count: Int, val year: Int, val albumArtist: String?)
data class ArtistRow(val name: String, val count: Int)
data class FolderRow(val path: String, val count: Int, val totalDurationMs: Long)
