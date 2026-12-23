package io.github.xyxio.xplayer.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 统一媒体条目：音频与视频同库。
 * id 直接使用 MediaStore 的 _ID，天然去重（uri 由 id 推导）。
 */
@Entity(
    tableName = "media_track",
    indices = [
        Index("artist"),
        Index("album"),
        Index("albumArtist"),
        Index("kind"),
        Index("parentPath"),
    ],
)
data class MediaTrack(
    @PrimaryKey val id: Long,
    /** AUDIO=1 / VIDEO=2，见 [io.github.xyxio.xplayer.domain.MediaKind] */
    val kind: Int,
    val title: String,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val durationMs: Long,
    /** 秒，MediaStore 原始值 */
    val bitrate: Int,
    val size: Long,
    val year: Int,
    val genre: String?,
    val trackNumber: Int,
    val discNumber: Int,
    val mimeType: String?,
    /** 完整路径（content 之外的直读加速） */
    val filePath: String?,
    /** 父目录路径，文件夹视图分组键 */
    val parentPath: String?,
    val displayName: String?,
    val dateModified: Long,
    /** MediaStore 入库时间 */
    val dateAdded: Long,
    /** 本地统计 */
    @ColumnInfo(defaultValue = "0") val playCount: Long = 0,
    @ColumnInfo(defaultValue = "0") val lastPlayedAt: Long = 0,
    @ColumnInfo(defaultValue = "0") val isFavorite: Boolean = false,
    /** 断点续播位置 */
    @ColumnInfo(defaultValue = "0") val lastPositionMs: Long = 0,
    /** 用户导入的私有曲库歌曲（文件存应用私有目录）；0=MediaStore 扫描，1=导入 */
    @ColumnInfo(defaultValue = "0") val uploaded: Boolean = false,
    /** 导入歌曲随附的私有 .lrc 绝对路径（歌词优先读取） */
    val lyricPath: String? = null,
    /** 导入时提取的内嵌封面图绝对路径（filesDir/covers/<id>.img），无封面为 null */
    val coverPath: String? = null,
    /** 「全部歌曲」自定义排序位置（仅上传歌曲使用，升序；未设置过为 0） */
    @ColumnInfo(defaultValue = "0") val sortOrder: Int = 0,
    /** 添加的歌曲/视频所引用的原文件 content:// URI（直接引用手机原文件，不复制；为空表示走 MediaStore/私有文件路径） */
    val contentUri: String? = null,
)
