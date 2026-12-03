package com.yhoh.workout

import com.yhoh.workout.data.ExerciseCatalog
import com.yhoh.workout.data.MeasureType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseCatalogTest {
    @Test
    fun hasThirteenExercisesWithUniqueIds() {
        val ids = ExerciseCatalog.all.map { it.id }
        assertEquals(13, ids.size)
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun everyExerciseHasTextAndVideo() {
        ExerciseCatalog.all.forEach {
            assertTrue("${it.id} 이름", it.name.isNotBlank())
            assertTrue("${it.id} 설명", it.steps.isNotEmpty())
            assertTrue("${it.id} 영상", it.videoUrl().startsWith("https://www.youtube.com/results?search_query="))
        }
    }

    @Test
    fun posesStayInsideDrawingArea() {
        ExerciseCatalog.all.forEach { exercise ->
            (exercise.startPose.points() + exercise.endPose.points()).forEach { p ->
                assertTrue("${exercise.id} x=${p.x}", p.x in 0f..1f)
                assertTrue("${exercise.id} y=${p.y}", p.y in 0f..1f)
            }
        }
    }

    @Test
    fun deadHangIsRecordedInSeconds() {
        assertEquals(MeasureType.SECONDS, ExerciseCatalog.find("dead_hang")!!.measure)
        assertNull(ExerciseCatalog.find("pull_up"))
    }

    @Test
    fun removedExercisesAreGone() {
        listOf("wall_sit", "crunch", "jumping_jack").forEach { assertNull(it, ExerciseCatalog.find(it)) }
    }

    @Test
    fun findById() {
        assertNotNull(ExerciseCatalog.find("push_up"))
        assertNull(ExerciseCatalog.find("없는 운동"))
    }

    @Test
    fun videoQueryIsUrlEncoded() {
        val url = ExerciseCatalog.find("push_up")!!.videoUrl()
        assertTrue(url, !url.contains(" "))
    }
}
