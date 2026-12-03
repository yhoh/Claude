package com.yhoh.workout

import com.yhoh.workout.data.ExerciseCatalog
import com.yhoh.workout.data.RoutineItem
import com.yhoh.workout.data.allExercisesFor
import com.yhoh.workout.data.copyRoutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineBulkTest {
    private fun item(id: Long, day: Int, exerciseId: String, position: Int, sets: Int = 3, amount: Int = 10) =
        RoutineItem(id = id, dayOfWeek = day, exerciseId = exerciseId, targetSets = sets, targetAmount = amount, position = position)

    @Test
    fun addsEveryExerciseToEmptyDay() {
        val items = allExercisesFor(2, emptyList())
        assertEquals(ExerciseCatalog.all.map { it.id }, items.map { it.exerciseId })
        assertEquals((0 until ExerciseCatalog.all.size).toList(), items.map { it.position })
        assertTrue(items.all { it.dayOfWeek == 2 && it.targetSets == 3 })
        // 횟수 운동은 10회, 시간 운동은 30초
        assertEquals(10, items.first { it.exerciseId == "push_up" }.targetAmount)
        assertEquals(30, items.first { it.exerciseId == "plank" }.targetAmount)
    }

    @Test
    fun skipsExercisesAlreadyInDay() {
        val existing = listOf(item(1, 2, "push_up", 0, sets = 5), item(2, 2, "squat", 4))
        val items = allExercisesFor(2, existing)
        assertEquals(ExerciseCatalog.all.size - 2, items.size)
        assertTrue(items.none { it.exerciseId == "push_up" || it.exerciseId == "squat" })
        assertEquals(5, items.first().position) // 기존 마지막 순서 다음부터
    }

    @Test
    fun copiesRoutineToOtherDaysWithSameTargets() {
        val source = listOf(item(7, 1, "squat", 3, sets = 4, amount = 15), item(8, 1, "push_up", 1, sets = 2, amount = 12))
        val copies = copyRoutine(source, listOf(2, 3))
        assertEquals(4, copies.size)
        assertTrue(copies.all { it.id == 0L })
        val tuesday = copies.filter { it.dayOfWeek == 2 }
        // 원래 순서(position) 대로 정렬되고 0부터 다시 매긴다
        assertEquals(listOf("push_up", "squat"), tuesday.map { it.exerciseId })
        assertEquals(listOf(0, 1), tuesday.map { it.position })
        assertEquals(listOf(2, 4), tuesday.map { it.targetSets })
        assertEquals(listOf(12, 15), tuesday.map { it.targetAmount })
    }
}
