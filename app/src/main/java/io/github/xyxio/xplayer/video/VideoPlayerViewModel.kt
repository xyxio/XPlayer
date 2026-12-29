package io.github.xyxio.xplayer.video

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.Surface
import io.github.xyxio.xplayer.data.db.MediaTrack
import io.github.xyxio.xplayer.data.scan.MediaScanner
import io.github.xyxio.xplayer.video.asr.AsrEngine
import io.github.xyxio.xplayer.video.asr.AsrState
import io.github.xyxio.xplayer.video.asr.SubtitleCue
import io.github.xyxio.xplayer.video.asr.SubtitleFiles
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
import kotlin.random.Random

/**
 * 视频循环方式（持久化在 xplayer_video 偏好里；M62 起新增随机循环，图标随模式变化）：
 * - [OFF] 不循环：**默认**，播完当前视频后停在结尾（keep-open 保持最后一帧，不自动切下一个）；
 * - [ONE] 单个循环：播完当前视频自动从头重播当前视频；
 * - [ALL] 列表循环：播完自动切到下一个视频，最后一个播完回到第一个继续循环；
 * - [RANDOM] 随机循环（M62）：播完从播放单里随机挑一个「不是当前视频」的视频播放；
 *   播放单只有一个视频时等同于单个循环（从头重播自己）。
 */
enum class VideoLoopMode(val label: String) {
    OFF("不循环"),
    ONE("单个循环"),
    ALL("列表循环"),
    RANDOM("随机循环"),
}

