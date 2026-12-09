package com.yhoh.goodnight

import com.yhoh.goodnight.audio.BaselineTracker
import com.yhoh.goodnight.audio.EventDetector
import com.yhoh.goodnight.audio.EventDetector.Action
import com.yhoh.goodnight.audio.LoudnessMeter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoudnessMeterTest {
    @Test
    fun silenceIsZero() {
        assertEquals(0.0, LoudnessMeter.rmsDb(ShortArray(16000)), 0.001)
    }

    @Test
    fun fullScaleIsOffset() {
        val loud = ShortArray(1000) { if (it % 2 == 0) 32767 else -32768 }
        assertEquals(LoudnessMeter.OFFSET_DB, LoudnessMeter.rmsDb(loud), 0.01)
    }

    @Test
    fun tenTimesLouderIsTwentyDbMore() {
        val quiet = ShortArray(1000) { if (it % 2 == 0) 100 else -100 }
        val loud = ShortArray(1000) { if (it % 2 == 0) 1000 else -1000 }
        assertEquals(20.0, LoudnessMeter.rmsDb(loud) - LoudnessMeter.rmsDb(quiet), 0.01)
    }
}

class BaselineTrackerTest {
    @Test
    fun emptyHasNoBaseline() {
        assertNull(BaselineTracker().baseline())
    }

    @Test
    fun ignoresOccasionalLoudSounds() {
        val t = BaselineTracker(windowSeconds = 100)
        repeat(80) { t.add(30.0) }
        repeat(20) { t.add(60.0) }
        assertEquals(30.0, t.baseline()!!, 0.001)
    }

    @Test
    fun forgetsOldValues() {
        val t = BaselineTracker(windowSeconds = 10)
        repeat(10) { t.add(20.0) }
        repeat(10) { t.add(40.0) }
        assertEquals(40.0, t.baseline()!!, 0.001)
    }
}

class EventDetectorTest {
    private fun run(d: EventDetector, dbs: List<Double>, armed: Boolean = true): List<Action> =
        dbs.mapIndexed { i, db -> d.process(i.toLong(), db, baseline = 30.0, armed = armed) }

    @Test
    fun quietMakesNoEvent() {
        val actions = run(EventDetector(), List(20) { 32.0 })
        assertTrue(actions.all { it == Action.NONE })
    }

    @Test
    fun loudThenQuietMakesOneEvent() {
        val d = EventDetector(thresholdDb = 10.0, endQuietSeconds = 3)
        // 0~1 조용, 2~4 시끄러움, 5~ 조용
        val dbs = listOf(30.0, 30.0, 50.0, 55.0, 45.0, 30.0, 30.0, 30.0, 30.0)
        val actions = run(d, dbs)
        assertEquals(Action.START, actions[2])
        assertEquals(Action.CONTINUE, actions[3])
        assertEquals(Action.END, actions[7]) // 마지막 큰 소리(4초) 뒤 3초 조용
        val e = d.lastEvent!!
        assertEquals(2L, e.startSecond)
        assertEquals(7L, e.endSecond)
        assertEquals(55.0, e.peakDb, 0.001)
        assertEquals(50.0, e.avgDb, 0.001)
    }

    @Test
    fun shortGapsStayInOneEvent() {
        // 코골이처럼 2초 간격으로 반복되면 하나의 이벤트로 이어진다
        val d = EventDetector(endQuietSeconds = 3)
        val dbs = listOf(50.0, 30.0, 30.0, 50.0, 30.0, 30.0, 50.0)
        val actions = run(d, dbs)
        assertEquals(1, actions.count { it == Action.START })
        assertTrue(actions.none { it == Action.END })
    }

    @Test
    fun longEventIsSplit() {
        val d = EventDetector(maxSeconds = 5)
        val actions = run(d, List(12) { 60.0 })
        assertEquals(Action.START, actions[0])
        assertEquals(Action.END, actions[4])
        assertEquals(Action.START, actions[5])
    }

    @Test
    fun notArmedMakesNoEvent() {
        val actions = run(EventDetector(), List(10) { 60.0 }, armed = false)
        assertTrue(actions.all { it == Action.NONE })
    }

    @Test
    fun flushClosesActiveEvent() {
        val d = EventDetector()
        run(d, listOf(60.0, 60.0))
        val e = d.flush(1)!!
        assertEquals(2L, e.durationSeconds)
        assertNull(d.flush(2))
    }
}
