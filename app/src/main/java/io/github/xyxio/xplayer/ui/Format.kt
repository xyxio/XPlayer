package io.github.xyxio.xplayer.ui

import java.util.Locale

/** 毫秒 -> "3:45" 或 "1:02:03" */
fun formatDuration(ms: Long): String {
    if (ms <= 0) return "0:00"
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

/** 音频/视频格式短标签：优先 mimeType，其次文件扩展名；未知返回 null */
fun formatLabel(mimeType: String?, filePath: String?): String? {
    val byMime = when (mimeType?.lowercase()) {
        "audio/mpeg", "audio/mp3" -> "MP3"
        "audio/flac", "audio/x-flac" -> "FLAC"
        "audio/mp4", "audio/x-m4a", "audio/m4a", "audio/alac" -> "M4A"
        "audio/aac", "audio/x-aac" -> "AAC"
        "audio/wav", "audio/x-wav", "audio/wave" -> "WAV"
        "audio/ogg", "application/ogg" -> "OGG"
        "audio/opus" -> "OPUS"
        "audio/ape", "audio/x-ape" -> "APE"
        "audio/x-ms-wma" -> "WMA"
        "audio/x-matroska" -> "MKA"
        "video/mp4" -> "MP4"
        "video/x-matroska" -> "MKV"
        "video/webm" -> "WEBM"
        "video/3gpp" -> "3GP"
        "video/x-msvideo" -> "AVI"
        "video/quicktime" -> "MOV"
        "video/x-flv" -> "FLV"
        "video/mp2t" -> "TS"
        else -> null
    }
    if (byMime != null) return byMime
    val ext = filePath?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.isNotEmpty() && it.length <= 5 }
    return ext?.uppercase(Locale.US)
}
