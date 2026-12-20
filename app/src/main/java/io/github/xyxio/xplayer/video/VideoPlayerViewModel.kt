package io.github.xyxio.xplayer.video

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.Surface
import io.github.xyxio.xplayer.data.db.MediaTrack
import io.github.xyxio.xplayer.data.scan.MediaScanner
import `is`.xyz.mpv.MPV
import `is`.xyz.mpv.Utils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class VideoUiState(
    val hasMedia: Boolean = false,
    val isPlaying: Boolean = false,
    val title: String = "",
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val volume: Double = 100.0,
    val speed: Double = 1.0,
    val index: Int = 0,
    val count: Int = 0,
)

/**
 * libmpv 视频播放管理。参考 mpvKt（Apache-2.0）MediaPlaybackService 精简：
 * Surface 生命周期 attach/resize/detach + content:// 转 fd:// + 属性轮询。
 */
class VideoPlayerViewModel(private val appContext: Context) {

    private var mpv: MPV? = null
    private var hasSurface = false
    private var pendingPath: String? = null
    private var voInUse = "gpu"
    private var savedVid: String? = null
    private val openFds = mutableListOf<Int>()

    private var queue: List<MediaTrack> = emptyList()
    private var index = 0

    private val _state = MutableStateFlow(VideoUiState())
    val state: StateFlow<VideoUiState> = _state.asStateFlow()

    private var pollJob: Job? = null

    private fun ensureMpv(): MPV {
        mpv?.let { return it }
        Utils.copyAssets(appContext)
        val m = MPV(appContext)
        m.setConfigDir(appContext.filesDir.path)
        m.setCacheDir(appContext.cacheDir.path)
        m.setOptionString("vo", voInUse)
        m.setOptionString("profile", "fast")
        m.setOptionString("msg-level", "all=warn")
        // MuMu 虚拟 GPU 上 mediacodec 硬解+GL 渲染报 INVALID_OPERATION，先用软解；
        // 真机可改 auto-safe（后续做成设置项）
        m.setOptionString("hwdec", "no")
        m.setPropertyBoolean("keep-open", true)
        m.setPropertyBoolean("input-default-bindings", true)
        // 移动端限制缓存
        m.setOptionString("demuxer-max-bytes", "64M")
        m.setOptionString("demuxer-max-back-bytes", "32M")
        // 无 Surface 时不建窗口
        m.setOptionString("force-window", "no")
        mpv = m
        return m
    }

    fun play(tracks: List<MediaTrack>, startIndex: Int) {
        if (tracks.isEmpty()) return
        queue = tracks
        index = startIndex.coerceIn(0, tracks.lastIndex)
        loadCurrent()
        startPolling()
    }

    private fun loadCurrent() {
        val track = queue.getOrNull(index) ?: return
        val m = ensureMpv()
        val uri = MediaScanner.videoUri(track.id)
        val path = uriToMpvPath(uri)
        _state.value = _state.value.copy(
            hasMedia = true, title = track.title, index = index, count = queue.size,
        )
        if (hasSurface) {
            m.command("loadfile", path)
            m.setPropertyBoolean("pause", false)
        } else {
            pendingPath = path
        }
    }

    /** content:// → fd://N（mpvKt 同款；先尝试解析真实路径） */
    private fun uriToMpvPath(uri: Uri): String {
        appContext.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            val fd = pfd.detachFd()
            val real = Utils.findRealPath(fd)
            if (real != null) {
                ParcelFileDescriptor.adoptFd(fd).close()
                return real
            }
            openFds.add(fd)
            return "fd://$fd"
        }
        return uri.toString()
    }

    // ---------- Surface ----------
    fun attachSurface(surface: Surface) {
        hasSurface = true
        val m = ensureMpv()
        m.attachSurface(surface)
        m.setOptionString("force-window", "yes")
        m.setPropertyString("vo", voInUse)
        savedVid?.let { m.setPropertyString("vid", it) }
        savedVid = null
        pendingPath?.let {
            m.command("loadfile", it)
            m.setPropertyBoolean("pause", false)
            pendingPath = null
        }
    }

    fun resizeSurface(width: Int, height: Int) {
        mpv?.setPropertyString("android-surface-size", "${width}x$height")
    }

    fun detachSurface() {
        val m = mpv ?: return
        savedVid = m.getPropertyString("vid")
        m.setPropertyString("vid", "no")
        hasSurface = false
        m.setPropertyString("vo", "null")
        m.setOptionString("force-window", "no")
        m.detachSurface()
    }

    // ---------- 控制 ----------
    fun togglePause() {
        mpv?.command("cycle", "pause")
    }

    fun seekBy(seconds: Double) {
        mpv?.command("seek", seconds.toString(), "relative+exact")
    }

    fun seekToFraction(fraction: Float) {
        val dur = _state.value.durationMs
        if (dur <= 0) return
        mpv?.command("seek", (dur * fraction / 1000.0).toString(), "absolute+exact")
    }

    fun setSpeed(value: Double) {
        mpv?.setPropertyDouble("speed", value.coerceIn(0.1, 4.0))
        _state.value = _state.value.copy(speed = value)
    }

    fun setVolume(value: Double) {
        mpv?.setPropertyDouble("volume", value.coerceIn(0.0, 130.0))
        _state.value = _state.value.copy(volume = value)
    }

    fun adjustVolume(delta: Double) {
        val m = mpv ?: return
        val v = ((m.getPropertyDouble("volume") ?: 100.0) + delta).coerceIn(0.0, 130.0)
        m.setPropertyDouble("volume", v)
        _state.value = _state.value.copy(volume = v)
    }

    fun next() {
        if (queue.isEmpty()) return
        index = (index + 1).coerceAtMost(queue.lastIndex)
        loadCurrent()
    }

    fun prev() {
        if (queue.isEmpty()) return
        if (_state.value.positionMs > 5000) { seekToFraction(0f); return }
        index = (index - 1).coerceAtLeast(0)
        loadCurrent()
    }

    // ---------- 状态轮询 ----------
    private fun startPolling() {
        pollJob?.cancel()
        var eofHandledFor = -1
        pollJob = CoroutineScope(Dispatchers.Default).launch {
            while (isActive) {
                val m = mpv ?: run { delay(300); continue }
                val pos = ((m.getPropertyDouble("time-pos") ?: 0.0) * 1000).toLong()
                val dur = ((m.getPropertyDouble("duration") ?: 0.0) * 1000).toLong()
                val pause = m.getPropertyBoolean("pause") ?: true
                val eof = m.getPropertyBoolean("eof-reached") ?: false
                _state.value = _state.value.copy(
                    isPlaying = !pause && !eof,
                    positionMs = if (pos > 0) pos else _state.value.positionMs,
                    durationMs = if (dur > 0) dur else _state.value.durationMs,
                )
                // 播完自动下一首
                if (eof && index != eofHandledFor && index < queue.lastIndex) {
                    eofHandledFor = index
                    Log.d(TAG, "eof -> next")
                    index++
                    loadCurrent()
                }
                delay(500)
            }
        }
    }

    fun release() {
        pollJob?.cancel()
        pollJob = null
        detachSurfaceQuiet()
        mpv?.close()
        mpv = null
        openFds.forEach { runCatching { ParcelFileDescriptor.adoptFd(it).close() } }
        openFds.clear()
        _state.value = VideoUiState()
    }

    private fun detachSurfaceQuiet() {
        runCatching { if (hasSurface) detachSurface() }
    }

    companion object { private const val TAG = "VideoPlayerVM" }
}
