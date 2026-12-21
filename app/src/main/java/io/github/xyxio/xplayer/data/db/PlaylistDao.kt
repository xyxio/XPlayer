package io.github.xyxio.xplayer.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class PlaylistWithCount(val id: Long, val name: String, val count: Int)

@Dao
interface PlaylistDao {

    @Query("SELECT * FROM playlist WHERE type = :type ORDER BY createdAt DESC")
    fun observeAll(type: Int = PlaylistType.SONG): Flow<List<Playlist>>

    /** 按类型统计曲目数的播放单列表（视频播放单同样复用 playlist_song） */
    @Query(
        """
        SELECT p.id AS id, p.name AS name, COUNT(ps.trackId) AS count
        FROM playlist p LEFT JOIN playlist_song ps ON ps.playlistId = p.id
        WHERE p.type = :type
        GROUP BY p.id ORDER BY p.createdAt DESC
        """
    )
    fun observeWithCount(type: Int = PlaylistType.SONG): Flow<List<PlaylistWithCount>>

    @Insert
    suspend fun insert(playlist: Playlist): Long

    @androidx.room.Update
    suspend fun update(playlist: Playlist)

    @Query("DELETE FROM playlist WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM playlist WHERE id = :id")
    suspend fun byId(id: Long): Playlist?

    // ---------- 歌单歌曲 ----------
    @Query(
        """
        SELECT t.* FROM media_track t
        JOIN playlist_song ps ON ps.trackId = t.id
        WHERE ps.playlistId = :playlistId
        ORDER BY ps.position ASC
        """
    )
    fun observeSongs(playlistId: Long): Flow<List<MediaTrack>>

    @Query("SELECT COUNT(*) FROM playlist_song WHERE playlistId = :playlistId")
    suspend fun songCount(playlistId: Long): Int

    /** 只统计仍存在于 media_track 的曲目（视频被删除后不计入） */
    @Query(
        """
        SELECT COUNT(*) FROM playlist_song ps
        JOIN media_track t ON t.id = ps.trackId
        WHERE ps.playlistId = :playlistId
        """
    )
    suspend fun liveCount(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addSongs(links: List<PlaylistSong>)

    @Query("DELETE FROM playlist_song WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeSong(playlistId: Long, trackId: Long)

    @Query("DELETE FROM playlist_song WHERE trackId = :trackId")
    suspend fun removeTrackEverywhere(trackId: Long)

    /** 追加到歌单尾部（position = 现有最大 +1） */
    @Transaction
    suspend fun append(playlistId: Long, trackIds: List<Long>, now: Long) {
        val base = liveCount(playlistId)
        addSongs(trackIds.mapIndexed { i, tid -> PlaylistSong(playlistId, tid, base + i, now) })
    }

    /** 清理已不存在的曲目关联（扫描同步后调用） */
    @Query("DELETE FROM playlist_song WHERE trackId NOT IN (SELECT id FROM media_track)")
    suspend fun pruneMissing()

    /** 视频被删除后重新入库（MediaStore 给了新 id）：把播放单里对旧 id 的引用迁到新 id */
    @Query("UPDATE OR REPLACE playlist_song SET trackId = :newId WHERE trackId = :oldId")
    suspend fun remapTrackId(oldId: Long, newId: Long)
}
