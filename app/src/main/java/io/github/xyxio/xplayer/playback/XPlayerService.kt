package io.github.xyxio.xplayer.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * 后台播放服务：ExoPlayer + MediaSession。
 * 通知栏/锁屏/蓝牙控制由 MediaSession 自动接管，应用侧通过 MediaController 连接。
 *
 * M57：通知栏 / 通知中心媒体控件的控制行新增「循环方式」自定义按钮（MediaSession customLayout + 自定义 SessionCommand）：
 * - 按钮排在系统默认的「上一首 / 播放暂停 / 下一首」之后（CommandButton 默认 overflow 槽位 → 追加为最后一个动作）；
 * - 图标随当前播放模式实时变化：顺序播放 = Repeat(ICON_REPEAT_ALL) → 随机播放 = Shuffle(ICON_SHUFFLE_ON) → 单曲循环 = RepeatOne(ICON_REPEAT_ONE)；
 * - 点击走 [ACTION_CYCLE_PLAY_MODE] 自定义命令 → 调 [cyclePlayMode]（与播放页/迷你条同一份播放器状态、同一套循环逻辑）；
 * - 在 shuffle/repeat 变化时（无论来自通知栏按钮、播放页还是迷你条）刷新按钮图标。
 *
 * M58：锁屏通知——媒体通知渠道显式声明锁屏可见（lockscreenVisibility = PUBLIC，见 [ensureLockscreenVisibleMediaChannel]），
 * 配合系统里为本应用打开的「锁屏通知」权限，锁屏时显示与通知中心同款的媒体卡片（含 4 个控制按钮）。
 */
class XPlayerService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var session: MediaSession? = null

    /** 通知栏「循环方式」按钮的自定义命令 */
    private val cycleModeCommand = SessionCommand(ACTION_CYCLE_PLAY_MODE, Bundle.EMPTY)

    private val playerListener = object : Player.Listener {
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = refreshCycleModeButton()

        override fun onRepeatModeChanged(repeatMode: Int) = refreshCycleModeButton()
    }

    private val sessionCallback = object : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            // 把「循环方式」自定义命令开放给所有控制器（通知栏/系统媒体控件、应用内 MediaController、蓝牙等）
            val availableSessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(cycleModeCommand)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(availableSessionCommands)
                .setCustomLayout(listOf(buildCycleModeButton()))
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == ACTION_CYCLE_PLAY_MODE) {
                // 与播放页/迷你条共用同一逻辑：顺序 → 随机 → 单曲循环 → 顺序
                player?.cyclePlayMode()
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }
    }

    override fun onCreate() {
        super.onCreate()
        // M58：媒体通知渠道显式声明「锁屏可见」（要在 Media3 首次创建通知之前建好渠道）
        ensureLockscreenVisibleMediaChannel()
        val exo = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player = exo

        val launchIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, io.github.xyxio.xplayer.MainActivity::class.java)
                .putExtra(EXTRA_OPEN_PLAYER, true)
                .apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        session = MediaSession.Builder(this, exo)
            .setSessionActivity(launchIntent)
            .setCallback(sessionCallback)
            // 「循环方式」按钮：customLayout 里只有一个自定义按钮（默认 overflow 槽位）→ 通知里排在 上一首/播放暂停/下一首 之后
            .setCustomLayout(listOf(buildCycleModeButton()))
            .build()
        exo.addListener(playerListener)
    }

    /**
     * M58：把 Media3 默认媒体通知渠道（id = default_channel_id，名称「正在播放」，低重要性、无角标）
     * 的锁屏可见性显式设为 PUBLIC —— Media3 自己创建的渠道 lockscreenVisibility 是「未指定」；
     * 显式声明后，通知（含媒体卡片）在锁屏上默认可见（仍需系统里该应用的「锁屏通知」开关允许，见 README/DESIGN）。
     * 渠道已存在时仅更新 lockscreenVisibility 等非用户锁定字段。
     */
    private fun ensureLockscreenVisibleMediaChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val channel = nm.getNotificationChannel(MEDIA_CHANNEL_ID)
            ?: NotificationChannel(MEDIA_CHANNEL_ID, MEDIA_CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            }
        channel.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        nm.createNotificationChannel(channel)
    }

    /** 按当前播放模式生成通知栏「循环方式」按钮（图标 + 无障碍/展示名称） */
    private fun buildCycleModeButton(): CommandButton {
        val p = player
        val (icon, label) = when {
            p?.shuffleModeEnabled == true -> CommandButton.ICON_SHUFFLE_ON to "随机播放"
            p?.repeatMode == Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE to "单曲循环"
            else -> CommandButton.ICON_REPEAT_ALL to "顺序播放"
        }
        return CommandButton.Builder(icon)
            .setDisplayName(label)
            .setSessionCommand(cycleModeCommand)
            .build()
    }

    /** 播放模式变化后刷新通知栏/系统媒体控件的「循环方式」按钮图标 */
    private fun refreshCycleModeButton() {
        val s = session ?: return
        s.setCustomLayout(listOf(buildCycleModeButton()))
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = player ?: return
        if (!p.playWhenReady || p.mediaItemCount == 0) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        player?.removeListener(playerListener)
        session?.run {
            release()
            session = null
        }
        player?.run {
            release()
            player = null
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_OPEN_PLAYER = "open_player"

        /** 自定义命令：循环切换播放模式（顺序 → 随机 → 单曲循环） */
        private const val ACTION_CYCLE_PLAY_MODE = "io.github.xyxio.xplayer.CYCLE_PLAY_MODE"

        /** Media3 DefaultMediaNotificationProvider 的默认媒体通知渠道（id/名称与它保持一致，M58 预设锁屏可见） */
        private const val MEDIA_CHANNEL_ID = "default_channel_id"
        private const val MEDIA_CHANNEL_NAME = "正在播放"
    }
}
