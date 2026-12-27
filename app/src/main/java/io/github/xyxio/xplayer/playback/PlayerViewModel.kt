package io.github.xyxio.xplayer.playback

import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import io.github.xyxio.xplayer.data.db.MediaTrack
import io.github.xyxio.xplayer.data.repo.MediaRepository
import io.github.xyxio.xplayer.data.scan.MediaScanner
import io.github.xyxio.xplayer.domain.MediaKind
import io.github.xyxio.xplayer.lyric.LyricFinder
import io.github.xyxio.xplayer.lyric.LyricLine
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

data class PlaybackUi(
    val connected: Boolean = false,
    val hasMedia: Boolean = false,
    val isPlaying: Boolean = false,
    val title: String = "",
    val artist: String = "",
    /** 专辑（M59：播放页「编辑标签」回填用） */
    val album: String = "",
    val durationMs: Long = 0,
    val positionMs: Long = 0,
    val currentIndex: Int = -1,
    /** 当前播放曲目的 track id（用于媒体库高亮 / 点击正在播放的歌曲条目进入详情） */
    val currentTrackId: Long = -1L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
)

/** 定时播放（睡眠定时）状态：到点自动暂停/结束播放 */
data class TimerUi(
    val running: Boolean = false,
    /** 剩余毫秒 */
    val remainingMs: Long = 0L,
    /** 设定的总时长（毫秒） */
    val totalMs: Long = 0L,
    /** 到点后是否退出应用（仿 APlayer「定时结束后退出」） */
    val exitAfterFinish: Boolean = false,
)

class PlayerViewModel(private val context: Context, private val repo: MediaRepository) : ViewModel() {

    private var controllerFuture: ListenableFuture<MediaController>? = null
    @Volatile
    private var controller: MediaController? = null

    /** 当前队列对应的曲目 id，用于回查封面等 */
    var queueIds: List<Long> = emptyList()
        private set

    private val prefs = context.getSharedPreferences("xplayer_playback", Context.MODE_PRIVATE)

    // ---------- 倍速播放（仿 APlayer：0.5x–2.0x，可输入自定义，持久化） ----------
    private val _speed = MutableStateFlow(prefs.getFloat(KEY_SPEED, 1.0f).coerceIn(MIN_SPEED, MAX_SPEED))
    val speed: StateFlow<Float> = _speed.asStateFlow()

    /** 设置倍速（0.5–2.0），立即生效并持久化；音调保持原样（pitch=1.0） */
    fun setSpeed(value: Float) {
        val v = value.coerceIn(MIN_SPEED, MAX_SPEED)
        _speed.value = v
        prefs.edit().putFloat(KEY_SPEED, v).apply()
        applySpeed(v)
    }

    private fun applySpeed(v: Float = _speed.value) {
        withController { c ->
            runCatching { c.setPlaybackParameters(PlaybackParameters(v, 1.0f)) }
        }
    }

    // ---------- 定时播放（仿 APlayer 睡眠定时：倒计时到点结束播放） ----------
    private val _timer = MutableStateFlow(TimerUi(exitAfterFinish = prefs.getBoolean(KEY_TIMER_EXIT, false)))
    val timer: StateFlow<TimerUi> = _timer.asStateFlow()
    private var timerJob: Job? = null
    private var timerEndAt = 0L

    /** 开始定时播放：minutes 分钟后自动暂停/结束播放 */
    fun startTimer(minutes: Int) {
        if (minutes <= 0) return
        timerJob?.cancel()
        val totalMs = minutes * 60_000L
        timerEndAt = SystemClock.elapsedRealtime() + totalMs
        _timer.value = TimerUi(
            running = true, remainingMs = totalMs, totalMs = totalMs,
            exitAfterFinish = _timer.value.exitAfterFinish,
        )
        toast("定时播放已开启：$minutes 分钟后结束")
        timerJob = viewModelScope.launch {
            while (true) {
                val remain = timerEndAt - SystemClock.elapsedRealtime()
                if (remain <= 0L) {
                    onTimerFinished()
                    break
                }
                _timer.value = _timer.value.copy(running = true, remainingMs = remain, totalMs = totalMs)
                delay(250)
            }
        }
    }

