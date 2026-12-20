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

    // ---------- 扫描同步 ----------
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tracks: List<MediaTrack>)

    @Query("DELETE FROM media_track WHERE id NOT IN (:keepIds)")
    suspend fun deleteMissing(keepIds: List<Long>)

    @Query("SELECT id FROM media_track")
    suspend fun allIds(): List<Long>

    @Transaction
    suspend fun sync(tracks: List<MediaTrack>) {
        upsertAll(tracks)
        val keep = tracks.map { it.id }
        if (keep.isNotEmpty()) deleteMissing(keep)
    }
}

data class AlbumRow(val name: String, val count: Int, val year: Int, val albumArtist: String?)
data class ArtistRow(val name: String, val count: Int)
data class FolderRow(val path: String, val count: Int, val totalDurationMs: Long)
