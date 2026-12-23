package io.github.xyxio.xplayer.data.repo

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import io.github.xyxio.xplayer.data.db.MediaTrack
import io.github.xyxio.xplayer.data.db.MediaTrackDao
import io.github.xyxio.xplayer.domain.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class ImportResult(val imported: Int, val skipped: Int, val lyrics: Int) {
    val summary: String
        get() = buildString {
            append(if (imported > 0) "已添加 $imported 首" else "没有添加新歌曲")
            if (lyrics > 0) append("，附带歌词 $lyrics 份")
            if (skipped > 0) append("，跳过 $skipped 个")
        }
}

/**
 * 视频导入结果。
 * [addedToPlaylist] > 0 表示在播放单详情内导入并已加入该播放单（= 成功加入的视频数）。
 */
data class VideoImportResult(val imported: Int, val skipped: Int, val addedToPlaylist: Int = 0) {
    val summary: String
        get() = buildString {
            if (addedToPlaylist > 0) {
                append("已加入 $addedToPlaylist 个视频到播放单")
            } else if (imported > 0) {
                append("已添加 $imported 个视频")
                if (skipped > 0) append("，跳过 $skipped 个")
            } else {
                append("没有添加新视频")
            }
        }
}

/**
 * 私有曲库导入：把用户通过系统文件选择器选中的音频/歌词复制到应用私有目录
 * （filesDir/music、filesDir/lyrics），并读取标签写入 media_track(uploaded=1)。
 * 音频 id 取负数（-1, -2 …）避免与 MediaStore 正数 id 冲突。
 */
