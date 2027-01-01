package io.github.xyxio.xplayer.video

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.Surface
import io.github.xyxio.xplayer.data.db.MediaTrack
import io.github.xyxio.xplayer.data.repo.MediaRepository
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
    /** 常规固定倍速（用户设定的常驻倍速，0.25–4.0，M70 起含 0.25x 档；持久化；长按临时倍速松手后恢复到此值） */
    val speed: Double = 1.0,
    val index: Int = 0,
    val count: Int = 0,
    /** 长按倍速中（临时倍速生效） */
    val boosting: Boolean = false,
    /** 长按倍速临时倍速（默认 1.0x，即当前固定倍速；等待左右滑动调速） */
    val boostSpeed: Double = 1.0,
    /**
     * M71：长按倍速条「空闲」状态（仿 MX Player 图三）：长按已触发一段时间（[BOOST_IDLE_DELAY_MS]）且这段时间内
     * 没有换过档 → true，倍速条收成小型「▶ 1.0x」药丸；一旦换档或刚进入长按 → false（显示完整 8 档刻度条）。
     */
    val boostIdle: Boolean = false,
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
    /**
     * M64：刚按上次保存位置续播到的毫秒（>0 时 UI 弹一次「已从上次位置 0:xx 继续播放」Toast，
     * 之后调 [clearResumeNotice] 清空；null=本次没有续播）。
     */
    val resumeNoticeMs: Long? = null,
)

/**
 * libmpv 视频播放管理。参考 mpvKt（Apache-2.0）MediaPlaybackService 精简：
 * Surface 生命周期 attach/resize/detach + content:// 转 fd:// + 属性轮询。
 */
