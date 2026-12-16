package com.yhoh.malhaevoca

import com.yhoh.malhaevoca.learn.Area
import com.yhoh.malhaevoca.learn.CourseBuilder
import com.yhoh.malhaevoca.learn.CourseSession
import com.yhoh.malhaevoca.learn.CourseSnapshot
import com.yhoh.malhaevoca.learn.DueItem
import com.yhoh.malhaevoca.learn.ItemKind
import com.yhoh.malhaevoca.learn.Question
import com.yhoh.malhaevoca.learn.ReminderTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import kotlin.random.Random

class ResumeTest {
    private val c = TestData.level1
    private val due = listOf(DueItem(c.lesson(1)!!.words[0].id, ItemKind.WORD), DueItem("u01-g2", ItemKind.SENTENCE))

    private fun steps(seed: Long) = CourseBuilder(c, Random(seed)).build(c.lesson(2)!!, due, Area.LISTENING)

    @Test
    fun `같은 씨앗이면 같은 문제 목록이 나온다`() {
        assertEquals(steps(42), steps(42))
    }

    @Test
    fun `지나온 답을 재생하면 같은 자리, 같은 점수, 같은 다시 풀기 목록이 된다`() {
        val original = CourseSession(steps(7))
        var n = 0
        // 12번째 화면까지 진행: 문제는 번갈아 틀리고 맞힌다
        while (original.index < 12) {
            if (original.current is Question) original.answer(n++ % 2 == 0)
            original.next()
        }
        // 지금 문제에 답만 하고 "다음"은 안 누른 채 앱을 닫음
        while (original.current !is Question) original.next()
        original.answer(false)

        val restored = CourseSession.replay(steps(7), original.history, original.pendingAnswer)
        original.next()
        assertEquals(original.index, restored.index)
        assertEquals(original.total, restored.total)
        assertEquals(original.areaScores, restored.areaScores)
        assertEquals(original.current, restored.current)
    }

    @Test
    fun `이어 하기 저장값은 문자열로 저장했다가 그대로 읽힌다`() {
        val snap = CourseSnapshot(
            date = "2026-12-16", seed = -12345L, unit = 3, due = due, weakArea = Area.GRAMMAR,
            elapsedMs = 61_000, history = listOf(null, true, false, null), pending = true,
        )
        assertEquals(snap, CourseSnapshot.fromJson(snap.toJson()))
        val reviewOnly = snap.copy(unit = null, weakArea = null, pending = null)
        assertEquals(reviewOnly, CourseSnapshot.fromJson(reviewOnly.toJson()))
        assertNull(CourseSnapshot.fromJson("망가진 값"))
    }

    @Test
    fun `알림 시각 계산과 표시`() {
        val now = LocalDateTime.of(2026, 12, 16, 19, 30)
        assertEquals(LocalDateTime.of(2026, 12, 16, 20, 0), ReminderTime.next(now, 20, 0))
        assertEquals(LocalDateTime.of(2026, 12, 17, 19, 0), ReminderTime.next(now, 19, 0))
        assertEquals("오후 8:05", ReminderTime.format(20, 5))
        assertEquals("오전 12:00", ReminderTime.format(0, 0))
        assertEquals("오후 12:30", ReminderTime.format(12, 30))
    }
}
