package io.github.xyxio.xplayer.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import java.text.Collator
import java.util.Locale

data class PlaylistWithCount(val id: Long, val name: String, val count: Int)

/** 仅用于追加排序时取曲目名称的轻量投影 */
data class TrackIdTitle(val id: Long, val title: String)

@Dao
interface PlaylistDao {

    @Query("SELECT * FROM playlist WHERE type = :type ORDER BY position ASC, createdAt DESC")
    fun observeAll(type: Int = PlaylistType.SONG): Flow<List<Playlist>>

    /** 按类型统计曲目数的播放单列表（视频播放单同样复用 playlist_song） */
    @Query(
        """
        SELECT p.id AS id, p.name AS name, COUNT(ps.trackId) AS count
        FROM playlist p LEFT JOIN playlist_song ps ON ps.playlistId = p.id
        WHERE p.type = :type
        GROUP BY p.id ORDER BY p.position ASC, p.createdAt DESC
        """
    )
    fun observeWithCount(type: Int = PlaylistType.SONG): Flow<List<PlaylistWithCount>>

    /** 拖拽重排后写回新顺序（按传入 id 顺序写入 position=0..n-1） */
    @Transaction
    suspend fun reorder(ids: List<Long>) {
        ids.forEachIndexed { i, id -> updatePosition(id, i) }
    }

    @Query("UPDATE playlist SET position = :position WHERE id = :id")
    suspend fun updatePosition(id: Long, position: Int)

    @Query("SELECT IFNULL(MAX(position), -1) FROM playlist WHERE type = :type")
    suspend fun maxPosition(type: Int): Int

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

    /** 当前已在歌单/播放单内的曲目 id（用于判断「新加入」数量） */
    @Query("SELECT trackId FROM playlist_song WHERE playlistId = :playlistId")
    suspend fun trackIds(playlistId: Long): List<Long>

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

    /** 批量移出歌单/播放单（多选后一次移除多个条目） */
    @Query("DELETE FROM playlist_song WHERE playlistId = :playlistId AND trackId IN (:trackIds)")
    suspend fun removeSongs(playlistId: Long, trackIds: List<Long>)

    @Query("DELETE FROM playlist_song WHERE trackId = :trackId")
    suspend fun removeTrackEverywhere(trackId: Long)

    /** 追加到歌单尾部（position = 现有最大 +1） */
    @Transaction
    suspend fun append(playlistId: Long, trackIds: List<Long>, now: Long) {
        if (trackIds.isEmpty()) return
        // 起始位置取「现有最大 position + 1」（而不是行数）：中途移出过条目后 position 会有空洞，
        // 用行数做起点可能与已有条目的 position 撞车，导致新追加的条目排到中间。
        val base = maxSongPosition(playlistId) + 1
        // 新追加的条目默认按名称排序（按界面显示的名称 title，中文按拼音；重名时保持传入顺序）。
        val titles = idTitles(trackIds).associate { it.id to it.title }
        val collator = Collator.getInstance(Locale.CHINA)
        val sorted = trackIds.withIndex().sortedWith(Comparator { a, b ->
            val c = collator.compare(titles[a.value].orEmpty(), titles[b.value].orEmpty())
            if (c != 0) c else a.index.compareTo(b.index)
        }).map { it.value }
        addSongs(sorted.mapIndexed { i, tid -> PlaylistSong(playlistId, tid, base + i, now) })
    }

    @Query("SELECT IFNULL(MAX(position), -1) FROM playlist_song WHERE playlistId = :playlistId")
    suspend fun maxSongPosition(playlistId: Long): Int

    @Query("SELECT id, title FROM media_track WHERE id IN (:ids)")
    suspend fun idTitles(ids: List<Long>): List<TrackIdTitle>

    /** 清理已不存在的曲目关联（扫描同步后调用） */
    @Query("DELETE FROM playlist_song WHERE trackId NOT IN (SELECT id FROM media_track)")
    suspend fun pruneMissing()

    /** 视频被删除后重新入库（MediaStore 给了新 id）：把播放单里对旧 id 的引用迁到新 id */
    @Query("UPDATE OR REPLACE playlist_song SET trackId = :newId WHERE trackId = :oldId")
    suspend fun remapTrackId(oldId: Long, newId: Long)

    /** 歌单/播放单内歌曲拖拽重排：按传入 trackId 顺序写回 position=0..n-1 */
    @Transaction
    suspend fun reorderSongs(playlistId: Long, trackIds: List<Long>) {
        trackIds.forEachIndexed { i, tid -> updateSongPosition(playlistId, tid, i) }
    }

    @Query("UPDATE playlist_song SET position = :position WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun updateSongPosition(playlistId: Long, trackId: Long, position: Int)
}
