package io.github.xyxio.xplayer.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * 视频列表显示属性（全局开关，标题固定显示不可关）。
 * 四个属性都可单独开关；[all] 为总开关：true=全部显示，false=只显示标题。
 */
data class VideoDisplaySettings(
    val cover: Boolean = true,
    val duration: Boolean = true,
    val bitrate: Boolean = true,
    val format: Boolean = true,
) {
    /** 总开关：所有属性都开时为 true，否则 false */
    val all: Boolean get() = cover && duration && bitrate && format

    /** 是否至少显示一项副信息（否则行内只留标题） */
    val anySubInfo: Boolean get() = duration || bitrate || format

    /** 一键全开/全关 */
    fun withAll(on: Boolean): VideoDisplaySettings = if (on) DEFAULTS else NONE

    companion object {
        val DEFAULTS = VideoDisplaySettings()
        val NONE = VideoDisplaySettings(cover = false, duration = false, bitrate = false, format = false)
    }
}

private val Context.videoDisplayDataStore: DataStore<Preferences> by preferencesDataStore(name = "video_display")

/** 视频列表显示设置持久化（DataStore Preferences） */
class VideoDisplayStore(private val context: Context) {

    private object Keys {
        val COVER = booleanPreferencesKey("cover")
        val DURATION = booleanPreferencesKey("duration")
        val BITRATE = booleanPreferencesKey("bitrate")
        val FORMAT = booleanPreferencesKey("format")
    }

    private fun read(p: Preferences) = VideoDisplaySettings(
        cover = p[Keys.COVER] ?: true,
        duration = p[Keys.DURATION] ?: true,
        bitrate = p[Keys.BITRATE] ?: true,
        format = p[Keys.FORMAT] ?: true,
    )

    val settings: Flow<VideoDisplaySettings> = context.videoDisplayDataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { read(it) }

    suspend fun setAll(on: Boolean) {
        val s = VideoDisplaySettings.DEFAULTS.withAll(on)
        context.videoDisplayDataStore.edit { p ->
            p[Keys.COVER] = s.cover
            p[Keys.DURATION] = s.duration
            p[Keys.BITRATE] = s.bitrate
            p[Keys.FORMAT] = s.format
        }
    }

    suspend fun update(transform: (VideoDisplaySettings) -> VideoDisplaySettings) {
        context.videoDisplayDataStore.edit { p ->
            val next = transform(read(p))
            p[Keys.COVER] = next.cover
            p[Keys.DURATION] = next.duration
            p[Keys.BITRATE] = next.bitrate
            p[Keys.FORMAT] = next.format
        }
    }

    companion object {
        @Volatile
        private var instance: VideoDisplayStore? = null

        fun get(context: Context): VideoDisplayStore =
            instance ?: synchronized(this) {
                instance ?: VideoDisplayStore(context.applicationContext).also { instance = it }
            }
    }
}
