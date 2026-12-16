package com.yhoh.malhaevoca.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface StudyDao {
    @Query("SELECT * FROM review_items WHERE dueAt <= :now ORDER BY dueAt LIMIT :limit")
    suspend fun dueItems(now: Long, limit: Int): List<ReviewItem>

    @Query("SELECT COUNT(*) FROM review_items WHERE dueAt <= :now")
    suspend fun countDue(now: Long): Int

    @Query("SELECT * FROM review_items WHERE itemId = :itemId")
    suspend fun item(itemId: String): ReviewItem?

    @Query("SELECT * FROM review_items")
    fun allItems(): Flow<List<ReviewItem>>

    @Upsert
    suspend fun upsertItem(item: ReviewItem)

    @Query("UPDATE review_items SET starred = :starred WHERE itemId = :itemId")
    suspend fun setStarred(itemId: String, starred: Boolean)

    @Insert
    suspend fun insertLog(log: AnswerLog)

    @Query("SELECT * FROM study_days ORDER BY date DESC")
    fun studyDays(): Flow<List<StudyDay>>

    @Query("SELECT * FROM study_days WHERE date = :date")
    suspend fun day(date: String): StudyDay?

    @Query("SELECT * FROM study_days ORDER BY date DESC LIMIT 1")
    suspend fun latestDay(): StudyDay?

    @Upsert
    suspend fun upsertDay(day: StudyDay)

    // ---------- 백업 ----------

    @Query("SELECT * FROM review_items")
    suspend fun allItemsOnce(): List<ReviewItem>

    @Query("SELECT * FROM study_days")
    suspend fun allDaysOnce(): List<StudyDay>

    @Query("SELECT * FROM answer_logs ORDER BY id")
    suspend fun allLogsOnce(): List<AnswerLog>

    @Query("DELETE FROM review_items")
    suspend fun deleteAllItems()

    @Query("DELETE FROM study_days")
    suspend fun deleteAllDays()

    @Query("DELETE FROM answer_logs")
    suspend fun deleteAllLogs()

    @Insert
    suspend fun insertItems(items: List<ReviewItem>)

    @Insert
    suspend fun insertDays(days: List<StudyDay>)

    @Insert
    suspend fun insertLogs(logs: List<AnswerLog>)
}
