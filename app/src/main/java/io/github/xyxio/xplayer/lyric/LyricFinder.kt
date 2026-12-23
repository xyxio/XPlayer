package io.github.xyxio.xplayer.lyric

import android.content.Context
import android.provider.MediaStore
import io.github.xyxio.xplayer.data.db.MediaTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 本地歌词查找：优先同名 .lrc（MediaStore 查询 + 直接文件访问双路径），
 * 兼容 APlayer 的多命名习惯（title.lrc / title-artist.lrc 等）。
 */
class LyricFinder(private val context: Context) {

    suspend fun findLyrics(track: MediaTrack): List<LyricLine>? = withContext(Dispatchers.IO) {
        // 0) 导入歌曲随附的私有歌词（优先）
        track.lyricPath?.let { lp ->
            val f = File(lp)
            if (f.isFile && f.canRead()) {
                parseOrNull(runCatching { f.readBytes() }.getOrNull() ?: ByteArray(0))
                    ?.let { return@withContext it }
            }
        }
        val dirPath = track.parentPath ?: ""
        // 同名匹配基准：优先 displayName（引用原文件的条目 filePath 是 content:// URI），
        // 其次取歌曲文件名去扩展名（此前误取了目录名，导致同目录 lrc 永远匹配不上）
        val base = track.displayName?.substringBeforeLast('.')?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: track.filePath?.substringAfterLast('/')
                ?.substringBeforeLast('.')?.trim()
                ?.takeIf { it.isNotEmpty() } ?: track.title
        val candidates = listOf(
            "$base.lrc",
            "${track.title}.lrc",
            "${track.title}-${track.artist}.lrc",
            "${track.artist}-${track.title}.lrc",
        ).distinct()

        // 1) 同目录直接读（有 READ_MEDIA_* 时对 Music 目录通常可行）
        for (name in candidates) {
            if (dirPath.isNotEmpty()) {
                val f = File(dirPath, name)
                if (f.isFile && f.canRead()) {
                    parseOrNull(f.readBytes())?.let { return@withContext it }
                }
            }
        }
        // 2) MediaStore 全局查 DISPLAY_NAME
        for (name in candidates) {
            queryByName(name)?.let { return@withContext it }
        }
        null
    }

    private fun parseOrNull(bytes: ByteArray): List<LyricLine>? = runCatching {
        LrcParser.mergeTranslations(LrcParser.parse(bytes), true).sortedBy { it.time }
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    private fun queryByName(displayName: String): List<LyricLine>? {
        val uri = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(MediaStore.Files.FileColumns._ID)
        context.contentResolver.query(
            uri, projection,
            "${MediaStore.Files.FileColumns.DISPLAY_NAME} = ?",
            arrayOf(displayName), null,
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            while (c.moveToNext()) {
                val fileUri = android.content.ContentUris.withAppendedId(uri, c.getLong(idCol))
                val bytes = runCatching {
                    context.contentResolver.openInputStream(fileUri)?.use { it.readBytes() }
                }.getOrNull() ?: continue
                parseOrNull(bytes)?.let { return it }
            }
        }
        return null
    }
}