data class VideoUiState(
    val hasMedia: Boolean = false,
    val isPlaying: Boolean = false,
    val title: String = "",
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    /** 常规固定倍速（用户设定的常驻倍速，0.5–4.0，持久化；长按临时倍速松手后恢复到此值） */
    val speed: Double = 1.0,
    val index: Int = 0,
    val count: Int = 0,
    /** 长按倍速中（临时倍速生效） */
    val boosting: Boolean = false,
    /** 长按倍速条当前选中的倍速（0.25–4.0） */
    val boostSpeed: Double = 2.0,
    /** 夜间模式：画面加暗色遮罩降低亮度 */
    val nightMode: Boolean = false,
    /** 已识别/缓存字幕的行（当前视频） */
    val subtitleCues: List<SubtitleCue> = emptyList(),
    /** 字幕是否显示 */
    val subtitleVisible: Boolean = false,
    /**
     * 当前视频画面的方向（按视频帧宽高判断）：
     * true=横向视频（宽>高，默认横屏播放）；false=竖向视频（高>宽，竖屏播放）；null=尚未取到宽高（按默认横屏）
     */
    val videoLandscape: Boolean? = null,
    /** 是否按视频内容自动决定横竖屏（用户手动点切换按钮后为 false，切到下一个视频时恢复 true） */
    val autoOrientation: Boolean = true,
    /** 视频循环方式（M61）：默认 OFF=不循环，播完停在结尾（暂停） */
    val loopMode: VideoLoopMode = VideoLoopMode.OFF,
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

    private val prefs = appContext.getSharedPreferences("xplayer_video", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        VideoUiState(
            nightMode = prefs.getBoolean(KEY_NIGHT_MODE, false),
            speed = snapBoostSpeed(prefs.getFloat(KEY_SPEED, 1.0f).toDouble()),
            loopMode = loadLoopModePref(),
        )
    )
    val state: StateFlow<VideoUiState> = _state.asStateFlow()

    /** 读取持久化的视频循环方式（默认不循环 OFF） */
    private fun loadLoopModePref(): VideoLoopMode {
        val name = prefs.getString(KEY_LOOP_MODE, VideoLoopMode.OFF.name) ?: VideoLoopMode.OFF.name
        return runCatching { VideoLoopMode.valueOf(name) }.getOrDefault(VideoLoopMode.OFF)
    }

    private var pollJob: Job? = null
    private var asrJob: Job? = null
    private val asr = AsrEngine(appContext)
    private var currentTrackId: Long = -1L

    private val _asrState = MutableStateFlow<AsrState>(AsrState.Idle)
    val asrState: StateFlow<AsrState> = _asrState.asStateFlow()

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
        // M62：视频音量与系统媒体音量同步 —— 实际响度统一由系统 STREAM_MUSIC 音量控制，mpv 内部音量固定 100%
        m.setPropertyDouble("volume", 100.0)
        m.setPropertyBoolean("input-default-bindings", true)
        // 移动端限制缓存
        m.setOptionString("demuxer-max-bytes", "64M")
        m.setOptionString("demuxer-max-back-bytes", "32M")
        // 无 Surface 时不建窗口
        m.setOptionString("force-window", "no")
        // 应用已保存的常规固定倍速（新 mpv 实例默认 1.0x）
        m.setPropertyDouble("speed", _state.value.speed.coerceIn(0.5, 4.0))
        mpv = m
        return m
    }

    fun play(tracks: List<MediaTrack>, startIndex: Int) {
        if (tracks.isEmpty()) return
        queue = tracks
        index = startIndex.coerceIn(0, tracks.lastIndex)
        asrJob?.cancel()
        _asrState.value = AsrState.Idle
        loadCurrent()
        startPolling()
    }

    private fun loadCurrent() {
        val track = queue.getOrNull(index) ?: return
        val m = ensureMpv()
        val uri = track.contentUri?.takeIf { it.isNotEmpty() }?.let { Uri.parse(it) } ?: MediaScanner.videoUri(track.id)
        val path = uriToMpvPath(uri)
        currentTrackId = track.id
        // 切视频时清除上一部的外挂字幕与缓存显示
        val cached = runCatching { asr.loadCached(track.id) }.getOrNull().orEmpty()
        _state.value = _state.value.copy(
            hasMedia = true, title = track.title, index = index, count = queue.size,
            subtitleCues = cached, subtitleVisible = cached.isNotEmpty(),
            videoLandscape = null, autoOrientation = true,
        )
        if (hasSurface) {
            m.command("loadfile", path)
            m.setPropertyBoolean("pause", false)
            // 切视频/起播时重新应用常规固定倍速（loadfile 后 mpv 可能回到 1.0x）
            m.setPropertyDouble("speed", _state.value.speed.coerceIn(0.5, 4.0))
        } else {
            pendingPath = path
        }
    }

    /**
     * content:// → fd://N。
     * 注意：不要先解析真实路径再用路径播放——SAF（系统文件管理器）选中的文件可能位于
     * Alarms 等非媒体目录，READ_MEDIA_VIDEO 不覆盖这些目录，直接用真实路径会被拒绝（黑屏）。
     * 通过 openFileDescriptor 拿到的 fd 带 SAF 授权、可 seek，fd:// 始终可读。
     */
    private fun uriToMpvPath(uri: Uri): String {
        runCatching {
            appContext.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val fd = pfd.detachFd()
                openFds.add(fd)
                return "fd://$fd"
            }
        }
        // 授权失效或文件已被删除：返回原 URI（mpv 尝试打开会失败，但不崩溃）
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
            m.setPropertyDouble("speed", _state.value.speed.coerceIn(0.5, 4.0))
            pendingPath = null
        }
    }

    fun resizeSurface(width: Int, height: Int) {
        val m = mpv ?: return
        val ret = m.setPropertyString("android-surface-size", "${width}x$height")
        // 暂停或已播完（EOF，停在最后一帧）时 mpv 不会自动按新尺寸重绘画面，旋转后会错位/留黑；
        // 主动 seek 到当前位置触发一次重绘（EOF 时 seek 到结尾前 50ms，保持停在最后一帧附近）
        val paused = runCatching { m.getPropertyBoolean("pause") ?: false }.getOrDefault(false)
        val eof = runCatching { m.getPropertyBoolean("eof-reached") ?: false }.getOrDefault(false)
        if (ret == 0 && (paused || eof)) {
            val pos = runCatching { m.getPropertyDouble("time-pos") ?: 0.0 }.getOrDefault(0.0)
            val dur = runCatching { m.getPropertyDouble("duration") ?: 0.0 }.getOrDefault(0.0)
            val target = if (eof && dur > 0.1) (dur - 0.05).coerceAtLeast(0.0) else pos
            m.command("seek", target.toString(), "absolute+exact")
            if (!eof) m.setPropertyBoolean("pause", true)
        }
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
        val m = mpv ?: return
        // keep-open 播到结尾时会停在 eof 且保持 paused；此时点播放/双击应从头重播
        val eof = runCatching { m.getPropertyBoolean("eof-reached") ?: false }.getOrDefault(false)
        if (eof) {
            m.command("seek", "0", "absolute+exact")
            m.setPropertyBoolean("pause", false)
        } else {
            m.command("cycle", "pause")
        }
    }

    fun seekBy(seconds: Double) {
        mpv?.command("seek", seconds.toString(), "relative+exact")
    }

    fun seekToFraction(fraction: Float) {
        val dur = _state.value.durationMs
        if (dur <= 0) return
        mpv?.command("seek", (dur * fraction / 1000.0).toString(), "absolute+exact")
    }

    /**
     * 设置「常规固定倍速」（常驻倍速）：吸附到 0.5x 档位（0.5–4.0），立即生效并持久化。
     * 若当前正处于长按临时倍速中，只更新常驻值，待松手后恢复到此值。
     */
    fun setSpeed(value: Double) {
        val v = snapBoostSpeed(value)
        prefs.edit().putFloat(KEY_SPEED, v.toFloat()).apply()
        _state.value = _state.value.copy(speed = v)
        if (!_state.value.boosting) {
            mpv?.setPropertyDouble("speed", v)
        }
    }

    /** 常规固定倍速档位（与长按倍速条一致：0.5x 一档共 8 档） */
    val fixedSpeedStops: List<Double> get() = FIXED_SPEED_STOPS

    // ---------- 长按倍速（仿 B 站/MX：长按临时 2.0x，松手恢复） ----------
    /** 把任意倍速吸附到最近的 0.5x 档位（0.5 / 1.0 / 1.5 / … / 4.0） */
    private fun snapBoostSpeed(value: Double): Double =
        (kotlin.math.round(value * 2.0) / 2.0).coerceIn(0.5, 4.0)

    /** 进入临时倍速（长按开始）；返回是否成功进入。倍速吸附到 0.5x 档位 */
    fun beginBoost(boostSpeed: Double = 2.0): Boolean {
        val m = mpv ?: return false
        if (_state.value.boosting) return true
        val v = snapBoostSpeed(boostSpeed)
        m.setPropertyDouble("speed", v)
        _state.value = _state.value.copy(boosting = true, boostSpeed = v)
        return true
    }

    /** 长按倍速条拖动/点击时更新临时倍速：按 0.5x 分段吸附（0.5–4.0，不影响用户设定的常驻倍速） */
    fun setBoostSpeed(value: Double) {
        val m = mpv ?: return
        if (!_state.value.boosting) return
        val v = snapBoostSpeed(value)
        if (v == _state.value.boostSpeed) return
        m.setPropertyDouble("speed", v)
        _state.value = _state.value.copy(boostSpeed = v)
    }

    /** 退出临时倍速（长按结束/取消）；恢复用户设定的倍速 */
    fun endBoost() {
        val m = mpv ?: return
        if (!_state.value.boosting) return
        m.setPropertyDouble("speed", _state.value.speed.coerceIn(0.1, 4.0))
        _state.value = _state.value.copy(boosting = false)
    }

    // ---------- 夜间模式（画面加暗色遮罩降低亮度，控件保持明亮；持久化） ----------
    fun setNightMode(on: Boolean) {
        prefs.edit().putBoolean(KEY_NIGHT_MODE, on).apply()
        _state.value = _state.value.copy(nightMode = on)
    }

    fun toggleNightMode() = setNightMode(!_state.value.nightMode)

    // ---------- 视频循环方式（M61 起持久化；M62 增加随机循环，控制栏图标单按钮切换） ----------
    fun setLoopMode(mode: VideoLoopMode) {
        prefs.edit().putString(KEY_LOOP_MODE, mode.name).apply()
        _state.value = _state.value.copy(loopMode = mode)
    }

    /** 点循环方式图标循环切换：不循环（默认，播完暂停）→ 单个循环 → 列表循环 → 随机循环 → 不循环 */
    fun cycleLoopMode() {
        setLoopMode(
            when (_state.value.loopMode) {
                VideoLoopMode.OFF -> VideoLoopMode.ONE
                VideoLoopMode.ONE -> VideoLoopMode.ALL
                VideoLoopMode.ALL -> VideoLoopMode.RANDOM
                VideoLoopMode.RANDOM -> VideoLoopMode.OFF
            }
        )
    }

    /**
     * 用户手动切换了横竖屏：关闭「按视频内容自动」开关，保持用户选择。
     * （切到下一个视频时 loadCurrent 会把 autoOrientation 复位为 true）
     */
    fun setAutoOrientation(enabled: Boolean) {
        _state.value = _state.value.copy(autoOrientation = enabled)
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
                // 视频帧宽高（mpv 的 width/height 属性，解码后帧尺寸）：用来判断横屏/竖屏视频
                val vw = runCatching { m.getPropertyInt("width") ?: 0 }.getOrDefault(0)
                val vh = runCatching { m.getPropertyInt("height") ?: 0 }.getOrDefault(0)
                val detectedLandscape: Boolean? = if (vw > 0 && vh > 0 && vw != vh) vw > vh else null
                _state.value = _state.value.copy(
                    isPlaying = !pause && !eof,
                    positionMs = if (pos > 0) pos else _state.value.positionMs,
                    durationMs = if (dur > 0) dur else _state.value.durationMs,
                    videoLandscape = detectedLandscape ?: _state.value.videoLandscape,
                )
                // 播完处理（M61：按视频循环方式；默认 OFF=不循环 → 停在结尾/暂停，不自动切下一个）
                if (!eof) {
                    // EOF 已解除（被 seek 回去/重新播放）：允许本轮再次触发
                    if (eofHandledFor == index) eofHandledFor = -1
                } else if (index != eofHandledFor) {
                    when (_state.value.loopMode) {
                        VideoLoopMode.OFF -> {
                            // 不循环：保持 keep-open 停在最后一帧（isPlaying=!pause&&!eof=false → 暂停态）
                            eofHandledFor = index
                            Log.d(TAG, "eof -> stop at end (loop off)")
                        }
                        VideoLoopMode.ONE -> {
                            // 单个循环：回到开头继续播放当前视频
                            eofHandledFor = index
                            Log.d(TAG, "eof -> loop one")
                            m.command("seek", "0", "absolute+exact")
                            m.setPropertyBoolean("pause", false)
                        }
                        VideoLoopMode.ALL -> {
                            // 列表循环：下一个；最后一个播完回到第一个继续循环
                            eofHandledFor = index
                            Log.d(TAG, "eof -> next (loop all)")
                            index = if (index < queue.lastIndex) index + 1 else 0
                            loadCurrent()
                        }
                        VideoLoopMode.RANDOM -> {
                            // M62 随机循环：从播放单里随机挑一个不是当前视频的播放；只有一个视频时从头重播自己
                            eofHandledFor = index
                            Log.d(TAG, "eof -> random")
                            if (queue.size <= 1) {
                                m.command("seek", "0", "absolute+exact")
                                m.setPropertyBoolean("pause", false)
                            } else {
                                var nextIdx = index
                                while (nextIdx == index) nextIdx = Random.nextInt(queue.size)
                                index = nextIdx
                                loadCurrent()
                            }
                        }
                    }
                }
                delay(500)
            }
        }
    }

    fun release() {
        pollJob?.cancel()
        pollJob = null
        asrJob?.cancel()
        asrJob = null
        detachSurfaceQuiet()
        mpv?.close()
        mpv = null
        openFds.forEach { runCatching { ParcelFileDescriptor.adoptFd(it).close() } }
        openFds.clear()
        _state.value = VideoUiState(
            nightMode = prefs.getBoolean(KEY_NIGHT_MODE, false),
            speed = snapBoostSpeed(prefs.getFloat(KEY_SPEED, 1.0f).toDouble()),
            loopMode = loadLoopModePref(),
        )
        _asrState.value = AsrState.Idle
    }

    private fun detachSurfaceQuiet() {
        runCatching { if (hasSurface) detachSurface() }
    }

    // ---------- AI 字幕（离线语音识别，仿 B 站「AI 字幕」） ----------
    /** 当前视频是否已有字幕（缓存或识别结果） */
    fun hasSubtitles(): Boolean = _state.value.subtitleCues.isNotEmpty()

    /** 开关字幕显示 */
    fun setSubtitleVisible(visible: Boolean) {
        _state.value = _state.value.copy(subtitleVisible = visible && _state.value.subtitleCues.isNotEmpty())
    }

    // 说明：AI 字幕统一由 Compose 叠加层按 cue 时间渲染（样式可控、不遮挡控制栏），
    // 不再用 libmpv sub-add（默认字体巨大且会压住底部按钮）。SRT/VTT 文件仍写入缓存目录供导出/复用。

    /** 根据当前播放时间取字幕行（二分） */
    fun subtitleAt(positionMs: Long): SubtitleCue? {
        val cues = _state.value.subtitleCues
        if (cues.isEmpty()) return null
        var lo = 0; var hi = cues.lastIndex; var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (cues[mid].startMs <= positionMs) { ans = mid; lo = mid + 1 } else hi = mid - 1
        }
        if (ans < 0) return null
        val c = cues[ans]
        return if (positionMs <= c.endMs + 300) c else null
    }

    /**
     * 开始「识别字幕」：解压模型 → libmpv 导出 PCM → Vosk 识别 → 生成 SRT/VTT 并挂载。
     * 识别在后台 IO 线程执行，不阻塞播放；识别过程中仍可正常播放/手势操作。
     */
    fun generateSubtitles() {
        if (asrJob?.isActive == true) return
        val track = queue.getOrNull(index) ?: return
        val videoId = track.id
        asrJob = CoroutineScope(Dispatchers.IO).launch {
            try {
                _asrState.value = AsrState.LoadingModel
                asr.ensureModel()
                _asrState.value = AsrState.ExtractingAudio(0f)
                // 重新解析一次路径（可能在队列切换后）
                val uri = track.contentUri?.takeIf { it.isNotEmpty() }?.let { Uri.parse(it) } ?: MediaScanner.videoUri(videoId)
                val path = uriToMpvPath(uri)
                val cacheDir = asr.cacheDirFor(videoId)
                cacheDir.mkdirs()
                val pcm = java.io.File(appContext.cacheDir, "asr-$videoId.pcm")
                val files: SubtitleFiles = try {
                    asr.extractPcm(path, pcm, onProgress = { p ->
                        _asrState.value = AsrState.ExtractingAudio(p)
                    }, isCancelled = { !isActive }, expectedDurationMs = track.durationMs)
                    if (!isActive) return@launch
                    _asrState.value = AsrState.Recognizing(0f)
                    asr.recognizeToSubtitles(
                        pcmFile = pcm,
                        outDir = cacheDir,
                        baseName = track.title,
                        onProgress = { p -> _asrState.value = AsrState.Recognizing(p, (_asrState.value as? AsrState.Recognizing)?.partial ?: "") },
                        onPartial = { pt -> _asrState.value = AsrState.Recognizing((_asrState.value as? AsrState.Recognizing)?.progress ?: 0f, pt) },
                        isCancelled = { !isActive },
                    )
                } finally {
                    // 无论成功、失败还是取消，识别完立即清掉临时 PCM（16k 单声道约 115MB/小时）
                    runCatching { pcm.delete() }
                }
                if (!isActive) return@launch
                if (files.cues.isEmpty()) {
                    _asrState.value = AsrState.Failed("没有识别到语音内容（视频可能无人声或音轨过小）")
                } else {
                    _state.value = _state.value.copy(subtitleCues = files.cues, subtitleVisible = true)
                    _asrState.value = AsrState.Done(files.cues.size, files)
                }
            } catch (e: Exception) {
                Log.e(TAG, "asr failed", e)
                _asrState.value = AsrState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun cancelAsr() {
        asrJob?.cancel()
        asrJob = null
        _asrState.value = AsrState.Idle
    }

    fun clearAsrState() {
        _asrState.value = AsrState.Idle
    }

    /** 删除当前视频的已生成字幕（含缓存文件） */
    fun deleteSubtitles() {
        asr.cacheDirFor(currentTrackId).deleteRecursively()
        _state.value = _state.value.copy(subtitleCues = emptyList(), subtitleVisible = false)
        _asrState.value = AsrState.Idle
    }

    companion object {
        private const val TAG = "VideoPlayerVM"
        private const val KEY_NIGHT_MODE = "night_mode"
        private const val KEY_SPEED = "fixed_speed"
        /** 视频循环方式（OFF/ONE/ALL/RANDOM；M62 起含随机循环） */
        private const val KEY_LOOP_MODE = "loop_mode"
        /** 常规固定倍速档位：每 0.5x 一档，共 8 档 */
        val FIXED_SPEED_STOPS: List<Double> = listOf(0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5, 4.0)
    }
}
