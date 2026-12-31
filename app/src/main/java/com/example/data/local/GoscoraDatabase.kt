package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        FixtureEntity::class,
        PredictionEntity::class,
        HistoryEntity::class,
        ApiCacheMetaEntity::class,
        ProviderUsageEntity::class,
        CompetitionEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class GoscoraDatabase : RoomDatabase() {
    abstract fun dao(): GoscoraDao

    companion object {
        @Volatile
        private var INSTANCE: GoscoraDatabase? = null

        fun getInstance(context: Context): GoscoraDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    GoscoraDatabase::class.java,
                    "goscora.db"
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
