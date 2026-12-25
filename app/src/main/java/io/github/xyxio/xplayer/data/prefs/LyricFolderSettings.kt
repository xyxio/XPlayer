package io.github.xyxio.xplayer.data.prefs

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * 歌词文件夹设置：用户指定的 .lrc/.lyr 检索目录（SAF 目录树 URI 列表，可多个）。
 * LyricFinder 兜底查找时在这些目录（含子目录）里按歌名匹配歌词文件。
 */
data class LyricFolderSettings(
    /** 已授权的歌词文件夹 treeUri 列表（按添加顺序） */
    val folders: List<String> = emptyList(),
) {
    companion object {
        val DEFAULTS = LyricFolderSettings()
    }
}

private val Context.lyricFolderDataStore: DataStore<Preferences> by preferencesDataStore(name = "lyric_folders")

/** 歌词文件夹设置持久化（DataStore Preferences） */
class LyricFolderStore(private val context: Context) {

    private val KEY_FOLDERS = stringPreferencesKey("folders")

    val settings: Flow<LyricFolderSettings> = context.lyricFolderDataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p -> read(p) }

    private fun read(p: Preferences): LyricFolderSettings {
        val raw = p[KEY_FOLDERS] ?: return LyricFolderSettings.DEFAULTS
        val list = raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        return LyricFolderSettings(folders = list)
    }

    /** 添加一个歌词文件夹（去重；返回是否真的新增） */
    suspend fun add(treeUri: Uri): Boolean {
        val s = treeUri.toString()
        val updated = context.lyricFolderDataStore.data
            .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
            .map { read(it) }
            .first()
        if (updated.folders.contains(s)) return false
        context.lyricFolderDataStore.edit { p ->
            val cur = read(p).folders.toMutableList()
            if (!cur.contains(s)) cur += s
            p[KEY_FOLDERS] = cur.joinToString("\n")
        }
        return true
    }

    /** 移除一个歌词文件夹 */
    suspend fun remove(treeUri: String) {
        context.lyricFolderDataStore.edit { p ->
            val cur = read(p).folders.filter { it != treeUri }
            p[KEY_FOLDERS] = cur.joinToString("\n")
        }
    }

    companion object {
        @Volatile private var instance: LyricFolderStore? = null

        fun get(context: Context): LyricFolderStore =
            instance ?: synchronized(this) {
                instance ?: LyricFolderStore(context.applicationContext).also { instance = it }
            }
    }
}
