package com.yhoh.goodnight

import com.yhoh.goodnight.audio.LoudnessMeter
import com.yhoh.goodnight.data.NightSummary
import com.yhoh.goodnight.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MicBlockedTest {
    @Test
    fun digitalSilenceIsBlocked() {
        assertTrue(LoudnessMeter.isSilenced(LoudnessMeter.rmsDb(ShortArray(16000))))
        // 아주 조용한 방이라도 마이크 잡음이 있으면 막힘이 아니다
        val faint = ShortArray(16000) { if (it % 2 == 0) 3 else -3 }
        assertFalse(LoudnessMeter.isSilenced(LoudnessMeter.rmsDb(faint)))
    }

    @Test
    fun minuteWithMostlySilenceIsBlocked() {
        val start = 0L
        val samples = (0 until 60).map { (it * 1000L) to (if (it < 40) 0.0 else 30.0) } + // 0분: 40초 무음
            (60 until 120).map { (it * 1000L) to (if (it < 70) 0.0 else 30.0) } // 1분: 10초 무음
        val bins = NightSummary.minuteBins(start, samples, emptyList())
        assertEquals(listOf(true, false), bins.map { it.micBlocked })
        assertEquals(50L, NightSummary.blockedSeconds(samples.map { it.second }))
    }

    @Test
    fun delayIsClampedToMinutes() {
        assertEquals(0, Settings.clampDelay(-3))
        assertEquals(17, Settings.clampDelay(17))
        assertEquals(Settings.MAX_DELAY_MINUTES, Settings.clampDelay(999))
    }
}
