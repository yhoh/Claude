package com.yhoh.workout

import com.yhoh.workout.data.MeasureType
import com.yhoh.workout.data.SetRecord
import com.yhoh.workout.data.describe
import com.yhoh.workout.data.formatAmount
import com.yhoh.workout.data.suggestedAmount
import com.yhoh.workout.data.summarizeDay
import com.yhoh.workout.ui.lerpPose
import com.yhoh.workout.data.ExerciseCatalog
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutSummaryTest {
    private fun record(id: Long, exerciseId: String, amount: Int, at: Long) =
        SetRecord(id = id, exerciseId = exerciseId, epochDay = 0, amount = amount, createdAt = at)

    @Test
    fun groupsByExerciseInOrderOfFirstRecord() {
        val records = listOf(
            record(1, "squat", 15, at = 200),
            record(2, "push_up", 10, at = 100),
            record(3, "push_up", 8, at = 300),
            record(4, "unknown", 5, at = 50),
        )
        val summaries = summarizeDay(records)
        assertEquals(listOf("push_up", "squat"), summaries.map { it.exercise.id })
        assertEquals(2, summaries[0].setCount)
        assertEquals(18, summaries[0].total)
        assertEquals("2세트 · 총 18회", summaries[0].describe())
    }

    @Test
    fun formatsRepsAndSeconds() {
        assertEquals("12회", formatAmount(MeasureType.REPS, 12))
        assertEquals("45초", formatAmount(MeasureType.SECONDS, 45))
        assertEquals("2분", formatAmount(MeasureType.SECONDS, 120))
        assertEquals("1분 30초", formatAmount(MeasureType.SECONDS, 90))
    }

    @Test
    fun suggestsLastAmountOrDefault() {
        assertEquals(10, suggestedAmount(MeasureType.REPS, null))
        assertEquals(30, suggestedAmount(MeasureType.SECONDS, null))
        assertEquals(7, suggestedAmount(MeasureType.REPS, 7))
    }

    @Test
    fun lerpPoseMidpoint() {
        val squat = ExerciseCatalog.find("squat")!!
        val mid = lerpPose(squat.startPose, squat.endPose, 0.5f)
        assertEquals((squat.startPose.hip.y + squat.endPose.hip.y) / 2, mid.hip.y, 1e-6f)
        assertEquals(squat.startPose, lerpPose(squat.startPose, squat.endPose, 0f))
    }
}
