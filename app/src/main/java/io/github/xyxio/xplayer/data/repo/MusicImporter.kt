package io.github.xyxio.xplayer.data.repo

import android.content.ContentResolver
import android.content.Context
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
            append(if (imported > 0) "已导入 $imported 首" else "没有导入新歌曲")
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
                append("已导入 $imported 个视频")
                if (skipped > 0) append("，跳过 $skipped 个")
            } else {
                append("没有导入新视频")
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

    /**
     * 导入视频：把系统文件选择器选中的视频复制进私有目录 filesDir/videos 并入库
     * （kind=2 VIDEO, uploaded=true），返回导入/跳过数量。
     */
    suspend fun importVideos(uris: List<Uri>): VideoImportResult = withContext(Dispatchers.IO) {
        videosDir.mkdirs()
        var imported = 0
        var skipped = 0
        var nextId = (dao.minUploadedId() ?: 0L) - 1
        importedIds.clear()
        for (uri in uris) {
            val name = displayName(uri)
            if (name.isNullOrBlank()) { skipped++; continue }
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext !in VIDEO_EXTS) { skipped++; continue }
            // 同名视频已存在（无论扫描来的还是之前导入的）：不重复入库，但记下条目 id，
            // 供「导入并加入播放单」场景复用已有条目（避免列表里出现重复条目）
            dao.findByDisplayName(name, MediaKind.VIDEO.value)?.let { existing ->
                skipped++
                importedIds += existing.id
                continue
            }
            val target = File(videosDir, name)
            if (!copyTo(uri, target)) { skipped++; continue }
            val id = nextId--
            var duration = 0L
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(target.absolutePath)
                duration = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } catch (_: Exception) {
            } finally {
                runCatching { mmr.release() }
            }
            val title = mmrTitle(target) ?: name.substringBeforeLast('.').ifBlank { name }
            dao.insertUploaded(
                MediaTrack(
                    id = id,
                    kind = MediaKind.VIDEO.value,
                    title = title,
                    artist = null,
                    album = null,
                    albumArtist = null,
                    durationMs = duration,
                    bitrate = if (duration > 0) (target.length() * 8 / duration).toInt() else 0,
                    size = target.length(),
                    year = 0,
                    genre = null,
                    trackNumber = 0,
                    discNumber = 0,
                    mimeType = MIME_BY_EXT[ext] ?: "video/$ext",
                    filePath = target.absolutePath,
                    parentPath = videosDir.absolutePath,
                    displayName = name,
                    dateModified = target.lastModified() / 1000,
                    dateAdded = System.currentTimeMillis(),
                    uploaded = true,
                )
            )
            imported++
            importedIds += id
        }
        VideoImportResult(imported, skipped)
    }

    /** 上一次 importVideos 新入库的条目 id（供调用方加入播放单） */
    val importedIds = mutableListOf<Long>()

    /** 读视频容器的标题元数据（没有就返回 null） */
    private fun mmrTitle(file: File): String? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(file.absolutePath)
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) { null } finally { runCatching { mmr.release() } }
    }

    suspend fun import(uris: List<Uri>): ImportResult = withContext(Dispatchers.IO) {
        musicDir.mkdirs()
        lyricsDir.mkdirs()
        coversDir.mkdirs()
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
        // 先把歌词复制进私有目录：base(小写) -> 绝对路径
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
            val existing = dao.findUploadedByName(name)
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
            val target = File(musicDir, name)
            if (!copyTo(uri, target)) { skipped++; continue }
            val lyricPath = copiedLyrics[baseKey]
                ?: File(lyricsDir, "$base.lrc").takeIf { it.isFile }?.absolutePath
            if (lyricPath != null) consumedLyrics += baseKey
            val track = readTrack(target, name, nextId--, lyricPath)
            val coverPath = extractCover(target, track.id)
            val trackWithCover = if (coverPath != null) track.copy(coverPath = coverPath) else track
            dao.insertUploaded(trackWithCover)
            imported++
            if (lyricPath != null) attachedIds += track.id
        }

        // 单独导入的歌词（没和音频一起选）：按文件名匹配曲库里已有的歌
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
        ImportResult(imported = imported, skipped = skipped, lyrics = attachedIds.size)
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
