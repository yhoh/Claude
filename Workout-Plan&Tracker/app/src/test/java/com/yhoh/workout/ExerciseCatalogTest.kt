package com.yhoh.workout

import com.yhoh.workout.data.ExerciseCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseCatalogTest {
    @Test
    fun hasSixteenExercisesWithUniqueIds() {
        val ids = ExerciseCatalog.all.map { it.id }
        assertEquals(16, ids.size)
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