class MusicImporter(
    private val context: Context,
    private val resolver: ContentResolver,
    private val dao: MediaTrackDao,
) {
    private val musicDir = File(context.filesDir, "music")
    private val lyricsDir = File(context.filesDir, "lyrics")
    private val coversDir = File(context.filesDir, "covers")
    private val videosDir = File(context.filesDir, "videos")

    /** 最近一次 [importVideos] 命中的条目 id（新添加的 + 库里已存在的同名/同 URI 条目），供调用方加入播放单 */
    val importedIds = mutableListOf<Long>()
    /** 最近一次 [import] 新添加的歌曲 id，供「歌单内添加歌曲→自动加入歌单」使用 */
    val importedSongIds = mutableListOf<Long>()

    /**
     * 添加视频：直接引用系统文件选择器选中的手机原文件（不复制进应用私有目录）。
     * 入库 kind=VIDEO, uploaded=true，contentUri 存引用 URI；同 URI/同名已存在则跳过并复用条目 id。
     */
    suspend fun importVideos(uris: List<Uri>): VideoImportResult = withContext(Dispatchers.IO) {
        var imported = 0
        var skipped = 0
        var nextId = (dao.minUploadedId() ?: 0L) - 1
        importedIds.clear()
        for (uri in uris) {
            val name = displayName(uri)
            if (name.isNullOrBlank()) { skipped++; continue }
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext !in VIDEO_EXTS) { skipped++; continue }
            val uriStr = uri.toString()
            persistReadPermission(uri)
            // 同 URI 或同名视频已存在：不重复入库，但记下条目 id 供「加入播放单」复用
            val existing = dao.findByContentUri(uriStr) ?: dao.findByDisplayName(name, MediaKind.VIDEO.value)
            if (existing != null) {
                skipped++
                importedIds += existing.id
                continue
            }
            val meta = readUriMeta(uri)
            val id = nextId--
            val title = meta.title ?: name.substringBeforeLast('.').ifBlank { name }
            val duration = meta.durationMs
            val size = meta.size
            dao.insertUploaded(
                MediaTrack(
                    id = id,
                    kind = MediaKind.VIDEO.value,
                    title = title,
                    artist = null,
                    album = null,
                    albumArtist = null,
                    durationMs = duration,
                    bitrate = if (duration > 0) (size * 8 / duration).toInt() else 0,
                    size = size,
                    year = 0,
                    genre = null,
                    trackNumber = 0,
                    discNumber = 0,
                    mimeType = MIME_BY_EXT[ext] ?: "video/$ext",
                    filePath = uriStr,
                    parentPath = null,
                    displayName = name,
                    dateModified = System.currentTimeMillis() / 1000,
                    dateAdded = System.currentTimeMillis(),
                    uploaded = true,
                    contentUri = uriStr,
                )
            )
            imported++
            importedIds += id
        }
        VideoImportResult(imported, skipped)
    }

    /** 读取 content:// URI 的元数据（时长/大小/标题/标签），失败返回空值不阻断 */
    private fun readUriMeta(uri: Uri): UriMeta {
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var duration = 0L
        var bitrate = 0
        var year = 0
        var size = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c: Cursor ->
                if (c.moveToFirst()) size = c.getLong(0)
            }
        }
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(context, uri)
            title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()?.takeIf { it.isNotEmpty() }
            artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim()
                ?.takeIf { it.isNotEmpty() && it != "<unknown>" }
            album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim()
                ?.takeIf { it.isNotEmpty() && it != "<unknown>" }
            duration = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                bitrate = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                year = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)?.toIntOrNull() ?: 0
            }
        } catch (_: Exception) {
        } finally {
            runCatching { mmr.release() }
        }
        if (size < 0) {
            size = runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { it.length }.takeIf { it != null && it >= 0L }
            }.getOrNull() ?: 0L
        }
        if (bitrate <= 0 && duration > 0 && size > 0) bitrate = (size * 8 / duration).toInt()
        return UriMeta(title, artist, album, duration, bitrate, year, size)
    }

    private data class UriMeta(
        val title: String?,
        val artist: String?,
        val album: String?,
        val durationMs: Long,
        val bitrate: Int,
        val year: Int,
        val size: Long,
    )

    /**
     * 添加歌曲：直接引用系统文件选择器选中的手机原文件（不复制音频）；
     * 附带选中的 .lrc 歌词仍会复制到应用私有歌词目录（纯文本、体积小）以便关联解析。
     */
    suspend fun import(uris: List<Uri>): ImportResult = withContext(Dispatchers.IO) {
        lyricsDir.mkdirs()
        val audio = mutableListOf<Pair<Uri, String>>()
        val lyrics = mutableListOf<Pair<Uri, String>>()
        var skipped = 0
        for (uri in uris) {
            val name = displayName(uri)
            if (name.isNullOrBlank()) { skipped++; continue }
            when (name.substringAfterLast('.', "").lowercase()) {
                in AUDIO_EXTS -> audio += uri to name
                "lrc" -> lyrics += uri to name
                else -> skipped++
            }
        }

        var imported = 0
        var nextId = (dao.minUploadedId() ?: 0L) - 1
        val attachedIds = mutableSetOf<Long>()
        val newIds = mutableListOf<Long>()
        // 先把歌词（纯文本）复制进私有目录：base(小写) -> 绝对路径
        val copiedLyrics = mutableMapOf<String, String>()
        for ((uri, name) in lyrics) {
            val base = name.substringBeforeLast('.').trim()
            if (base.isEmpty()) { skipped++; continue }
            val target = File(lyricsDir, "$base.lrc")
            if (copyTo(uri, target)) copiedLyrics[base.lowercase()] = target.absolutePath else skipped++
        }
        val consumedLyrics = mutableSetOf<String>()

        for ((uri, name) in audio) {
            val base = name.substringBeforeLast('.').trim()
            val baseKey = base.lowercase()
            val uriStr = uri.toString()
            persistReadPermission(uri)
            val existing = dao.findByContentUri(uriStr) ?: dao.findUploadedByName(name)
            if (existing != null) {
                // 重复歌曲：跳过音频，但若这次选了新歌词则挂到已有条目上
                val lp = copiedLyrics[baseKey]
                if (lp != null && existing.lyricPath != lp) {
                    dao.updateLyricPath(existing.id, lp)
                    attachedIds += existing.id
                }
                consumedLyrics += baseKey
                skipped++
                continue
            }
            val id = nextId--
            val lyricPath = copiedLyrics[baseKey]
                ?: File(lyricsDir, "$base.lrc").takeIf { it.isFile }?.absolutePath
            if (lyricPath != null) consumedLyrics += baseKey
            val track = readUriTrack(uri, name, id, lyricPath)
            // 内嵌封面：用 URI 读取后缓存到 files/covers/<id>.img（小图，非媒体文件本体）
            val coverPath = extractCoverFromUri(uri, track.id)
            val trackWithCover = if (coverPath != null) track.copy(coverPath = coverPath) else track
            dao.insertUploaded(trackWithCover)
            imported++
            newIds += track.id
            if (lyricPath != null) attachedIds += track.id
        }

        // 单独添加的歌词（没和音频一起选）：按文件名匹配曲库里已有的歌
        val remaining = copiedLyrics.filterKeys { it !in consumedLyrics }
        if (remaining.isNotEmpty()) {
            for (track in dao.uploadedAll()) {
                val baseKey = track.displayName?.substringBeforeLast('.')?.trim()?.lowercase() ?: continue
                val lp = remaining[baseKey] ?: continue
                if (track.lyricPath != lp) {
                    dao.updateLyricPath(track.id, lp)
                    attachedIds += track.id
                }
            }
        }
        importedSongIds.clear()
        importedSongIds.addAll(newIds)
        ImportResult(imported = imported, skipped = skipped, lyrics = attachedIds.size)
    }

    /** 由 content URI 构建音频 MediaTrack（直接引用原文件，contentUri 存引用 URI） */
    private fun readUriTrack(uri: Uri, name: String, id: Long, lyricPath: String?): MediaTrack {
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "").lowercase()
        val meta = readUriMeta(uri)
        return MediaTrack(
            id = id,
            kind = MediaKind.AUDIO.value,
            title = meta.title ?: base,
            artist = meta.artist,
            album = meta.album,
            albumArtist = null,
            durationMs = meta.durationMs,
            bitrate = meta.bitrate,
            size = meta.size,
            year = meta.year,
            genre = null,
            trackNumber = 0,
            discNumber = 0,
            mimeType = MIME_BY_EXT[ext],
            filePath = uri.toString(),
            parentPath = null,
            displayName = name,
            dateModified = System.currentTimeMillis() / 1000,
            dateAdded = System.currentTimeMillis(),
            uploaded = true,
            lyricPath = lyricPath,
            contentUri = uri.toString(),
        )
    }

    /** 从 URI 读取内嵌封面并缓存到 files/covers/<id>.img（小图，不是媒体文件本体） */
    private fun extractCoverFromUri(uri: Uri, id: Long): String? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(context, uri)
            val bytes = mmr.embeddedPicture
            if (bytes == null || bytes.isEmpty()) return null
            coversDir.mkdirs()
            val out = File(coversDir, "$id.img")
            out.writeBytes(bytes)
            out.absolutePath
        } catch (_: Exception) {
            null
        } finally {
            runCatching { mmr.release() }
        }
    }

    /** 读取内嵌封面写入 files/covers/<id>.img；无封面返回 null */
    private fun extractCover(audio: File, id: Long): String? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(audio.absolutePath)
            val bytes = mmr.embeddedPicture ?: return null
            if (bytes.isEmpty()) return null
            coversDir.mkdirs()
            val out = File(coversDir, "$id.img")
            out.writeBytes(bytes)
            out.absolutePath
        } catch (_: Exception) {
            null
        } finally {
            runCatching { mmr.release() }
        }
    }

    /**
     * 为已导入但还没有封面缓存的歌曲补提取内嵌封面（升级后回填）。
     * 返回新提取到的数量。
     */
    suspend fun backfillCovers(): Int = withContext(Dispatchers.IO) {
        coversDir.mkdirs()
        var count = 0
        for (track in dao.uploadedAll()) {
            if (!track.coverPath.isNullOrEmpty()) continue
            val audio = track.filePath?.let { File(it) } ?: continue
            if (!audio.isFile) continue
            extractCover(audio, track.id)?.let { path ->
                dao.updateCoverPath(track.id, path)
                count++
            }
        }
        count
    }

    /**
     * 把一个本地音频文件（如裁剪产物 WAV）作为新的上传歌曲入库。
     * 标签用 [displayTitle] 兜底标题；返回新条目。
     */
    suspend fun insertFile(file: File, displayTitle: String? = null): MediaTrack = withContext(Dispatchers.IO) {
        musicDir.mkdirs()
        val id = (dao.minUploadedId() ?: 0L) - 1
        val track = readTrack(file, file.name, id, null)
        val final = if (!displayTitle.isNullOrBlank()) track.copy(title = displayTitle.trim()) else track
        dao.insertUploaded(final)
        // 顺便尝试提取内嵌封面（WAV 通常没有，失败忽略）
        extractCover(file, final.id)?.let { path ->
            val withCover = final.copy(coverPath = path)
            dao.insertUploaded(withCover)
            return@withContext withCover
        }
        final
    }

    private fun readTrack(file: File, name: String, id: Long, lyricPath: String?): MediaTrack {
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "").lowercase()
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var duration = 0L
        var bitrate = 0
        var year = 0
        var trackNo = 0
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(file.absolutePath)
            title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()
                ?.takeIf { it.isNotEmpty() }
            artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim()
                ?.takeIf { it.isNotEmpty() && it != "<unknown>" }
                ?: mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.trim()
                    ?.takeIf { it.isNotEmpty() && it != "<unknown>" }
            album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim()
                ?.takeIf { it.isNotEmpty() && it != "<unknown>" }
            duration = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                bitrate = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                year = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)?.toIntOrNull() ?: 0
            }
        } catch (_: Exception) {
            // 标签读取失败不阻断导入，用文件名兜底
        } finally {
            runCatching { mmr.release() }
        }
        if (bitrate <= 0 && duration > 0) bitrate = (file.length() * 8 / duration).toInt()
        return MediaTrack(
            id = id,
            kind = MediaKind.AUDIO.value,
            title = title ?: base,
            artist = artist,
            album = album,
            albumArtist = null,
            durationMs = duration,
            bitrate = bitrate,
            size = file.length(),
            year = year,
            genre = null,
            trackNumber = trackNo,
            discNumber = 0,
            mimeType = MIME_BY_EXT[ext],
            filePath = file.absolutePath,
            parentPath = musicDir.absolutePath,
            displayName = name,
            dateModified = file.lastModified() / 1000,
            dateAdded = System.currentTimeMillis(),
            uploaded = true,
            lyricPath = lyricPath,
        )
    }

    /**
     * 持久化 SAF 读取授权：content:// 引用条目在进程重启后仍需可读（否则播放时 openFileDescriptor 会 SecurityException）。
     * 忽略异常（非 DocumentProvider 的 URI 可能不支持 persistable 授权）。
     */
    private fun persistReadPermission(uri: Uri) {
        runCatching {
            resolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun displayName(uri: Uri): String? {
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getString(0)
                    if (!n.isNullOrBlank()) return sanitize(n)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }?.let(::sanitize)
    }

    private fun sanitize(name: String): String =
        name.replace('/', '_').replace('\\', '_').trim().trimStart('.')

    private fun copyTo(uri: Uri, target: File): Boolean = runCatching {
        val input = resolver.openInputStream(uri) ?: return false
        input.use { ins ->
            val tmp = File(target.parentFile, target.name + ".part")
            tmp.outputStream().use { out -> ins.copyTo(out) }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
        target.length() > 0
    }.getOrDefault(false)

    companion object {
        private val AUDIO_EXTS = setOf("mp3", "flac", "m4a", "aac", "wav", "ogg", "opus", "ape", "wma", "alac", "mka")
        private val VIDEO_EXTS = setOf("mp4", "mkv", "webm", "avi", "mov", "flv", "ts", "m4v", "3gp", "rmvb", "wmv", "mpg", "mpeg", "m2ts", "ogv")
        private val MIME_BY_EXT = mapOf(
            "mp3" to "audio/mpeg",
            "flac" to "audio/flac",
            "m4a" to "audio/mp4",
            "alac" to "audio/mp4",
            "aac" to "audio/aac",
            "wav" to "audio/wav",
            "ogg" to "audio/ogg",
            "opus" to "audio/ogg",
            "ape" to "audio/ape",
            "wma" to "audio/x-ms-wma",
            "mka" to "audio/x-matroska",
            "mp4" to "video/mp4",
            "mkv" to "video/x-matroska",
            "webm" to "video/webm",
            "avi" to "video/x-msvideo",
            "mov" to "video/quicktime",
            "flv" to "video/x-flv",
            "ts" to "video/mp2t",
            "m4v" to "video/mp4",
            "3gp" to "video/3gpp",
            "wmv" to "video/x-ms-wmv",
            "mpg" to "video/mpeg",
            "mpeg" to "video/mpeg",
            "rmvb" to "video/x-pn-realvideo",
            "ogv" to "video/ogg",
        )
    }
}
