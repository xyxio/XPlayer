package io.github.xyxio.xplayer.lyric

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.DocumentsContract
import androidx.datastore.preferences.core.emptyPreferences
import io.github.xyxio.xplayer.data.db.MediaTrack
import io.github.xyxio.xplayer.data.prefs.LyricFolderStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * 本地歌词查找：优先导入时随附的私有歌词，其次歌曲同目录同名 .lrc（MediaStore 查询 + 直接文件访问双路径），
 * 兼容 APlayer 的多命名习惯（title.lrc / title-artist.lrc 等）；
 * 最后在「音乐设置 → 歌词文件夹」里用户指定的目录（含子目录，递归）中按归一化歌名匹配 .lrc / .lyr。
 */
class LyricFinder(private val context: Context) {

    private val folderStore = LyricFolderStore.get(context)

    /** 支持的歌词扩展名（内容均按 LRC 解析） */
    private val lyricExts = setOf("lrc", "lyr")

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
        // 3) 用户指定的歌词文件夹（含子目录）：按归一化歌名匹配 .lrc/.lyr
        findInConfiguredFolders(base, track.title)?.let { return@withContext it }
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

    // ---------- 歌词文件夹（音乐设置里配置，可多个，递归扫描） ----------

    /** 歌名归一化：小写、去空格/标点，便于「差一个空格/命名风格不同」也能匹配 */
    private fun normalizeName(s: String): String = s.lowercase()
        .filter { it.code in 0x4E00..0x9FFF || it.code in 0x3400..0x4DBF || it.isLetterOrDigit() }

    /**
     * 在配置的歌词文件夹里找 [base]（歌名）对应的歌词。
     * 每次查找都实时读一遍设置（文件夹数量少，缓存意义不大）；目录树授权已失效时静默跳过。
     */
    private suspend fun findInConfiguredFolders(base: String, title: String): List<LyricLine>? {
        val folders = try {
            folderStore.settings.first().folders
        } catch (_: Exception) {
            return null
        }
        if (folders.isEmpty()) return null
        val wanted = setOf(normalizeName(base), normalizeName(title)).filter { it.isNotEmpty() }
        if (wanted.isEmpty()) return null
        for (treeUriStr in folders) {
            val treeUri = runCatching { Uri.parse(treeUriStr) }.getOrNull() ?: continue
            for (bytes in collectLyricFiles(treeUri, wanted)) {
                parseOrNull(bytes)?.let { return it }
            }
        }
        return null
    }

    /**
     * 递归遍历一个歌词文件夹（SAF 目录树），返回文件名归一化后命中歌名的歌词文件内容。
     * 支持 .lrc / .lyr；忽略 app 无法读取（授权失效）的目录。
     */
    private fun collectLyricFiles(treeUri: Uri, wanted: List<String>): List<ByteArray> {
        val out = mutableListOf<ByteArray>()
        val resolver = context.contentResolver
        val visited = mutableSetOf<String>()
        fun walk(parentDocId: String): List<Pair<Uri, String>> {
            val out = mutableListOf<Pair<Uri, String>>()
            if (!visited.add(parentDocId)) return out
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            runCatching {
                resolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                    ),
                    null, null, null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val docId = c.getString(0) ?: continue
                        val name = c.getString(1) ?: continue
                        val mime = c.getString(2) ?: ""
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            out += walk(docId)
                        } else {
                            out += DocumentsContract.buildDocumentUriUsingTree(treeUri, docId) to name
                        }
                    }
                }
            }
            return out
        }
        runCatching {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            for ((uri, name) in walk(rootDocId)) {
                val stem = normalizeName(name.substringBeforeLast('.'))
                if (stem !in wanted) continue
                val ext = name.substringAfterLast('.', "").lowercase()
                if (ext !in lyricExts) continue
                runCatching {
                    resolver.openInputStream(uri)?.use { it.readBytes() }
                }.getOrNull()?.let { out += it }
            }
        }
        return out
    }
}
