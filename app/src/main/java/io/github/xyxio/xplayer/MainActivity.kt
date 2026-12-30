package io.github.xyxio.xplayer

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import io.github.xyxio.xplayer.data.db.MediaTrack
import io.github.xyxio.xplayer.data.repo.MediaRepository
import io.github.xyxio.xplayer.data.prefs.SongDisplayStore
import io.github.xyxio.xplayer.domain.MediaKind
import io.github.xyxio.xplayer.playback.PlayerViewModel
import io.github.xyxio.xplayer.ui.library.LibraryScreen
import io.github.xyxio.xplayer.ui.library.LibraryViewModel
import io.github.xyxio.xplayer.ui.player.PlayerScreen
import io.github.xyxio.xplayer.ui.theme.XPlayerTheme
import io.github.xyxio.xplayer.video.VideoPlayerViewModel
import io.github.xyxio.xplayer.video.VideoScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            XPlayerTheme {
                androidx.compose.material3.Surface(modifier = Modifier.fillMaxSize()) {
                    XPlayerApp()
                }
            }
        }
    }
}

private fun requiredPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 33 -> arrayOf(
        Manifest.permission.READ_MEDIA_AUDIO,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.POST_NOTIFICATIONS,
    )
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

@Composable
fun XPlayerApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val repo = remember { MediaRepository.get(context) }
    val displayStore = remember { SongDisplayStore.get(context) }
    val videoDisplayStore = remember { io.github.xyxio.xplayer.data.prefs.VideoDisplayStore.get(context) }
    val lyricFolderStore = remember { io.github.xyxio.xplayer.data.prefs.LyricFolderStore.get(context) }
    val libraryVm = remember { LibraryViewModel(repo, displayStore, videoDisplayStore, lyricFolderStore) }
    val playerVm = remember { PlayerViewModel(context, repo) }
    // M64：传入 repo，用于保存/读取视频播放位置（最近播放进度 + 再次打开续播）
    val videoVm = remember { VideoPlayerViewModel(context, repo) }

    var granted by remember {
        mutableStateOf(
            requiredPermissions().all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = requiredPermissions().all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
    }
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(requiredPermissions())
    }
    LaunchedEffect(granted) {
        if (granted) repo.scan()
    }

    var showPlayer by remember { mutableStateOf(false) }
    var showVideo by remember { mutableStateOf(false) }

    // M66：外部文件「打开方式」/ 系统默认音乐·视频播放器 —— 收到 VIEW intent（带 data URI）时自动播放该文件。
    // 冷启动与已在运行时（singleTask 重入带新 intent）都生效：轻量轮询宿主 Activity 的 intent，data 变化即处理。
    var externalLastData by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            val it = findHostActivity(context)?.intent
            if (it != null && ("" + it.action) == "android.intent.action.VIEW") {
                val dataStr = ("" + it.data).takeIf { it != null && it.isNotBlank() && it != "null" }
                if (dataStr != null && dataStr != externalLastData) {
                    externalLastData = dataStr
                    val mime = ("" + it.type).takeIf { it != null && it != "null" && it.isNotBlank() } ?: ""
                    val isAudio = externalIsAudio(mime, dataStr)
                    // 若是 MediaStore 的 content://media/external/(video|audio)/media/<id>，查库取真实标题与时长
                    val storeId = externalMediaStoreId(dataStr)
                    val dbTrack = runCatching { if (storeId != null) repo.track(storeId) else null }.getOrNull()
                    val title = dbTrack?.title?.takeIf { it.isNotBlank() } ?: externalFileTitle(dataStr)
                    // 临时外部文件曲目（负数临时 id，不写库）：contentUri = 系统传入的 data URI，播放器直接用它播放
                    val track = MediaTrack(
                        id = EXTERNAL_TRACK_ID,
                        kind = if (isAudio) MediaKind.AUDIO.value else MediaKind.VIDEO.value,
                        title = title,
                        artist = dbTrack?.artist?.takeIf { it.isNotBlank() },
                        album = null, albumArtist = null,
                        durationMs = dbTrack?.durationMs ?: 0,
                        bitrate = 0, size = 0, year = 0, genre = null,
                        trackNumber = 0, discNumber = 0,
                        mimeType = mime.takeIf { it.isNotBlank() },
                        filePath = null, parentPath = null, displayName = title,
                        dateModified = 0, dateAdded = 0,
                        contentUri = dataStr,
                    )
                    Log.d("XPlayerM66", "external play: audio=${isAudio} mime=${mime} title=${title} data=${dataStr}")
                    if (isAudio) {
                        // 音频：直接开始播放（底部迷你条显示，进入音乐播放页可看歌词/进度）
                        playerVm.playQueue(listOf(track), 0)
                    } else {
                        // 视频：打开视频播放页直接播放
                        videoVm.play(listOf(track), 0)
                        showVideo = true
                    }
                }
            }
            kotlinx.coroutines.delay(700)
        }
    }

    if (!granted) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("需要媒体读取权限，请允许后重进")
        }
        return
    }

    if (showVideo) {
        VideoScreen(
            viewModel = videoVm,
            // 顶栏返回箭头 / 系统导航返回键：退出播放页，回到打开视频前所在的页面。
            // 媒体库的 selectedVideoPlaylist / showRecentVideos 状态在播放期间保持不变，
            // 所以关闭播放页后会自然回到「播放单详情」或「最近播放（历史记录）」列表。
            onBack = { showVideo = false },
        )
    } else if (showPlayer) {
        PlayerScreen(viewModel = playerVm, onBack = { showPlayer = false })
    } else {
        LibraryScreen(
            viewModel = libraryVm,
            // 迷你播放条：点歌曲先在底部横幅播放，不进详情页；详情页通过点横幅/下滑横幅/再点正在播放的歌曲进入
            playerVm = playerVm,
            onOpenPlayer = { showPlayer = true },
            onPlay = { tracks, index ->
                if (tracks.getOrNull(index)?.kind == MediaKind.VIDEO.value) {
                    // 记录最近播放（驱动「最近播放」列表）
                    tracks.getOrNull(index)?.let { libraryVm.markVideoPlayed(it.id) }
                    videoVm.play(tracks, index)
                    showVideo = true
                } else {
                    // 音频：仅在底部迷你横幅开始播放，不进入歌曲详情页
                    playerVm.playQueue(tracks, index)
                }
            },
        )
    }
}

