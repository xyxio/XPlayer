package io.github.xyxio.xplayer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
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
    val libraryVm = remember { LibraryViewModel(repo, displayStore, videoDisplayStore) }
    val playerVm = remember { PlayerViewModel(context, repo) }
    val videoVm = remember { VideoPlayerViewModel(context) }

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

    if (!granted) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("需要媒体读取权限，请允许后重进")
        }
        return
    }

    if (showVideo) {
        VideoScreen(
            viewModel = videoVm,
            onBack = { showVideo = false },
            // 返回键逐级返回：最近播放页 → 播放单详情 → 视频根页（返回 false 才退出视频页）
            onBackHandled = {
                val lib = libraryVm
                when {
                    lib.showRecentVideos.value -> { lib.closeRecentVideos(); true }
                    lib.selectedVideoPlaylist.value != null -> { lib.closeVideoPlaylist(); true }
                    else -> false
                }
            },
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
