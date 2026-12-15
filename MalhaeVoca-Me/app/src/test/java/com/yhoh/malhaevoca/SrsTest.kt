package com.yhoh.malhaevoca

import com.yhoh.malhaevoca.learn.Srs
import com.yhoh.malhaevoca.learn.StudyStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SrsTest {
    private val now = 1_000_000L
    private val day = 24 * 60 * 60 * 1000L

    @Test
    fun `맞히면 한 단계씩 올라가고 기다리는 시간이 늘어난다`() {
        assertEquals(Srs.Result(1, now + day), Srs.next(0, true, now))
        assertEquals(Srs.Result(2, now + 3 * day), Srs.next(1, true, now))
        assertEquals(Srs.Result(6, now + 60 * day), Srs.next(5, true, now))
        assertEquals(6, Srs.next(6, true, now).stage)
        assertTrue(Srs.isMastered(6))
    }

    @Test
    fun `틀리면 1단계로 내려간다`() {
        assertEquals(Srs.Result(1, now + day), Srs.next(5, false, now))
    }

    @Test
    fun `처음 배운 항목은 10분 뒤 복습`() {
        assertEquals(Srs.Result(0, now + 10 * 60_000L), Srs.firstSeen(now))
    }

    @Test
    fun `한 코스에서는 첫 답으로만 올리고 나중에 틀리면 내린다`() {
        // 처음 보는 단어를 맞힘 → 1단계
        assertEquals(1, StudyStats.reviewUpdate(null, false, true, now)!!.stage)
        // 3단계 단어를 이 코스에서 처음 맞힘 → 4단계
        assertEquals(4, StudyStats.reviewUpdate(3, false, true, now)!!.stage)
        // 같은 코스에서 또 맞힘 → 그대로
        assertNull(StudyStats.reviewUpdate(4, true, true, now))
        // 같은 코스에서 나중에 틀림 → 1단계
        assertEquals(1, StudyStats.reviewUpdate(4, true, false, now)!!.stage)
    }
}
