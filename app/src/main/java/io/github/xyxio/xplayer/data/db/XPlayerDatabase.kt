package io.github.xyxio.xplayer.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [MediaTrack::class], version = 1, exportSchema = true)
abstract class XPlayerDatabase : RoomDatabase() {

    abstract fun mediaTrackDao(): MediaTrackDao

    companion object {
        @Volatile
        private var instance: XPlayerDatabase? = null

        fun get(context: Context): XPlayerDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    XPlayerDatabase::class.java,
                    "xplayer.db",
                ).fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
