package com.yhoh.goodnight.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** 하룻밤 녹음 기록 */
@Entity(tableName = "sleep_session")
data class SleepSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startTime: Long, // 밀리초 (System.currentTimeMillis)
    val endTime: Long? = null, // 녹음 중이면 null
    val eventCount: Int = 0,
    val eventSeconds: Long = 0, // 소리 이벤트 길이 합
    val baselineDb: Double? = null, // 밤 동안 평균 기준 소음
)

/** 소리 이벤트 종류. 3단계에서 코골이·잠꼬대 분류가 붙는다. */
object SoundType {
    const val UNKNOWN = "UNKNOWN"
    const val SNORE = "SNORE"
    const val TALK = "TALK"
    const val OTHER = "OTHER"
}

/** 기준보다 큰 소리가 난 구간 하나 (클립 파일 하나) */
@Entity(
    tableName = "sound_event",
    foreignKeys = [ForeignKey(
        entity = SleepSession::class,
        parentColumns = ["id"],
        childColumns = ["sessionId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("sessionId")],
)
data class SoundEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val startTime: Long,
    val durationSeconds: Long,
    val peakDb: Double,
    val avgDb: Double,
    val baselineDb: Double,
    val type: String = SoundType.UNKNOWN,
    val clipPath: String?,
    val starred: Boolean = false,
)

/** 1초마다 잰 소리 크기 (그래프용) */
@Entity(
    tableName = "loudness_sample",
    foreignKeys = [ForeignKey(
        entity = SleepSession::class,
        parentColumns = ["id"],
        childColumns = ["sessionId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("sessionId")],
)
data class LoudnessSample(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val time: Long,
    val db: Float,
)
