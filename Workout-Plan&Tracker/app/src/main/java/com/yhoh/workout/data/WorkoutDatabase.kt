package com.yhoh.workout.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

// 세트 하나의 기록. amount는 운동에 따라 횟수(회) 또는 시간(초)이다.
@Entity(tableName = "set_records")
data class SetRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val exerciseId: String,
    // 날짜 (1970-01-01부터 며칠째인지, LocalDate.toEpochDay())
    val epochDay: Long,
    val amount: Int,
    // 기록한 시각 (밀리초)
    val createdAt: Long,
)

@Dao
interface SetRecordDao {
    @Insert
    suspend fun insert(record: SetRecord): Long

    @Query("DELETE FROM set_records WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM set_records WHERE epochDay = :epochDay ORDER BY createdAt")
    fun observeDay(epochDay: Long): Flow<List<SetRecord>>

    @Query("SELECT * FROM set_records WHERE epochDay = :epochDay ORDER BY createdAt")
    suspend fun getDay(epochDay: Long): List<SetRecord>

    @Query("SELECT * FROM set_records ORDER BY epochDay, createdAt")
    fun observeAll(): Flow<List<SetRecord>>
}

// 1판 → 2판: 주간 루틴 표를 새로 만든다. 기존 세트 기록은 그대로 둔다.
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `routine_items` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`dayOfWeek` INTEGER NOT NULL, " +
                "`exerciseId` TEXT NOT NULL, " +
                "`targetSets` INTEGER NOT NULL, " +
                "`targetAmount` INTEGER NOT NULL, " +
                "`position` INTEGER NOT NULL)",
        )
    }
}

@Database(entities = [SetRecord::class, RoutineItem::class], version = 2, exportSchema = false)
abstract class WorkoutDatabase : RoomDatabase() {
    abstract fun setRecordDao(): SetRecordDao
    abstract fun routineDao(): RoutineDao

    companion object {
        @Volatile
        private var instance: WorkoutDatabase? = null

        // 앱 전체에서 데이터베이스를 하나만 만든다.
        fun get(context: Context): WorkoutDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    WorkoutDatabase::class.java,
                    "workout.db",
                ).addMigrations(MIGRATION_1_2).build().also { instance = it }
            }
    }
}