/** M66：从 Context 链里找到宿主 Activity（用于读取启动 intent） */
private fun findHostActivity(context: Context): Activity? {
    var ctx: Context = context
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/** M66：外部打开文件的临时曲目 id（负数，不写库） */
private const val EXTERNAL_TRACK_ID = -900001L

/** M66：外部 data URI 若是 MediaStore 的 content://media/external/(video|audio)/media/<id>，返回其数字 id */
private fun externalMediaStoreId(data: String): Long? {
    if (!data.startsWith("content://media/external/")) return null
    val last = data.substringBeforeLast('?', data).substringAfterLast('/', "")
    return last.toLongOrNull()
}

/** M66：按 mimeType（audio 或 video 前缀）或扩展名判断外部文件是不是音频 */
private fun externalIsAudio(mime: String, data: String): Boolean {
    val m = mime.lowercase()
    if (m.startsWith("audio/")) return true
    if (m.startsWith("video/")) return false
    return externalFileExt(data) in listOf("mp3", "wav", "flac", "aac", "ogg", "m4a", "opos", "wma", "amr", "mka", "3gp", "mp2", "mid")
}

/** M66：外部文件 data URI 的扩展名（小写、去查询串） */
private fun externalFileExt(data: String): String {
    val path = data.substringBeforeLast('?', data)
    return path.lowercase().substringAfterLast('.', "")
}

/** M66：外部文件显示标题 = 文件名去扩展名（URI 解码） */
private fun externalFileTitle(data: String): String {
    val path = data.substringBeforeLast('?', data)
    val raw = path.substringAfterLast('/', "")
    val decoded = runCatching { Uri.decode(raw) }.getOrNull() ?: raw
    val name = decoded.ifBlank { "外部文件" }
    return name.substringBeforeLast('.').ifBlank { name }
}
