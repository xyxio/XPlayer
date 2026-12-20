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

    @Query("SELECT * FROM playlist ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<Playlist>>

    @Query(
        """
        SELECT p.id AS id, p.name AS name, COUNT(ps.trackId) AS count
        FROM playlist p LEFT JOIN playlist_song ps ON ps.playlistId = p.id
        GROUP BY p.id ORDER BY p.createdAt DESC
        """
    )
    fun observeWithCount(): Flow<List<PlaylistWithCount>>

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

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addSongs(links: List<PlaylistSong>)

    @Query("DELETE FROM playlist_song WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeSong(playlistId: Long, trackId: Long)

    @Query("DELETE FROM playlist_song WHERE trackId = :trackId")
    suspend fun removeTrackEverywhere(trackId: Long)

    /** 追加到歌单尾部（position = 现有最大 +1） */
    @Transaction
    suspend fun append(playlistId: Long, trackIds: List<Long>, now: Long) {
        val base = songCount(playlistId)
        addSongs(trackIds.mapIndexed { i, tid -> PlaylistSong(playlistId, tid, base + i, now) })
    }
}
