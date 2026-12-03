package com.yhoh.workout

import com.yhoh.workout.data.SetRecord
import com.yhoh.workout.data.currentStreak
import com.yhoh.workout.data.dailyPoints
import com.yhoh.workout.data.exercisesWithRecords
import com.yhoh.workout.data.monthGrid
import com.yhoh.workout.data.progressStats
import com.yhoh.workout.data.shortDate
import com.yhoh.workout.data.workoutDays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class HistoryTest {
    private val today = LocalDate.of(2026, 12, 3)

    private fun record(exerciseId: String, date: LocalDate, amount: Int, at: Long = date.toEpochDay()) =
        SetRecord(exerciseId = exerciseId, epochDay = date.toEpochDay(), amount = amount, createdAt = at)

    @Test
    fun monthGridStartsOnMonday() {
        // 2026년 12월 1일은 화요일 → 앞에 빈칸 1개
        val cells = monthGrid(YearMonth.of(2026, 12))
        assertNull(cells[0])
        assertEquals(LocalDate.of(2026, 12, 1), cells[1])
        assertEquals(0, cells.size % 7)
        assertEquals(31, cells.count { it != null })
    }

    @Test
    fun streakCountsBackFromTodayOrYesterday() {
        val days = setOf(today, today.minusDays(1), today.minusDays(2), today.minusDays(4)).map { it.toEpochDay() }.toSet()
        assertEquals(3, currentStreak(days, today))
        // 오늘 아직 안 했으면 어제부터 센다
        val untilYesterday = setOf(today.minusDays(1), today.minusDays(2)).map { it.toEpochDay() }.toSet()
        assertEquals(2, currentStreak(untilYesterday, today))
        assertEquals(0, currentStreak(setOf(today.minusDays(3).toEpochDay()), today))
    }

    @Test
    fun dailyPointsAndStats() {
        val d1 = today.minusDays(7)
        val d2 = today
        val records = listOf(
            record("push_up", d1, 10),
            record("push_up", d1, 8),
            record("squat", d1, 20),
            record("push_up", d2, 12),
            record("push_up", d2, 12),
            record("push_up", d2, 10),
        )
        val points = dailyPoints(records, "push_up")
        assertEquals(2, points.size)
        assertEquals(18, points[0].total)
        assertEquals(10, points[0].bestSet)
        assertEquals(34, points[1].total)
        assertEquals(3, points[1].sets)

        val stats = progressStats(points)!!
        assertEquals(2, stats.days)
        assertEquals(12, stats.bestSet)
        assertEquals(16, stats.change)
        assertNull(progressStats(emptyList()))

        assertEquals(setOf(d1.toEpochDay(), d2.toEpochDay()), workoutDays(records))
    }

    @Test
    fun exercisesOrderedByMostRecent() {
        val records = listOf(
            record("squat", today, 10, at = 100),
            record("push_up", today, 10, at = 300),
            record("plank", today, 30, at = 200),
            record("removed_exercise", today, 5, at = 400),
        )
        assertEquals(listOf("push_up", "plank", "squat"), exercisesWithRecords(records).map { it.id })
    }

    @Test
    fun shortDateFormat() {
        assertEquals("12/3", shortDate(today))
    }
}
