package com.yhoh.workout

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class GreetingTest {
    @Test
    fun greetingShowsKoreanDayName() {
        // 2026-12-02는 수요일
        assertEquals("오늘은 수요일, 운동할 준비 되셨나요?", todayGreeting(LocalDate.of(2026, 12, 2)))
    }

    @Test
    fun greetingOnSunday() {
        assertEquals("오늘은 일요일, 운동할 준비 되셨나요?", todayGreeting(LocalDate.of(2026, 12, 6)))
    }
}