class VideoPlayerViewModel(
    private val appContext: Context,
    /** M64：用于保存/读取视频播放位置（最近播放进度 + 再次打开续播）；可空以便独立测试 */
    private val repo: MediaRepository? = null,
) {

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
            speed = snapFixedSpeed(prefs.getFloat(KEY_SPEED, 1.0f).toDouble()),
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

    // ---------- M64：视频播放进度记录 / 续播 ----------
    /** 待应用的续播位置（毫秒；null=从头播放）。loadCurrent 时按曲目 lastPositionMs 计算，轮询里等新文件加载完成后 seek 一次 */
    @Volatile private var pendingResumeMs: Long? = null
    /** 最近一次 loadfile 给 mpv 的 path（用于确认新文件已加载后再应用续播 seek） */
    @Volatile private var currentLoadPath: String? = null
    /** 位置保存节流：上次落库时间 / 位置 */
    private var lastSaveAtMs: Long = 0L
    private var lastSavedPosMs: Long = -1L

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
        // 应用已保存的常规固定倍速（新 mpv 实例默认 1.0x；M70 起下限 0.25x）
        m.setPropertyDouble("speed", _state.value.speed.coerceIn(0.25, 4.0))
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
        currentLoadPath = path
        // M64：读取该视频上次播放位置准备续播（<1s 视为刚开头、已看完则从头）；重置保存节流
        pendingResumeMs = computeResumeMs(track).takeIf { it > 0 }
        lastSaveAtMs = 0L
        lastSavedPosMs = -1L
        // 切视频时清除上一部的外挂字幕与缓存显示
        val cached = runCatching { asr.loadCached(track.id) }.getOrNull().orEmpty()
        _state.value = _state.value.copy(
            hasMedia = true, title = track.title, index = index, count = queue.size,
            subtitleCues = cached, subtitleVisible = cached.isNotEmpty(),
            videoLandscape = null, autoOrientation = true, resumeNoticeMs = null,
        )
        if (hasSurface) {
            m.command("loadfile", path)
            m.setPropertyBoolean("pause", false)
            // 切视频/起播时重新应用常规固定倍速（loadfile 后 mpv 可能回到 1.0x；M70 起下限 0.25x）
            m.setPropertyDouble("speed", _state.value.speed.coerceIn(0.25, 4.0))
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
            currentLoadPath = it
            m.command("loadfile", it)
            m.setPropertyBoolean("pause", false)
            m.setPropertyDouble("speed", _state.value.speed.coerceIn(0.25, 4.0))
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
     * M69：当前视频的 Uri（拖动进度时用来取预览帧：MediaMetadataRetriever 需要 data source）。
     * 与 loadCurrent 使用同一套 Uri 规则：优先 track.contentUri，否则 MediaStore 视频 Uri。
     */
    fun currentVideoUri(): Uri? {
        val track = queue.getOrNull(index) ?: return null
        return track.contentUri?.takeIf { it.isNotEmpty() }?.let { Uri.parse(it) } ?: MediaScanner.videoUri(track.id)
    }

    /**
     * 设置「常规固定倍速」（常驻倍速）：吸附到最近的固定倍速档位（M70：0.25 / 0.5 / 1.0 / 1.5 / … / 4.0 共 9 档），
     * 立即生效并持久化。若当前正处于长按临时倍速中，只更新常驻值，待松手后恢复到此值。
     */
    fun setSpeed(value: Double) {
        val v = snapFixedSpeed(value)
        prefs.edit().putFloat(KEY_SPEED, v.toFloat()).apply()
        _state.value = _state.value.copy(speed = v)
        if (!_state.value.boosting) {
            mpv?.setPropertyDouble("speed", v)
        }
    }

    /** 常规固定倍速档位（M70 起：0.25x + 0.5x 一档，共 9 档） */
    val fixedSpeedStops: List<Double> get() = FIXED_SPEED_STOPS

    /** M70：把任意倍速吸附到最近的「固定倍速档位」（0.25 / 0.5 / 1.0 / … / 4.0） */
    private fun snapFixedSpeed(value: Double): Double {
        var best = FIXED_SPEED_STOPS.first()
        var bestD = Double.MAX_VALUE
        for (s in FIXED_SPEED_STOPS) {
            val d = kotlin.math.abs(s - value)
            if (d < bestD) { bestD = d; best = s }
        }
        return best
    }

    // ---------- 长按倍速（仿 MX Player：长按先保持当前固定倍速作为起点，按住后再左右滑动按位移换档，松手恢复） ----------
    /** 把任意倍速吸附到最近的 0.5x 档位（0.5 / 1.0 / 1.5 / … / 4.0；长按临时倍速条用） */
    private fun snapBoostSpeed(value: Double): Double =
        (kotlin.math.round(value * 2.0) / 2.0).coerceIn(0.5, 4.0)

    /** M71：「长按后多久没换档 → 倍速条收成小药丸」（毫秒）。仿 MX Player 图三：触发一段时间没有切换倍速后样式变化 */
    private var boostIdleTimer: Job? = null
    /** M71：倍速条空闲计时用的 UI 作用域（release 时整体取消） */
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * 进入临时倍速（长按开始）；返回是否成功进入。
     * M71：初始不改变速度，以「当前常规固定倍速」为起点（如 1.0x；当前固定倍速为 0.25x 等表外档位时取最近的可调档位），
     * 之后只有手指左右滑动达到阈值（[BOOST_STEP_DP] 换算的像素）才按「位移」换档 —— 不再按手指在屏幕上的绝对位置映射倍速。
     * @param initialSpeed 开始的倍速（默认用当前固定倍速；供需要显式指定起点的调用方/测试使用）
     */
    fun beginBoost(initialSpeed: Double = _state.value.speed): Boolean {
        val m = mpv ?: return false
        if (_state.value.boosting) return true
        val v = snapBoostSpeed(initialSpeed)
        if (m.getPropertyDouble("speed") != v) m.setPropertyDouble("speed", v)
        _state.value = _state.value.copy(boosting = true, boostSpeed = v, boostIdle = false)
        scheduleBoostIdle()
        return true
    }

    /** M71：启动「空闲一段没换档 → 倍速条变图三小药丸」计时；每次换档会重置（见 setBoostSpeed） */
    private fun scheduleBoostIdle() {
        boostIdleTimer?.cancel()
        boostIdleTimer = uiScope.launch {
            delay(BOOST_IDLE_DELAY_MS)
            if (_state.value.boosting && !_state.value.boostIdle) {
                _state.value = _state.value.copy(boostIdle = true)
            }
        }
    }

    /** 长按倍速条拖动/点击时更新临时倍速：按 0.5x 分段吸附（0.5–4.0，不影响用户设定的常驻倍速） */
    fun setBoostSpeed(value: Double) {
        val m = mpv ?: return
        if (!_state.value.boosting) return
        val v = snapBoostSpeed(value)
        if (v == _state.value.boostSpeed) {
            // 到顶/到底再继续滑不换档，也不重置空闲计时（否则一直推到头就不会变图三）；
            // 档位内的小幅抖动同样不重置 —— 大条同样保持（不会从药丸无故弹回大条）。
            return
        }
        m.setPropertyDouble("speed", v)
        _state.value = _state.value.copy(boostSpeed = v, boostIdle = false)
        // M71：真正换档 → 恢复完整刻度胶囊，并重新开始「空闲变图三」计时
        scheduleBoostIdle()
    }

    /** 退出临时倍速（长按结束/取消）；恢复用户设定的倍速，倍速条回到初始（非空闲）样式 */
    fun endBoost() {
        val m = mpv ?: return
        boostIdleTimer?.cancel()
        boostIdleTimer = null
        if (!_state.value.boosting) return
        m.setPropertyDouble("speed", _state.value.speed.coerceIn(0.25, 4.0))
        _state.value = _state.value.copy(boosting = false, boostIdle = false)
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

    // ---------- M64：播放进度记录 / 续播 ----------
    /**
     * M64：根据该视频上次保存的 lastPositionMs 计算续播位置；0 表示从头播放。
     * 规则：从未记录（< 1 秒）或已看到结尾（距结尾 ≤ 2 秒 / 已看完）→ 从头；其余 → 从上次位置继续。
     */
    private fun computeResumeMs(track: MediaTrack): Long {
        val saved = track.lastPositionMs
        if (saved < RESUME_MIN_MS) return 0L
        val dur = track.durationMs
        if (dur > 0 && saved >= dur - RESUME_TAIL_GUARD_MS) return 0L
        return saved
    }

    /** M64：异步把某个视频的播放位置写库（供「最近播放」显示进度 & 下次打开续播）；失败忽略 */
    private fun savePositionAsync(trackId: Long, positionMs: Long) {
        val r = repo ?: return
        if (trackId <= 0) return
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { r.savePosition(trackId, positionMs.coerceAtLeast(0L)) }
        }
    }

    /** M64：UI 已弹出续播提示后清空（避免重复 Toast） */
    fun clearResumeNotice() {
        if (_state.value.resumeNoticeMs != null) {
            _state.value = _state.value.copy(resumeNoticeMs = null)
        }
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
                val trackId = queue.getOrNull(index)?.id ?: -1L
                // M64：新文件是否已加载（mpv 当前 path 与 loadfile 的 path 一致；读不到 path 时不以此阻塞）
                val mpvPath = runCatching { m.getPropertyString("path") }.getOrNull()
                val loaded = dur > 0 && (currentLoadPath == null || mpvPath == null || mpvPath == currentLoadPath)
                var shownPos = pos
                var resumeNotice = _state.value.resumeNoticeMs
                // M64：续播 —— 新文件真正加载后，按上次保存位置 seek 一次（只做一次，之后清 pendingResumeMs）
                val resumeMs = pendingResumeMs
                if (resumeMs != null && loaded && !eof && trackId > 0) {
                    val target = resumeMs.coerceIn(0L, (dur - 300L).coerceAtLeast(0L))
                    m.command("seek", (target / 1000.0).toString(), "absolute+exact")
                    pendingResumeMs = null
                    shownPos = target
                    resumeNotice = target
                    lastSavedPosMs = -1L
                    lastSaveAtMs = 0L
                    Log.d(TAG, "resume seek to ${target}ms (track $trackId)")
                }
                _state.value = _state.value.copy(
                    isPlaying = !pause && !eof,
                    positionMs = if (shownPos > 0) shownPos else _state.value.positionMs,
                    durationMs = if (dur > 0) dur else _state.value.durationMs,
                    videoLandscape = detectedLandscape ?: _state.value.videoLandscape,
                    resumeNoticeMs = resumeNotice,
                )
                // M64：保存播放位置 —— 播放中约每 1.5 秒落库一次；暂停时位置有变化也立即保存（到结尾的在 EOF 分支记「看完」）
                if (loaded && trackId > 0 && !eof && pos > 0) {
                    val now = System.currentTimeMillis()
                    val cappedPos = if (dur > 0) pos.coerceAtMost(dur) else pos
                    if (!pause) {
                        if (lastSavedPosMs < 0 || now - lastSaveAtMs >= SAVE_INTERVAL_MS) {
                            savePositionAsync(trackId, cappedPos)
                            lastSavedPosMs = cappedPos
                            lastSaveAtMs = now
                        }
                    } else if (lastSavedPosMs != cappedPos) {
                        savePositionAsync(trackId, cappedPos)
                        lastSavedPosMs = cappedPos
                        lastSaveAtMs = now
                    }
                }
                // 播完处理（M61/M62：按视频循环方式；默认 OFF=不循环 → 停在结尾/暂停，不自动切下一个）
                if (!eof) {
                    // EOF 已解除（被 seek 回去/重新播放）：允许本轮再次触发
                    if (eofHandledFor == index) eofHandledFor = -1
                } else if (index != eofHandledFor) {
                    // M64：播到结尾 → 把该视频的播放位置记为看完（= duration；下次打开视为已看完从头播，最近播放显示「已看完」）
                    if (dur > 0 && trackId > 0) {
                        savePositionAsync(trackId, dur)
                        lastSavedPosMs = dur
                        lastSaveAtMs = System.currentTimeMillis()
                    }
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
        // M64：退出前把当前视频的播放位置落库（续播 / 最近播放进度）——优先用 mpv 实时位置，避免轮询 500ms 的滞后
        runCatching {
            val m = mpv
            val st = _state.value
            val id = currentTrackId
            if (id > 0) {
                val livePos = ((m?.getPropertyDouble("time-pos") ?: 0.0) * 1000).toLong()
                val liveDur = ((m?.getPropertyDouble("duration") ?: 0.0) * 1000).toLong()
                val durMs = if (liveDur > 0) liveDur else st.durationMs
                var saveMs = maxOf(livePos, st.positionMs)
                if (saveMs > 0) {
                    if (durMs > 0) {
                        saveMs = saveMs.coerceAtMost(durMs)
                        // 已到结尾（keep-open 停在最后一帧）→ 记为看完（= duration）
                        if (saveMs >= durMs - 300L) saveMs = durMs
                    }
                    savePositionAsync(id, saveMs)
                }
            }
        }
        pendingResumeMs = null
        currentLoadPath = null
        pollJob?.cancel()
        asrJob?.cancel()
        asrJob = null
        boostIdleTimer?.cancel()
        boostIdleTimer = null
        uiScope.cancel()
        detachSurfaceQuiet()
        mpv?.close()
        mpv = null
        openFds.forEach { runCatching { ParcelFileDescriptor.adoptFd(it).close() } }
        openFds.clear()
        _state.value = VideoUiState(
            nightMode = prefs.getBoolean(KEY_NIGHT_MODE, false),
            speed = snapFixedSpeed(prefs.getFloat(KEY_SPEED, 1.0f).toDouble()),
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
        /** 常规固定倍速档位（M70）：0.25 起步 + 0.5x 一档，共 9 档 */
        val FIXED_SPEED_STOPS: List<Double> = listOf(0.25, 0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5, 4.0)
        /** M64：续播最小位置（小于它视为刚开头，从头播） */
        const val RESUME_MIN_MS: Long = 1000L
        /** M64：距结尾该范围内视为已看完（不续播、从头播；最近播放显示「已看完」） */
        const val RESUME_TAIL_GUARD_MS: Long = 2000L
        /** M64：播放中保存进度的间隔（毫秒） */
        private const val SAVE_INTERVAL_MS: Long = 1500L
        /**
         * M71：长按倍速换档的滑动阈值（dp，横向位移）。每滑动这么多像素吸附到下一个/上一个 0.5x 档位
         * （倍速条 8 档等距，档距 = 档位总宽 / 7；阈值取 24dp 让 1400px 宽的进度条区间内都能从 1.0x 拖到 4.0x，小屏也够用）。
         */
        const val BOOST_STEP_DP: Float = 24f
        /** M71：长按倍速触发后多久没有换档 → 倍速条收成图三式小药丸（毫秒）；换档后重新计时 */
        const val BOOST_IDLE_DELAY_MS: Long = 1200L
    }
}
