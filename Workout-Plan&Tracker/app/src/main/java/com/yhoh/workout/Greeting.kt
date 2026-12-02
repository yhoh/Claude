package com.yhoh.workout

import java.time.DayOfWeek
import java.time.LocalDate

// 오늘 요일에 맞는 첫 화면 인사말을 만든다. (화면과 분리해서 단위 테스트가 가능하게 둔다)
fun todayGreeting(date: LocalDate): String {
    val dayName = when (date.dayOfWeek) {
        DayOfWeek.MONDAY -> "월요일"
        DayOfWeek.TUESDAY -> "화요일"
        DayOfWeek.WEDNESDAY -> "수요일"
        DayOfWeek.THURSDAY -> "목요일"
        DayOfWeek.FRIDAY -> "금요일"
        DayOfWeek.SATURDAY -> "토요일"
        DayOfWeek.SUNDAY -> "일요일"
    }
    return "오늘은 $dayName, 운동할 준비 되셨나요?"
}
