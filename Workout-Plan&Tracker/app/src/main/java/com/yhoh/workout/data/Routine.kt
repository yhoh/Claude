package com.yhoh.workout.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime

// 주간 루틴의 한 항목: 어느 요일에 어떤 운동을 몇 세트, 세트당 몇 회(또는 몇 초) 할지
@Entity(tableName = "routine_items")
data class RoutineItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    // 요일 (1=월요일 … 7=일요일, DayOfWeek.value)
    val dayOfWeek: Int,
    val exerciseId: String,
    val targetSets: Int,
    val targetAmount: Int,
    // 같은 요일 안에서의 순서
    val position: Int,
)

@Dao
interface RoutineDao {
    @Insert
    suspend fun insert(item: RoutineItem): Long

    @Insert
    suspend fun insertAll(items: List<RoutineItem>)

    @Query("DELETE FROM routine_items WHERE dayOfWeek = :dayOfWeek")
    suspend fun deleteDay(dayOfWeek: Int)

    @Update
    suspend fun update(item: RoutineItem)

    @Query("DELETE FROM routine_items WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM routine_items ORDER BY dayOfWeek, position, id")
    fun observeAll(): Flow<List<RoutineItem>>

    @Query("SELECT * FROM routine_items WHERE dayOfWeek = :dayOfWeek ORDER BY position, id")
    suspend fun getDay(dayOfWeek: Int): List<RoutineItem>

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM routine_items WHERE dayOfWeek = :dayOfWeek")
    suspend fun nextPosition(dayOfWeek: Int): Int
}

// 그 요일에 아직 없는 운동을 모두 기본 목표(3세트 × 기본값)로 만든다. 목록 순서대로 뒤에 붙는다.
fun allExercisesFor(
    dayOfWeek: Int,
    existing: List<RoutineItem>,
    catalog: ExerciseCatalog = ExerciseCatalog,
): List<RoutineItem> {
    val have = existing.map { it.exerciseId }.toSet()
    var position = (existing.maxOfOrNull { it.position } ?: -1) + 1
    return catalog.all
        .filter { it.id !in have }
        .map { exercise ->
            RoutineItem(
                dayOfWeek = dayOfWeek,
                exerciseId = exercise.id,
                targetSets = 3,
                targetAmount = suggestedAmount(exercise.measure, null),
                position = position++,
            )
        }
}

// 한 요일의 루틴을 다른 요일들로 복사한 새 항목들 (id는 새로 매긴다)
fun copyRoutine(source: List<RoutineItem>, targetDays: List<Int>): List<RoutineItem> =
    targetDays.flatMap { day ->
        source.sortedBy { it.position }.mapIndexed { index, item ->
            item.copy(id = 0, dayOfWeek = day, position = index)
        }
    }

// 요일 짧은 이름: 1 → "월"
fun dayLabel(dayOfWeek: Int): String = when (DayOfWeek.of(dayOfWeek)) {
    DayOfWeek.MONDAY -> "월"
    DayOfWeek.TUESDAY -> "화"
    DayOfWeek.WEDNESDAY -> "수"
    DayOfWeek.THURSDAY -> "목"
    DayOfWeek.FRIDAY -> "금"
    DayOfWeek.SATURDAY -> "토"
    DayOfWeek.SUNDAY -> "일"
}

// 루틴 항목 하나의 오늘 진행 상황
data class RoutineProgress(
    val item: RoutineItem,
    val exercise: Exercise,
    val doneSets: Int,
) {
    val isDone: Boolean get() = doneSets >= item.targetSets
}

// 목표 한 줄. 예: "3세트 × 10회"
fun RoutineItem.describeTarget(exercise: Exercise): String =
    "${targetSets}세트 × ${formatAmount(exercise.measure, targetAmount)}"

// 오늘 루틴과 오늘 기록을 맞춰 본다. 목록에 없는 운동은 건너뛴다.
fun routineProgress(
    items: List<RoutineItem>,
    summaries: List<ExerciseSummary>,
    catalog: ExerciseCatalog = ExerciseCatalog,
): List<RoutineProgress> {
    val doneById = summaries.associate { it.exercise.id to it.setCount }
    return items.mapNotNull { item ->
        catalog.find(item.exerciseId)?.let { RoutineProgress(item, it, doneById[item.exerciseId] ?: 0) }
    }
}

// 알림 문구. 남은 운동이 없으면 null (알림을 띄우지 않는다).
fun reminderMessage(progress: List<RoutineProgress>): String? {
    val remaining = progress.filterNot { it.isDone }
    if (remaining.isEmpty()) return null
    val first = remaining.first().exercise.name
    return if (remaining.size == 1) {
        "오늘 루틴에 $first 이(가) 남았어요."
    } else {
        "오늘 루틴에 $first 외 ${remaining.size - 1}개 운동이 남았어요."
    }
}

// 다음 알림 시각: 오늘 그 시각이 아직 안 지났으면 오늘, 지났으면 내일
fun nextReminderTime(now: LocalDateTime, hour: Int, minute: Int): LocalDateTime {
    val todayAt = now.toLocalDate().atTime(LocalTime.of(hour, minute))
    return if (todayAt.isAfter(now)) todayAt else todayAt.plusDays(1)
}

// 시각 표시. 예: 7, 5 → "오전 7:05", 19, 30 → "오후 7:30"
fun formatTime(hour: Int, minute: Int): String {
    val amPm = if (hour < 12) "오전" else "오후"
    val h = when {
        hour == 0 -> 12
        hour > 12 -> hour - 12
        else -> hour
    }
    return "$amPm $h:${minute.toString().padStart(2, '0')}"
}
