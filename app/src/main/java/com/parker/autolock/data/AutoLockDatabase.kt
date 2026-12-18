package com.parker.autolock.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [UsageSessionEntity::class, ActivityEventEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AutoLockDatabase : RoomDatabase() {
    abstract fun analyticsDao(): AnalyticsDao

    companion object {
        @Volatile private var INSTANCE: AutoLockDatabase? = null

        fun getInstance(context: Context): AutoLockDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AutoLockDatabase::class.java,
                    "autolock_analytics.db"
                ).build().also { INSTANCE = it }
            }
    }
}
