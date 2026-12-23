package io.github.xyxio.xplayer.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 用户歌单/视频播放单。
 * [type]：0=歌曲歌单（音乐 Tab「歌单」），1=视频播放单（视频 Tab）。
 */
@Entity(tableName = "playlist")
data class Playlist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(defaultValue = "0") val createdAt: Long = 0,
    @ColumnInfo(defaultValue = "0") val type: Int = 0,
    /** 自定义排序位置（同 type 内升序；拖拽调整后重排） */
    @ColumnInfo(defaultValue = "0") val position: Int = 0,
)

/** 播放单类型常量 */
object PlaylistType {
    const val SONG = 0
    const val VIDEO = 1
}

/** 歌单 <-> 曲目 关联（trackId 引用 media_track.id，含负数 id 的上传歌曲） */
@Entity(
    tableName = "playlist_song",
    primaryKeys = ["playlistId", "trackId"],
    foreignKeys = [
        ForeignKey(
            entity = Playlist::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("playlistId"), Index("trackId")],
)
data class PlaylistSong(
    val playlistId: Long,
    val trackId: Long,
    /** 在歌单内的顺序 */
    val position: Int,
    val addedAt: Long = 0,
)
