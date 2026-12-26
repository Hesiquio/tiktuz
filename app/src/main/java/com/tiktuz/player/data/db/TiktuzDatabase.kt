package com.tiktuz.player.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        SongEntity::class,
        PlaylistEntity::class,
        PlaylistSongCrossRef::class,
        LyricsEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class TiktuzDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun lyricsDao(): LyricsDao

    companion object {
        @Volatile
        private var instance: TiktuzDatabase? = null

        fun getInstance(context: Context): TiktuzDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TiktuzDatabase::class.java,
                    "tiktuz.db"
                ).fallbackToDestructiveMigration().build().also { instance = it }
            }
        }
    }
}
