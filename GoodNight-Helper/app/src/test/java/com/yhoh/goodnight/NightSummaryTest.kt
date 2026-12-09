package com.yhoh.goodnight

import com.yhoh.goodnight.data.NightSummary
import org.junit.Assert.assertEquals
import org.junit.Test

class NightSummaryTest {
    @Test
    fun formatsDuration() {
        assertEquals("7시간 05분", NightSummary.formatDuration((7 * 60 + 5) * 60_000L))
        assertEquals("42분", NightSummary.formatDuration(42 * 60_000L))
    }

    @Test
    fun eventPercent() {
        assertEquals(10, NightSummary.eventPercent(360, 0, 3_600_000))
        assertEquals(0, NightSummary.eventPercent(10, 0, 0))
    }

    @Test
    fun groupsSamplesByMinute() {
        val start = 1_000_000L
        val samples = listOf(
            start to 30.0, start + 30_000 to 40.0, // 0분
            start + 60_000 to 50.0, // 1분
            start + 180_000 to 20.0, // 3분 (2분은 비어 있음)
        )
        val events = listOf((start + 65_000) to 70L) // 1분 5초부터 70초 → 1~2분
        val bins = NightSummary.minuteBins(start, samples, events)
        assertEquals(listOf(0, 1, 3), bins.map { it.minuteIndex })
        assertEquals(35.0, bins[0].avgDb, 0.001)
        assertEquals(40.0, bins[0].maxDb, 0.001)
        assertEquals(listOf(false, true, false), bins.map { it.hasEvent })
    }
}
