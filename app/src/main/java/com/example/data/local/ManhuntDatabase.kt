package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ArenaEntity::class,
        CustomZoneEntity::class,
        MatchHistoryEntity::class,
        LeaderboardEntryEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class ManhuntDatabase : RoomDatabase() {
    abstract fun manhuntDao(): ManhuntDao

    companion object {
        @Volatile
        private var INSTANCE: ManhuntDatabase? = null

        fun getInstance(context: Context): ManhuntDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ManhuntDatabase::class.java,
                    "manhunt_gps.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
