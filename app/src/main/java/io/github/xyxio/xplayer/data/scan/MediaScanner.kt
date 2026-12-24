package io.github.xyxio.xplayer.data.scan

import android.content.ContentResolver
import android.content.ContentUris
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import io.github.xyxio.xplayer.data.db.MediaTrack
import io.github.xyxio.xplayer.domain.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * 扫描 MediaStore 音频/视频到统一模型。
 * 只读查询，无需存储权限（Android 10+ 分区存储下 READ_MEDIA_* 即可，见 Manifest）。
 */
class MediaScanner(private val resolver: ContentResolver) {

    suspend fun scanAll(): List<MediaTrack> =
        scanAudio() + scanVideo()

    /** 仅扫描视频（音乐改为用户主动上传的私有曲库） */
    suspend fun scanVideoOnly(): List<MediaTrack> = scanVideo()

    private suspend fun scanAudio(): List<MediaTrack> = withContext(Dispatchers.IO) {
        val cols = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.BITRATE,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.GENRE,
            MediaStore.Audio.Media.GENRE_ID,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.IS_MUSIC,
        )
        // DISC_NUMBER 是 API 29+ 列
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            cols += MediaStore.Audio.Media.DISC_NUMBER
        }
        val result = mutableListOf<MediaTrack>()
        val projection = cols.toTypedArray()
        resolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            "${MediaStore.Audio.Media.TITLE} ASC",
        )?.use { c ->
            val idx = cols.withIndex().associate { (i, k) -> k to i }
            fun str(name: String): String? =
                idx[name]?.let { c.getColumnIndexOrThrow(name).takeIf { p -> p >= 0 } }
                    ?.let { if (c.isNull(it)) null else c.getString(it) }

            while (c.moveToNext()) {
                coroutineContext.ensureActive()
                // 过滤铃声/通知音：IS_MUSIC 优先，缺失时按 APlayer 惯例用路径启发
                val isMusic = idx[MediaStore.Audio.Media.IS_MUSIC]
                    ?.let { if (it >= 0) c.getInt(it) else 1 } ?: 1
                val path = str(MediaStore.Audio.Media.DATA)
                if (isMusic != 1 && !looksLikeMusicPath(path)) continue

                val id = c.getLong(idx[MediaStore.Audio.Media._ID]!!)
                result += MediaTrack(
                    id = id,
                    kind = MediaKind.AUDIO.value,
                    title = str(MediaStore.Audio.Media.TITLE) ?: File(path ?: "").nameWithoutExtension,
                    artist = str(MediaStore.Audio.Media.ARTIST)?.takeIf { it != "<unknown>" },
                    album = str(MediaStore.Audio.Media.ALBUM)?.takeIf { it != "<unknown>" },
                    albumArtist = null, // MediaStore 无此列，M4 用标签库补
                    durationMs = c.getLong(idx[MediaStore.Audio.Media.DURATION]!!),
                    bitrate = c.getInt(idx[MediaStore.Audio.Media.BITRATE]!!),
                    size = c.getLong(idx[MediaStore.Audio.Media.SIZE]!!),
                    year = c.getInt(idx[MediaStore.Audio.Media.YEAR]!!),
                    genre = str(MediaStore.Audio.Media.GENRE),
                    trackNumber = c.getInt(idx[MediaStore.Audio.Media.TRACK]!!) % 1000,
                    discNumber = c.getIntOrNull(idx[MediaStore.Audio.Media.DISC_NUMBER]),
                    mimeType = str(MediaStore.Audio.Media.MIME_TYPE),
                    filePath = path,
                    parentPath = path?.let { File(it).parent },
                    displayName = File(path ?: "").name.ifEmpty { null },
                    dateModified = c.getLong(idx[MediaStore.Audio.Media.DATE_MODIFIED]!!),
                    dateAdded = c.getLong(idx[MediaStore.Audio.Media.DATE_ADDED]!!),
                )
            }
        }
        result
    }

    private suspend fun scanVideo(): List<MediaTrack> = withContext(Dispatchers.IO) {
        val cols = listOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.BITRATE,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.DATE_ADDED,
        )
        val result = mutableListOf<MediaTrack>()
        resolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            cols.toTypedArray(),
            null,
            null,
            "${MediaStore.Video.Media.TITLE} ASC",
        )?.use { c ->
            val idx = cols.withIndex().associate { (i, k) -> k to i }
            fun str(name: String): String? = idx[name]?.let {
                if (it >= 0 && !c.isNull(it)) c.getString(it) else null
            }
            while (c.moveToNext()) {
                coroutineContext.ensureActive()
                val id = c.getLong(idx[MediaStore.Video.Media._ID]!!)
                val path = str(MediaStore.Video.Media.DATA)
                // 视频标题一律取实际文件名（去扩展名）：MediaStore 的 TITLE 可能来自视频内嵌 title 标签，
                // 与真实文件名不一致（课程/下载视频常见带平台编号等），用户认的是文件名。
                val fileName = File(path ?: "").name
                val fileTitle = fileName.substringBeforeLast('.').ifBlank { fileName }
                result += MediaTrack(
                    id = id,
                    kind = MediaKind.VIDEO.value,
                    title = fileTitle.ifBlank { str(MediaStore.Video.Media.TITLE) ?: "" },
                    artist = null,
                    album = null,
                    albumArtist = null,
                    durationMs = c.getLong(idx[MediaStore.Video.Media.DURATION]!!),
                    bitrate = c.getInt(idx[MediaStore.Video.Media.BITRATE]!!),
                    size = c.getLong(idx[MediaStore.Video.Media.SIZE]!!),
                    year = 0,
                    genre = null,
                    trackNumber = 0,
                    discNumber = 0,
                    mimeType = str(MediaStore.Video.Media.MIME_TYPE),
                    filePath = path,
                    parentPath = path?.let { File(it).parent },
                    displayName = fileName.ifEmpty { null },
                    dateModified = c.getLong(idx[MediaStore.Video.Media.DATE_MODIFIED]!!),
                    dateAdded = c.getLong(idx[MediaStore.Video.Media.DATE_ADDED]!!),
                )
            }
        }
        result
    }

    private fun android.database.Cursor.getIntOrNull(index: Int?): Int =
        index?.let { if (it >= 0) getInt(it) else 0 } ?: 0

    private fun looksLikeMusicPath(path: String?): Boolean {
        if (path == null) return false
        val p = path.lowercase()
        return !p.contains("/alarms/") && !p.contains("/notifications/") &&
            !p.contains("/ringtones/") && !p.contains("/audiobooks/")
    }

    companion object {
        fun audioUri(id: Long): Uri =
            ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

        fun videoUri(id: Long): Uri =
            ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)

        fun albumArtUri(albumId: Long): Uri? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Uri.parse("content://media/external/audio/albumart/$albumId")
            } else {
                null
            }
    }
}