    /** 取消定时播放 */
    fun cancelTimer() {
        timerJob?.cancel()
        timerJob = null
        timerEndAt = 0L
        _timer.value = _timer.value.copy(running = false, remainingMs = 0L, totalMs = 0L)
        toast("已取消定时播放")
    }

    /** 是否「到点后退出应用」 */
    fun setTimerExitAfterFinish(on: Boolean) {
        prefs.edit().putBoolean(KEY_TIMER_EXIT, on).apply()
        _timer.value = _timer.value.copy(exitAfterFinish = on)
    }

    private fun onTimerFinished() {
        val exit = _timer.value.exitAfterFinish
        timerEndAt = 0L
        _timer.value = _timer.value.copy(running = false, remainingMs = 0L, totalMs = 0L)
        // 到点结束播放：暂停播放器（保留当前进度）
        withController { runCatching { it.pause() } }
        if (exit) {
            toast("定时播放结束，即将退出应用")
            // 给提示一点时间后结束进程（Service 同进程，一并停止）
            Handler(Looper.getMainLooper()).postDelayed({
                android.os.Process.killProcess(android.os.Process.myPid())
            }, 900)
        } else {
            toast("定时播放结束，已暂停播放")
        }
    }

    private fun toast(msg: String) {
        runCatching { Toast.makeText(context.applicationContext, msg, Toast.LENGTH_SHORT).show() }
    }

    private val token = SessionToken(
        context,
        ComponentName(context, XPlayerService::class.java),
    )

    init {
        controllerFuture = MediaController.Builder(context, token).buildAsync()
        controllerFuture?.addListener({
            controller = try { controllerFuture?.get() } catch (_: Exception) { null }
            // 控制器就绪后应用已保存的倍速
            applySpeed()
        }, androidx.core.content.ContextCompat.getMainExecutor(context))
    }

