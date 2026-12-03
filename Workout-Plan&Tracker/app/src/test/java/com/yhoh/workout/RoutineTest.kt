package com.yhoh.workout

import com.yhoh.workout.data.ExerciseCatalog
import com.yhoh.workout.data.RoutineItem
import com.yhoh.workout.data.SetRecord
import com.yhoh.workout.data.dayLabel
import com.yhoh.workout.data.describeTarget
import com.yhoh.workout.data.formatTime
import com.yhoh.workout.data.nextReminderTime
import com.yhoh.workout.data.reminderMessage
import com.yhoh.workout.data.routineProgress
import com.yhoh.workout.data.suggestedAmount
import com.yhoh.workout.data.MeasureType
import com.yhoh.workout.data.summarizeDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class RoutineTest {
    private fun item(id: Long, exerciseId: String, sets: Int, amount: Int = 10) =
        RoutineItem(id = id, dayOfWeek = 3, exerciseId = exerciseId, targetSets = sets, targetAmount = amount, position = id.toInt())

    private fun record(exerciseId: String, at: Long) =
        SetRecord(exerciseId = exerciseId, epochDay = 0, amount = 10, createdAt = at)

    @Test
    fun progressCountsTodaySets() {
        val items = listOf(item(1, "push_up", 3), item(2, "squat", 2), item(3, "removed_exercise", 1))
        val summaries = summarizeDay(listOf(record("push_up", 1), record("squat", 2), record("squat", 3)))
        val progress = routineProgress(items, summaries)

        assertEquals(listOf("push_up", "squat"), progress.map { it.exercise.id })
        assertEquals(1, progress[0].doneSets)
        assertFalse(progress[0].isDone)
        assertTrue(progress[1].isDone)
    }

    @Test
    fun reminderMessageOnlyWhenSomethingRemains() {
        val items = listOf(item(1, "push_up", 1), item(2, "squat", 1), item(3, "plank", 1))
        assertEquals(
            "오늘 루틴에 푸시업 외 2개 운동이 남았어요.",
            reminderMessage(routineProgress(items, emptyList())),
        )
        val oneLeft = summarizeDay(listOf(record("push_up", 1), record("squat", 2)))
        assertEquals("오늘 루틴에 플랭크 이(가) 남았어요.", reminderMessage(routineProgress(items, oneLeft)))

        val allDone = summarizeDay(listOf(record("push_up", 1), record("squat", 2), record("plank", 3)))
        assertNull(reminderMessage(routineProgress(items, allDone)))
        assertNull(reminderMessage(emptyList()))
    }

    @Test
    fun nextReminderIsTodayOrTomorrow() {
        val morning = LocalDateTime.of(2026, 12, 3, 9, 0)
        assertEquals(LocalDateTime.of(2026, 12, 3, 19, 0), nextReminderTime(morning, 19, 0))
        val night = LocalDateTime.of(2026, 12, 3, 20, 0)
        assertEquals(LocalDateTime.of(2026, 12, 4, 19, 0), nextReminderTime(night, 19, 0))
        // 정확히 그 시각이면 다음 날로 넘긴다 (같은 알림이 두 번 울리지 않게)
        assertEquals(LocalDateTime.of(2026, 12, 4, 19, 0), nextReminderTime(LocalDateTime.of(2026, 12, 3, 19, 0), 19, 0))
    }

    @Test
    fun labelsAndFormats() {
        assertEquals("월", dayLabel(1))
        assertEquals("일", dayLabel(7))
        assertEquals("오전 7:05", formatTime(7, 5))
        assertEquals("오후 7:30", formatTime(19, 30))
        assertEquals("오전 12:00", formatTime(0, 0))
        assertEquals("오후 12:00", formatTime(12, 0))
        val plank = ExerciseCatalog.find("plank")!!
        assertEquals("3세트 × 45초", item(1, "plank", 3, 45).describeTarget(plank))
    }

    @Test
    fun suggestedAmountPrefersLastThenTarget() {
        assertEquals(8, suggestedAmount(MeasureType.REPS, 8, 15))
        assertEquals(15, suggestedAmount(MeasureType.REPS, null, 15))
        assertEquals(10, suggestedAmount(MeasureType.REPS, null, null))
    }
}
