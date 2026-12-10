package com.yhoh.goodnight.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SleepDao {
    @Insert
    suspend fun insertSession(session: SleepSession): Long

    @Update
    suspend fun updateSession(session: SleepSession)

    @Query("SELECT * FROM sleep_session WHERE id = :id")
    suspend fun getSession(id: Long): SleepSession?

    @Query("SELECT * FROM sleep_session WHERE id = :id")
    fun observeSession(id: Long): Flow<SleepSession?>

    @Query("SELECT * FROM sleep_session WHERE endTime IS NOT NULL ORDER BY startTime DESC")
    fun observeFinishedSessions(): Flow<List<SleepSession>>

    @Query("SELECT * FROM sleep_session WHERE endTime IS NULL")
    suspend fun unfinishedSessions(): List<SleepSession>

    @Query("DELETE FROM sleep_session WHERE id = :id")
    suspend fun deleteSession(id: Long)

    @Insert
    suspend fun insertEvent(event: SoundEvent): Long

    @Query("SELECT * FROM sound_event WHERE sessionId = :sessionId ORDER BY startTime")
    fun observeEvents(sessionId: Long): Flow<List<SoundEvent>>

    @Query("SELECT * FROM sound_event WHERE sessionId = :sessionId ORDER BY startTime")
    suspend fun events(sessionId: Long): List<SoundEvent>

    @Query("UPDATE sound_event SET starred = :starred WHERE id = :id")
    suspend fun setStarred(id: Long, starred: Boolean)

    @Insert
    suspend fun insertSamples(samples: List<LoudnessSample>)

    @Query("SELECT * FROM loudness_sample WHERE sessionId = :sessionId ORDER BY time")
    suspend fun samples(sessionId: Long): List<LoudnessSample>

    @Query("SELECT AVG(db) FROM loudness_sample WHERE sessionId = :sessionId AND db > 0")
    suspend fun averageDb(sessionId: Long): Double?
}