    private fun playerEvents(): Flow<Player> = callbackFlow {
        // 等连接完成（轮询最多 5s）
        var waited = 0L
        while (controller == null && waited < 5000) {
            delay(100); waited += 100
        }
        val p = controller ?: run { close(); return@callbackFlow }
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                trySend(player)
            }
        }
        p.addListener(listener)
        trySend(p) // 初始快照
        awaitClose { p.removeListener(listener) }
    }

    /** 事件 + 500ms 定时快照合并，保证进度条平滑 */
    private fun snapshots(): Flow<Player> = merge(
        playerEvents(),
        flow {
            while (true) {
                delay(500)
                controller?.let { emit(it) }
            }
        },
    )

    val ui: StateFlow<PlaybackUi> = snapshots()
        .map { p ->
            val md: MediaMetadata? = p.currentMediaItem?.mediaMetadata
            PlaybackUi(
                connected = true,
                hasMedia = p.currentMediaItem != null,
                isPlaying = p.isPlaying,
                title = md?.title?.toString() ?: "",
                artist = md?.artist?.toString() ?: "",
                album = md?.albumTitle?.toString() ?: "",
                durationMs = if (p.duration > 0) p.duration else 0,
                positionMs = p.currentPosition.coerceAtLeast(0),
                currentIndex = p.currentMediaItemIndex,
                currentTrackId = p.currentMediaItem?.mediaId?.toLongOrNull() ?: -1L,
                shuffleEnabled = p.shuffleModeEnabled,
                repeatMode = p.repeatMode,
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000), PlaybackUi())

    fun playQueue(tracks: List<MediaTrack>, startIndex: Int) {
        if (tracks.isEmpty()) return
        queueIds = tracks.map { it.id }
        val items = tracks.map { t ->
            MediaItem.Builder()
                .setMediaId(t.id.toString())
                .setUri(
                    when {
                        // 直接引用原文件的添加条目：用保存的 content:// URI 播放
                        !t.contentUri.isNullOrEmpty() -> android.net.Uri.parse(t.contentUri)
                        t.uploaded && t.filePath != null -> android.net.Uri.fromFile(java.io.File(t.filePath))
                        t.kind == MediaKind.AUDIO.value -> MediaScanner.audioUri(t.id)
                        else -> MediaScanner.videoUri(t.id)
                    }
                )
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(t.title)
                        .setArtist(t.artist)
                        .setAlbumTitle(t.album)
                        .setDurationMs(t.durationMs)
                        .build()
                )
                .build()
        }
        withController { c ->
            c.setMediaItems(items, startIndex.coerceIn(0, items.lastIndex), 0L)
            c.prepare()
            c.play()
            // 起播/切歌时重新应用倍速（Media3 在部分场景会重置播放参数）
            runCatching { c.setPlaybackParameters(PlaybackParameters(_speed.value, 1.0f)) }
        }
        viewModelScope.launch { repo.bumpPlay(tracks[startIndex.coerceIn(0, tracks.lastIndex)].id) }
    }

    fun playTrack(track: MediaTrack) = playQueue(listOf(track), 0)

    // ---------- 歌词 ----------
    private val lyricFinder = LyricFinder(context)
    private val _lyrics = kotlinx.coroutines.flow.MutableStateFlow<List<LyricLine>?>(null)
    /** null=未加载，空列表=无歌词 */
    val lyrics: StateFlow<List<LyricLine>?> = _lyrics

    /** 当前歌曲内嵌封面缓存路径（null=无封面） */
    private val _coverPath = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val coverPath: StateFlow<String?> = _coverPath

    /** 哨兵值不能取 -1：上传歌曲的 id 恰好从 -1 开始（夜曲=-1），会误判为已加载 */
    private var lastLyricTrackId = Long.MIN_VALUE

    /** 切曲时由 UI 侧 LaunchedEffect 调用 */
    fun loadLyricsFor(index: Int) {
        val trackId = queueIds.getOrNull(index) ?: return
        if (trackId == lastLyricTrackId) return
        lastLyricTrackId = trackId
        viewModelScope.launch {
            _lyrics.value = null
            val track = repo.track(trackId)
            val found = track?.let { lyricFinder.findLyrics(it) }
            _coverPath.value = track?.coverPath?.takeIf { java.io.File(it).isFile }
            _lyrics.value = found ?: emptyList()
        }
    }

    /** 当前时间 -> 高亮行索引（二分） */
    fun lyricLineIndexAt(positionMs: Long): Int {
        val lines = _lyrics.value ?: return -1
        if (lines.isEmpty()) return -1
        var lo = 0; var hi = lines.lastIndex; var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (lines[mid].time <= positionMs) { ans = mid; lo = mid + 1 } else hi = mid - 1
        }
        return ans
    }

    private fun withController(block: (MediaController) -> Unit) {
        controller?.let { block(it) } ?: run {
            controllerFuture?.addListener({ block(controller ?: return@addListener) },
                androidx.core.content.ContextCompat.getMainExecutor(context))
        }
    }

    fun playPause() = withController { if (it.isPlaying) it.pause() else it.play() }
    fun next() = withController { it.seekToNext() }
    fun prev() = withController { it.seekToPrevious() }
    fun seekTo(ms: Long) = withController { it.seekTo(ms) }
    /**
     * 播放模式单按钮循环（仿常见播放器）：
     * 顺序播放（shuffle=off, repeat=ALL）→ 随机播放（shuffle=on, repeat=ALL）→ 单曲循环（shuffle=off, repeat=ONE）→ 顺序
     * 具体逻辑在文件底部的 [Player.cyclePlayMode]，与通知栏「循环方式」按钮（XPlayerService）共用。
     */
    fun cyclePlayMode() = withController { it.cyclePlayMode() }

    // ---------- 歌曲标签编辑（M59：播放页右下角「编辑标签」按钮） ----------
    /**
     * 编辑「当前正在播放」歌曲的标签（歌名必填，歌手 / 专辑可空）。
     * 1) 写入数据库 → 歌单详情 / 列表通过 Room Flow 即时刷新（与歌单 ⋮ 菜单里的「编辑标签」同一套数据）；
     * 2) 同步重建当前播放队列里这首歌的 MediaMetadata（保留曲目位置、播放/暂停状态与倍速）→
     *    播放页上的歌名/歌手、迷你播放条、通知栏/锁屏媒体卡片的标题立即跟着变，不用切歌或重进。
     */
    fun updateCurrentPlayingTags(title: String, artist: String?, album: String?) {
        val t = title.trim()
        if (t.isEmpty()) return
        val current = ui.value
        if (!current.hasMedia) return
        val a = artist?.trim()?.takeIf { it.isNotEmpty() }
        val al = album?.trim()?.takeIf { it.isNotEmpty() }
        val trackId = current.currentTrackId
        viewModelScope.launch {
            repo.updateTrackTags(trackId, t, a, al)
            refreshPlayingMetadata(trackId, t, a, al)
            Toast.makeText(context, "标签已保存", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * 把新标签写进播放器当前队列里对应曲目的 MediaMetadata。
     * 做法：取出队列全部 MediaItem，仅替换当前曲目的 metadata，再 setMediaItems(新列表, 当前 index, 当前播放位置) + prepare，
     * 并恢复播放/暂停状态（playWhenReady）与倍速。同一个本地文件重新起播很快，进度不跳。
     */
    private fun refreshPlayingMetadata(trackId: Long, title: String, artist: String?, album: String?) {
        withController { c ->
            val count = c.mediaItemCount
            val index = c.currentMediaItemIndex
            if (count <= 0 || index !in 0 until count) return@withController
            val items = (0 until count).map { i ->
                val item = c.getMediaItemAt(i)
                if (i == index && item.mediaId.toLongOrNull() == trackId) {
                    val md = item.mediaMetadata.buildUpon()
                        .setTitle(title)
                        .setArtist(artist)
                        .setAlbumTitle(album)
                        .build()
                    item.buildUpon().setMediaMetadata(md).build()
                } else {
                    item
                }
            }
            val position = c.currentPosition.coerceAtLeast(0L)
            val playWhenReady = c.playWhenReady
            c.setMediaItems(items, index, position)
            c.prepare()
            c.playWhenReady = playWhenReady
            // 重建队列后重新应用倍速（与 playQueue 中的处理一致）
            runCatching { c.setPlaybackParameters(PlaybackParameters(_speed.value, 1.0f)) }
        }
    }

    /** 当前播放模式枚举（UI 展示用） */
    val playMode: StateFlow<PlayMode> = ui.map { p ->
        when {
            p.shuffleEnabled -> PlayMode.SHUFFLE
            p.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE -> PlayMode.REPEAT_ONE
            else -> PlayMode.SEQUENTIAL
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000), PlayMode.SEQUENTIAL)
    fun stop() = withController { it.stop() }

    override fun onCleared() {
        timerJob?.cancel()
        controller?.release()
        controllerFuture?.cancel(true)
        super.onCleared()
    }

    companion object {
        const val MIN_SPEED = 0.5f
        const val MAX_SPEED = 2.0f
        /** APlayer 同款预设档位 */
        val SPEED_PRESETS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    /** 定时播放预设分钟数 */
    val TIMER_PRESETS = listOf(10, 15, 30, 45, 60, 90)
    private const val KEY_SPEED = "speed"
    private const val KEY_TIMER_EXIT = "timer_exit_after_finish"
    }
}

/** 播放模式 */
enum class PlayMode(val label: String) {
    SEQUENTIAL("顺序播放"),
    SHUFFLE("随机播放"),
    REPEAT_ONE("单曲循环"),
}

/**
 * 播放模式单按钮循环（仿常见播放器）：
 * 顺序播放（shuffle=off, repeat=ALL）→ 随机播放（shuffle=on, repeat=ALL）→ 单曲循环（shuffle=off, repeat=ONE）→ 顺序。
 *
 * 供播放页/迷你条（经 [PlayerViewModel.cyclePlayMode]）与通知栏「循环方式」按钮（XPlayerService）共用，
 * 三者操作的是同一份 ExoPlayer 播放状态，任意一处切换后其余位置（含通知按钮图标）即时同步。
 */
fun Player.cyclePlayMode() {
    val shuffleOn = shuffleModeEnabled
    val repeat = repeatMode
    when {
        // 当前：随机 → 单曲循环
        shuffleOn -> {
            shuffleModeEnabled = false
            repeatMode = Player.REPEAT_MODE_ONE
        }
        // 当前：单曲循环 → 顺序播放
        repeat == Player.REPEAT_MODE_ONE -> {
            repeatMode = Player.REPEAT_MODE_ALL
        }
        // 当前：顺序 → 随机
        else -> {
            shuffleModeEnabled = true
            repeatMode = Player.REPEAT_MODE_ALL
        }
    }
}
