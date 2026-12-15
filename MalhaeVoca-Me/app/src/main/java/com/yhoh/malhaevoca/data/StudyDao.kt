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
}
