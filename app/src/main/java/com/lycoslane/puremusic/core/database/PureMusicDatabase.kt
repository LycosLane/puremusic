package com.lycoslane.puremusic.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [TrackEntity::class, PlayHistoryEntity::class, PlaylistEntity::class, PlaylistTrackCrossRef::class],
    version = 2,
    exportSchema = false
)
abstract class PureMusicDatabase : RoomDatabase() {
    abstract fun dao(): PureMusicDao

    companion object {
        @Volatile
        private var instance: PureMusicDatabase? = null

        fun getInstance(context: Context): PureMusicDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PureMusicDatabase::class.java,
                    "puremusic.db"
                ).fallbackToDestructiveMigration().build().also { instance = it }
            }
    }
}
