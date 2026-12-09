package com.yhoh.goodnight.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [SleepSession::class, SoundEvent::class, LoudnessSample::class],
    version = 1,
    exportSchema = false,
)
abstract class SleepDatabase : RoomDatabase() {
    abstract fun dao(): SleepDao

    companion object {
        @Volatile
        private var instance: SleepDatabase? = null

        fun get(context: Context): SleepDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SleepDatabase::class.java,
                    "goodnight.db",
                ).build().also { instance = it }
            }
    }
}
