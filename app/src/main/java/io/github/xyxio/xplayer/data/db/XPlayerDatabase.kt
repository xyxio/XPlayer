package io.github.xyxio.xplayer.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [MediaTrack::class, Playlist::class, PlaylistSong::class],
    version = 6,
    exportSchema = true,
)
abstract class XPlayerDatabase : RoomDatabase() {

    abstract fun mediaTrackDao(): MediaTrackDao
    abstract fun playlistDao(): PlaylistDao

    companion object {
        @Volatile
        private var instance: XPlayerDatabase? = null

        /** v1 -> v2：新增私有曲库列 + 歌单表 */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_track ADD COLUMN uploaded INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_track ADD COLUMN lyricPath TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS playlist (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "name TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL DEFAULT 0)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS playlist_song (" +
                        "playlistId INTEGER NOT NULL, " +
                        "trackId INTEGER NOT NULL, " +
                        "position INTEGER NOT NULL, " +
                        "addedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(playlistId, trackId), " +
                        "FOREIGN KEY(playlistId) REFERENCES playlist(id) ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_song_playlistId ON playlist_song(playlistId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_song_trackId ON playlist_song(trackId)")
            }
        }

        /** v2 -> v3：新增内嵌封面缓存列 */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_track ADD COLUMN coverPath TEXT")
            }
        }

        /** v3 -> v4：歌单表增加 type（0=歌曲歌单，1=视频播放单） */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlist ADD COLUMN type INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v4 -> v5：歌单/播放单列表加 position（自定义排序），全部歌曲加 sortOrder */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlist ADD COLUMN position INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_track ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v5 -> v6：媒体条目加 contentUri（添加歌曲/视频直接引用原文件的 content:// URI） */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_track ADD COLUMN contentUri TEXT")
            }
        }

        fun get(context: Context): XPlayerDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    XPlayerDatabase::class.java,
                    "xplayer.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
