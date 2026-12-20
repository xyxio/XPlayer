package io.github.xyxio.xplayer.playback

import android.content.ComponentName
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlaybackUi(
    val connected: Boolean = false,
    val hasMedia: Boolean = false,
    val isPlaying: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val durationMs: Long = 0,
    val positionMs: Long = 0,
    val currentIndex: Int = -1,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
)

class PlayerViewModel(private val context: Context, private val repo: MediaRepository) : ViewModel() {

    private var controllerFuture: ListenableFuture<MediaController>? = null
    @Volatile
    private var controller: MediaController? = null

    /** 当前队列对应的曲目 id，用于回查封面等 */
    var queueIds: List<Long> = emptyList()
        private set

    private val token = SessionToken(
        context,
        ComponentName(context, XPlayerService::class.java),
    )

    init {
        controllerFuture = MediaController.Builder(context, token).buildAsync()
        controllerFuture?.addListener({
            controller = try { controllerFuture?.get() } catch (_: Exception) { null }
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
                durationMs = if (p.duration > 0) p.duration else 0,
                positionMs = p.currentPosition.coerceAtLeast(0),
                currentIndex = p.currentMediaItemIndex,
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

    private var lastLyricTrackId = -1L

    /** 切曲时由 UI 侧 LaunchedEffect 调用 */
    fun loadLyricsFor(index: Int) {
        val trackId = queueIds.getOrNull(index) ?: return
        if (trackId == lastLyricTrackId) return
        lastLyricTrackId = trackId
        viewModelScope.launch {
            _lyrics.value = null
            val track = repo.track(trackId)
            _coverPath.value = track?.coverPath?.takeIf { java.io.File(it).isFile }
            _lyrics.value = if (track != null) lyricFinder.findLyrics(track) ?: emptyList() else emptyList()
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
    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }
    fun stop() = withController { it.stop() }

    override fun onCleared() {
        controller?.release()
        controllerFuture?.cancel(true)
        super.onCleared()
    }
}
