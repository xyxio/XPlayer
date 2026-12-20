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
 * 歌曲列表显示属性（全局开关，歌名固定显示不可关）。
 * 六个属性都可单独开关；[all] 为总开关：true=全部显示，false=只显示歌名。
 */
data class SongDisplaySettings(
    val cover: Boolean = true,
    val artist: Boolean = true,
    val album: Boolean = true,
    val duration: Boolean = true,
    val bitrate: Boolean = true,
    val format: Boolean = true,
) {
    /** 总开关：所有属性都开时为 true，否则 false */
    val all: Boolean get() = cover && artist && album && duration && bitrate && format

    /** 是否至少显示一项副信息（否则行内只留歌名） */
    val anySubInfo: Boolean get() = artist || album || duration || bitrate || format

    /** 一键全开/全关 */
    fun withAll(on: Boolean): SongDisplaySettings = if (on) DEFAULTS else NONE

    companion object {
        val DEFAULTS = SongDisplaySettings()
        val NONE = SongDisplaySettings(
            cover = false, artist = false, album = false,
            duration = false, bitrate = false, format = false,
        )
    }
}

private val Context.songDisplayDataStore: DataStore<Preferences> by preferencesDataStore(name = "song_display")

/** 歌曲列表显示设置持久化（DataStore Preferences） */
class SongDisplayStore(private val context: Context) {

    private object Keys {
        val COVER = booleanPreferencesKey("cover")
        val ARTIST = booleanPreferencesKey("artist")
        val ALBUM = booleanPreferencesKey("album")
        val DURATION = booleanPreferencesKey("duration")
        val BITRATE = booleanPreferencesKey("bitrate")
        val FORMAT = booleanPreferencesKey("format")
    }

    val settings: Flow<SongDisplaySettings> = context.songDisplayDataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            SongDisplaySettings(
                cover = p[Keys.COVER] ?: true,
                artist = p[Keys.ARTIST] ?: true,
                album = p[Keys.ALBUM] ?: true,
                duration = p[Keys.DURATION] ?: true,
                bitrate = p[Keys.BITRATE] ?: true,
                format = p[Keys.FORMAT] ?: true,
            )
        }

    suspend fun setAll(on: Boolean) {
        val s = SongDisplaySettings.DEFAULTS.withAll(on)
        context.songDisplayDataStore.edit { p ->
            p[Keys.COVER] = s.cover
            p[Keys.ARTIST] = s.artist
            p[Keys.ALBUM] = s.album
            p[Keys.DURATION] = s.duration
            p[Keys.BITRATE] = s.bitrate
            p[Keys.FORMAT] = s.format
        }
    }

    suspend fun update(transform: (SongDisplaySettings) -> SongDisplaySettings) {
        context.songDisplayDataStore.edit { p ->
            val cur = SongDisplaySettings(
                cover = p[Keys.COVER] ?: true,
                artist = p[Keys.ARTIST] ?: true,
                album = p[Keys.ALBUM] ?: true,
                duration = p[Keys.DURATION] ?: true,
                bitrate = p[Keys.BITRATE] ?: true,
                format = p[Keys.FORMAT] ?: true,
            )
            val next = transform(cur)
            p[Keys.COVER] = next.cover
            p[Keys.ARTIST] = next.artist
            p[Keys.ALBUM] = next.album
            p[Keys.DURATION] = next.duration
            p[Keys.BITRATE] = next.bitrate
            p[Keys.FORMAT] = next.format
        }
    }

    companion object {
        @Volatile
        private var instance: SongDisplayStore? = null

        fun get(context: Context): SongDisplayStore =
            instance ?: synchronized(this) {
                instance ?: SongDisplayStore(context.applicationContext).also { instance = it }
            }
    }
}
